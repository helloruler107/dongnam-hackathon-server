package com.eudero.gano.run

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.eudero.gano.data.RunStore
import com.eudero.gano.data.SavedRun
import com.eudero.gano.health.HeartRate
import com.eudero.gano.ui.MainActivity
import kotlinx.coroutines.*

/** 포그라운드 서비스: 화면이 꺼져도 위치 기록 + 알림(잠금화면 표시) + 홈 위젯 갱신. */
class RunService : Service(), LocationListener {
    companion object {
        const val START = "start"; const val STOP = "stop"
        private const val CH = "run"; private const val ID = 7
        fun start(c: Context) = c.startForegroundService(Intent(c, RunService::class.java).setAction(START))
        fun stop(c: Context) = c.startService(Intent(c, RunService::class.java).setAction(STOP))
    }

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var tickCount = 0
    private var hrSum = 0L; private var hrN = 0
    private var last: Location? = null

    private val tick = object : Runnable {
        override fun run() {
            if (!RunState.running) return
            if (tickCount % 5 == 0) scope.launch {
                val (bpm, src) = HeartRate.latest(applicationContext)
                RunState.hr = bpm; RunState.hrSource = src; hrSum += bpm; hrN++
            }
            tickCount++
            getSystemService(NotificationManager::class.java).notify(ID, buildNotification())
            RunWidget.refresh(applicationContext)
            RunState.changed()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> begin()
            STOP -> finish()
        }
        return START_NOT_STICKY
    }

    private fun begin() {
        if (RunState.running) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "러닝 기록", NotificationManager.IMPORTANCE_LOW).apply {
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        })
        RunState.reset(); RunState.running = true
        tickCount = 0; hrSum = 0; hrN = 0; last = null
        startForeground(ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        val lm = getSystemService(LocationManager::class.java)
        try {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 3f, this)
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 4000, 5f, this)
        } catch (_: SecurityException) { }
        handler.post(tick)
    }

    private fun finish() {
        if (RunState.running) {
            RunState.running = false
            handler.removeCallbacks(tick)
            runCatching { getSystemService(LocationManager::class.java).removeUpdates(this) }
            val dur = (System.currentTimeMillis() - RunState.startMs) / 1000
            if (RunState.points.size >= 2 || dur > 10) {
                RunStore.save(this, SavedRun(RunState.startMs, RunState.startMs, dur, RunState.distanceM,
                    if (hrN > 0) (hrSum / hrN).toInt() else 0, RunState.points.toList()))
            }
            RunState.changed(); RunWidget.refresh(this)
        }
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onLocationChanged(l: Location) {
        if (!RunState.running || l.accuracy > 50f) return
        last?.let { p ->
            val d = p.distanceTo(l)
            if (d < 1f) return
            RunState.distanceM += d
        }
        last = l
        RunState.points.add(RunState.Pt(l.latitude, l.longitude, System.currentTimeMillis()))
        RunState.changed()
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, RunService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CH)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("뛰고보자 · ${RunState.timeStr()}  ·  ${RunState.distStr()}")
            .setContentText("페이스 ${RunState.paceStr()}/km  ·  심박 ${RunState.hrStr()}")
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_WORKOUT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(open)
            .addAction(0, "종료", stop)
            .build()
    }

    override fun onDestroy() { handler.removeCallbacks(tick); scope.cancel(); super.onDestroy() }
}
