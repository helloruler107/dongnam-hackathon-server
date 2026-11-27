package com.eudero.maplib

import android.graphics.*
import android.view.MotionEvent
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.hypot

/** 말풍선 핀(♥ 사람 글, ! 경고). 멀리서 보면 작은 점/숫자 클러스터로 줄어든다. */
class PinOverlay(private val density: Float) : Overlay() {
    var pins: List<Pin> = emptyList()
    var onPinTap: ((Pin) -> Unit)? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val gp = GeoPoint(0.0, 0.0); private val pt = Point()
    private class Item(val x: Float, val y: Float, val pins: List<Pin>)
    private var drawn: List<Item> = emptyList()

    private fun color(warn: Boolean) = if (warn) 0xFFE53935.toInt() else 0xFFB6FF1A.toInt()

    override fun draw(c: Canvas, mv: MapView, shadow: Boolean) {
        if (shadow || pins.isEmpty()) return
        val z = mv.zoomLevelDouble; val proj = mv.projection; val bb = mv.boundingBox
        val cell = when { z >= 16.5 -> 0f; z >= 14.5 -> 56f * density; else -> 36f * density }
        val buckets = LinkedHashMap<Long, MutableList<Pin>>(); val pos = HashMap<Long, FloatArray>()
        var idx = 0L
        for (p in pins) {
            if (p.lat < bb.latSouth || p.lat > bb.latNorth || p.lon < bb.lonWest || p.lon > bb.lonEast) continue
            gp.setCoords(p.lat, p.lon); proj.toPixels(gp, pt)
            val key = if (cell == 0f) idx++ else (pt.x / cell).toLong() * 100000L + (pt.y / cell).toLong()
            buckets.getOrPut(key) { ArrayList() }.add(p)
            val a = pos.getOrPut(key) { floatArrayOf(0f, 0f, 0f) }; a[0] += pt.x.toFloat(); a[1] += pt.y.toFloat(); a[2] += 1f
        }
        val out = ArrayList<Item>()
        for ((k, list) in buckets) {
            val a = pos[k]!!; val x = a[0] / a[2]; val y = a[1] / a[2]
            out.add(Item(x, y, list))
            val warn = list.any { it.warn }
            fill.color = color(warn)
            when {
                z < 14.5 -> c.drawCircle(x, y, (if (list.size > 1) 6f else 4f) * density, fill)
                list.size > 1 -> {
                    c.drawCircle(x, y, 14f * density, fill); white.color = if (warn) Color.WHITE else 0xFF0D0F13.toInt(); white.textSize = 12f * density
                    c.drawText(list.size.toString(), x, y + 4.5f * density, white)
                }
                else -> bubble(c, x, y, list[0].warn)
            }
        }
        drawn = out
    }

    private fun bubble(c: Canvas, x: Float, y: Float, warn: Boolean) {
        val r = 13f * density
        fill.color = color(warn)
        val path = Path().apply { moveTo(x, y); lineTo(x - 6 * density, y - r * 1.1f); lineTo(x + 6 * density, y - r * 1.1f); close() }
        c.drawPath(path, fill)
        c.drawCircle(x, y - r * 1.9f, r, fill)
        white.color = if (warn) Color.WHITE else 0xFF0D0F13.toInt(); white.textSize = 15f * density
        c.drawText(if (warn) "!" else "♥", x, y - r * 1.9f + 5.5f * density, white)
    }

    override fun onSingleTapConfirmed(e: MotionEvent, mv: MapView): Boolean {
        var best: Item? = null; var bd = 30f * density
        for (it in drawn) {
            val d = hypot(e.x - it.x, e.y - (it.y - 20f * density))
            if (d < bd) { bd = d; best = it }
        }
        val b = best ?: return false
        if (b.pins.size == 1) onPinTap?.invoke(b.pins[0])
        else { // 클러스터: 그 위치로 확대
            val g = mv.projection.fromPixels(b.x.toInt(), b.y.toInt())
            mv.controller.animateTo(GeoPoint(g.latitude, g.longitude), mv.zoomLevelDouble + 2.0, 400L)
        }
        return true
    }
}
