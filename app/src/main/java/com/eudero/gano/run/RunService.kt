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
        const val START = "start"; const val STOP = "stop"; const val SIM = "sim"
        private const val CH = "run"; private const val ID = 7
        fun start(c: Context) { c.startForegroundService(Intent(c, RunService::class.java).setAction(START)) }
        /** 시연용 시험 달리기: 안내 경로를 따라 자동으로 달린다 (알림창 버튼으로만 시작). */
        fun startSim(c: Context) { c.startForegroundService(Intent(c, RunService::class.java).setAction(SIM)) }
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
            if (RunState.sim) { simStep(); if (!RunState.running) return }
            getSystemService(NotificationManager::class.java).notify(ID, buildNotification())
            RunWidget.refresh(applicationContext)
            RunState.changed()
            handler.postDelayed(this, 1000)
        }
    }

    /** 시험 달리기: 1초마다 12m씩 안내 경로를 따라 이동 */
    private fun simStep() {
        val p = RunState.simPath ?: return
        simPos += 20.0
        if (simPos >= simCum.last()) { finish(); return }
        var i = 1; while (i < simCum.size - 1 && simCum[i] < simPos) i++
        val t = ((simPos - simCum[i - 1]) / (simCum[i] - simCum[i - 1]).coerceAtLeast(0.1)).coerceIn(0.0, 1.0)
        val la = p[i - 1].latitude + (p[i].latitude - p[i - 1].latitude) * t; val lo = p[i - 1].longitude + (p[i].longitude - p[i - 1].longitude) * t
        RunState.distanceM = simPos
        RunState.points.add(RunState.Pt(la, lo, System.currentTimeMillis()))
        RunState.hr = 120 + (simPos / 40).toInt() % 25; RunState.hrSource = "시험"
        checkArrive(la, lo)
    }

    /** 완주 목표: 선택한 길의 종점 30m 안에 도착하면 자동으로 끝낸다 */
    private fun checkArrive(lat: Double, lon: Double) {
        if (RunState.goalType != 3 || !RunState.running) return
        val end = RunState.simPath?.lastOrNull() ?: return
        if (RunState.distanceM > 100 && end.distanceToAsDouble(org.osmdroid.util.GeoPoint(lat, lon)) <= 30.0) {
            RunState.completed = true; buzz()
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(9, Notification.Builder(this, CH).setSmallIcon(R.drawable.ic_stat_run).setContentTitle("완주했어요! 🎉")
                .setContentText("${RunState.distStr()} · ${RunState.timeStr()} 수고했어요").setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(this, 12, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build())
            finish()
        }
    }

    private fun buzz() {
        runCatching { getSystemService(Vibrator::class.java).vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 250), -1)) }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) { START -> begin(false); SIM -> begin(true); STOP -> finish() }
        return START_NOT_STICKY
    }

    private var simCum = DoubleArray(0); private var simPos = 0.0

    private fun begin(sim: Boolean) {
        if (RunState.running) return
        if (sim && (RunState.simPath?.size ?: 0) < 2) { stopSelf(); return }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "러닝 기록", NotificationManager.IMPORTANCE_LOW).apply { lockscreenVisibility = Notification.VISIBILITY_PUBLIC })
        RunState.reset(); RunState.running = true; RunState.sim = sim; RunState.completed = false
        tickCount = 0; hrSum = 0; hrN = 0; last = null
        if (sim) { val p = RunState.simPath!!; simCum = DoubleArray(p.size); for (i in 1 until p.size) simCum[i] = simCum[i - 1] + p[i - 1].distanceToAsDouble(p[i]); simPos = 0.0 }
        startForeground(ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
        val lm = getSystemService(LocationManager::class.java)
        if (!sim) try {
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
            var dur = (System.currentTimeMillis() - RunState.startMs) / 1000
            if (RunState.sim) dur = (RunState.distanceM / 1000.0 * 330).toLong()   // 시험 달리기: 현실적인 페이스(5'30")로 기록
            if (RunState.points.size >= 2 || dur > 10) {
                val run = SavedRun(RunState.startMs, RunState.startMs, dur, RunState.distanceM, if (hrN > 0) (hrSum / hrN).toInt() else if (RunState.sim) 138 else 0, RunState.points.toList(), RunState.courseName)
                runCatching { RunStore.save(this, run) }.onFailure { android.util.Log.e("Run", "save failed", it) }
                runCatching { RouteIcon.save(this, run) } // 달린 길을 PNG 아이콘으로 저장
            }
            RunState.sim = false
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
        checkArrive(l.latitude, l.longitude)
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, RunService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val remain = RunState.remainStr()
        val b = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_stat_run)
            .setContentTitle("러닝 중 · ${RunState.distStr()}")
            .setContentText("${RunState.timeStr()}  ·  ${RunState.paceStr()}/km")
            .setOngoing(true).setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_WORKOUT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setUsesChronometer(true).setWhen(RunState.startMs).setShowWhen(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stat_run), "종료", stop).build())
        if (RunState.simPath != null && !RunState.sim) b.addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stat_run), "시험", PendingIntent.getService(this, 3, Intent(this, RunService::class.java).setAction(SIM), PendingIntent.FLAG_IMMUTABLE)).build())
        return b.build()
    }

    override fun onDestroy() { handler.removeCallbacks(tick); scope.cancel(); super.onDestroy() }
}
