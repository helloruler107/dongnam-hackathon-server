package com.eudero.gano.run

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArrayList

/** 러닝 진행 상태(싱글톤). 서비스가 쓰고 화면/위젯이 읽는다. */
object RunState {
    data class Pt(val lat: Double, val lon: Double, val t: Long)

    @Volatile var running = false
    @Volatile var startMs = 0L
    @Volatile var distanceM = 0.0
    @Volatile var hr = 0
    @Volatile var hrSource = ""
    val points = CopyOnWriteArrayList<Pt>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())

    fun listen(l: () -> Unit) { listeners.add(l) }
    fun unlisten(l: () -> Unit) { listeners.remove(l) }
    fun changed() { main.post { listeners.forEach { it() } } }

    fun reset() { distanceM = 0.0; hr = 0; hrSource = ""; points.clear(); startMs = System.currentTimeMillis() }

    fun elapsedSec(): Long = if (running) (System.currentTimeMillis() - startMs) / 1000 else 0

    fun timeStr(sec: Long = elapsedSec()): String {
        val h = sec / 3600; val m = sec % 3600 / 60; val s = sec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
    }
    fun paceStr(sec: Long = elapsedSec(), dist: Double = distanceM): String {
        if (dist < 20) return "--'--\""
        val p = sec / (dist / 1000.0)
        return "%d'%02d\"".format((p / 60).toInt(), (p % 60).toInt())
    }
    fun distStr(dist: Double = distanceM) = "%.2f km".format(dist / 1000.0)
    fun hrStr() = if (hr > 0) "$hr bpm" else "-- bpm"
}
