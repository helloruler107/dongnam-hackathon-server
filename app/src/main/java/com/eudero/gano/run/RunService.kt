package com.eudero.gano.run

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import com.eudero.gano.R
import com.eudero.gano.data.RouteIcon
import com.eudero.gano.data.RunStore
import com.eudero.gano.data.SavedRun
import com.eudero.gano.health.HeartRate
import com.eudero.gano.ui.MainActivity
import kotlinx.coroutines.*

/** 포그라운드 서비스: 화면이 꺼져도 기록 + 알림(잠금화면/상단 칩/Now Bar) + 홈 위젯 갱신. */
class RunService : Service(), LocationListener {
    companion object {
        const val START = "start"; const val STOP = "stop"
        private const val CH = "run"; private const val ID = 7
        fun start(c: Context, goalType: Int, goalValue: Double, phases: Boolean) {
            RunState.goalType = goalType; RunState.goalValue = goalValue; RunState.phasesOn = phases
            c.startForegroundService(Intent(c, RunService::class.java).setAction(START))
        }
        fun stop(c: Context) = c.startService(Intent(c, RunService::class.java).setAction(STOP))
    }

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var tickCount = 0
    private var hrSum = 0L; private var hrN = 0
    private var last: Location? = null
    private var lastPhase = ""

    private val tick = object : Runnable {
        override fun run() {
            if (!RunState.running) return
            if (tickCount % 5 == 0) scope.launch {
                val (bpm, src) = HeartRate.latest(applicationContext)
                RunState.hr = bpm; RunState.hrSource = src; hrSum += bpm; hrN++
            }
            tickCount++
            val ph = RunState.phaseName()
            if (lastPhase.isNotEmpty() && ph != lastPhase && RunState.goalType != 0) buzz()
            lastPhase = ph
            getSystemService(NotificationManager::class.java).notify(ID, buildNotification())
            RunWidget.refresh(applicationContext)
            RunState.changed()
            handler.postDelayed(this, 1000)
        }
    }

    private fun buzz() {
        runCatching { getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 250), -1)) }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) { START -> begin(); STOP -> finish() }
        return START_NOT_STICKY
    }

    private fun begin() {
        if (RunState.running) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "러닝 기록", NotificationManager.IMPORTANCE_LOW).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        val gt = RunState.goalType; val gv = RunState.goalValue; val ph = RunState.phasesOn
        RunState.reset(); RunState.goalType = gt; RunState.goalValue = gv; RunState.phasesOn = ph; RunState.running = true
        tickCount = 0; hrSum = 0; hrN = 0; last = null; lastPhase = RunState.phaseName()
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
                val run = SavedRun(RunState.startMs, RunState.startMs, dur, RunState.distanceM, if (hrN > 0) (hrSum / hrN).toInt() else 0, RunState.points.toList())
                RunStore.save(this, run)
                runCatching { RouteIcon.save(this, run) } // 달린 길을 PNG 아이콘으로 저장
            }
            RunState.changed(); RunWidget.refresh(this)
        }
        scope.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onLocationChanged(l: Location) {
        if (!RunState.running || l.accuracy > 50f) return
        last?.let { p -> val d = p.distanceTo(l); if (d < 1f) return; RunState.distanceM += d }
        last = l
        RunState.points.add(RunState.Pt(l.latitude, l.longitude, System.currentTimeMillis()))
        RunState.changed()
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, RunService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val remain = RunState.remainStr()
        val b = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat_run)
            .setContentTitle("${RunState.phaseName()} · ${RunState.distStr()}")
            .setContentText("${RunState.timeStr()}  ·  ${RunState.paceStr()}/km" + if (remain.isNotEmpty()) "  ·  $remain" else "")
            .setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_WORKOUT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setUsesChronometer(true).setWhen(RunState.startMs).setShowWhen(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stat_run), "종료", stop).build())
        if (Build.VERSION.SDK_INT >= 36) runCatching { // 안드로이드 16 실시간 알림(삼성 Now Bar·상단 칩)
            b.addExtras(android.os.Bundle().apply { putBoolean("android.requestPromotedOngoing", true); putString("android.shortCriticalText", "%.1fkm".format(RunState.distanceM / 1000.0)) })
            val p = RunState.progress()
            if (p >= 0) b.setStyle(Notification.ProgressStyle().setProgress((p * 100).toInt())
                .setProgressSegments(if (RunState.phasesOn) listOf(Notification.ProgressStyle.Segment(15), Notification.ProgressStyle.Segment(70), Notification.ProgressStyle.Segment(15)) else listOf(Notification.ProgressStyle.Segment(100))))
        }
        return b.build()
    }

    override fun onDestroy() { handler.removeCallbacks(tick); scope.cancel(); super.onDestroy() }
}
