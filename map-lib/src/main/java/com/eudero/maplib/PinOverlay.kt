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
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = MapFonts.bold }
    private val gp = GeoPoint(0.0, 0.0); private val pt = Point()
    private class Item(val x: Float, val y: Float, val pins: List<Pin>)
    private var drawn: List<Item> = emptyList()

    private fun accent(kind: Int) = when (kind) { 3 -> 0xFFFF4D4D.toInt(); 1 -> 0xFFB9FA03.toInt(); 2 -> 0xFFFFFFFF.toInt(); else -> 0xFFB9FA03.toInt() }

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
            val top = list.maxByOrNull { if (it.kind == 3) 4 else it.kind }!!
            if (top.kind == 2 && list.all { it.kind == 2 }) {   // 내가 쓴 글: 확대했을 때만 보이는 작은 흰 점
                if (z >= 16.0) { fill.color = Color.WHITE; c.drawCircle(x, y, 5f * density, fill); ring.color = 0x66000000; ring.strokeWidth = 1.2f * density; c.drawCircle(x, y, 5f * density, ring) }
                continue
            }
            when {
                z < 14.5 -> { fill.color = accent(top.kind); c.drawCircle(x, y, (if (list.size > 1) 6f else 4f) * density, fill) }
                list.size > 1 -> {
                    glassBody(c, x, y, 14f * density, accent(top.kind))
                    white.color = Color.WHITE; white.textSize = 12f * density; c.drawText(list.size.toString(), x, y + 4.5f * density, white)
                }
                else -> bubble(c, x, y, list[0])
            }
        }
        drawn = out
    }

    /** 유리 느낌 원: 반투명 어두운 채움 + 위쪽 밝은 빛 + 색깔 테두리 */
    private fun glassBody(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        fill.shader = LinearGradient(x, y - r, x, y + r, 0xCC3A4250.toInt(), 0xCC12151A.toInt(), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, fill); fill.shader = null
        ring.color = color; ring.strokeWidth = 2.4f * density; c.drawCircle(x, y, r, ring)
        ring.color = 0x55FFFFFF; ring.strokeWidth = 1f * density; c.drawCircle(x, y, r - 3f * density, ring)
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private fun bubble(c: Canvas, x: Float, y: Float, p: Pin) {
        val r = 14f * density; val col = accent(p.kind); val cy = y - r * 1.9f
        // 뾰족한 끝 (유리 물방울 꼬리)
        val tail = Path().apply { moveTo(x, y); lineTo(x - 7 * density, cy + r * 0.6f); lineTo(x + 7 * density, cy + r * 0.6f); close() }
        fill.color = 0xCC1A1E25.toInt(); c.drawPath(tail, fill)
        ring.color = col; ring.strokeWidth = 2f * density; c.drawPath(tail, ring)
        glassBody(c, x, cy, r, col)
        val ic = p.icon
        if (ic != null && !p.warn) {
            val clip = Path().apply { addCircle(x, cy, r - 3.2f * density, Path.Direction.CW) }
            c.save(); c.clipPath(clip); c.drawBitmap(ic, null, RectF(x - r, cy - r, x + r, cy + r), Paint(Paint.FILTER_BITMAP_FLAG)); c.restore()
        } else {
            white.color = col; white.textSize = 16f * density; c.drawText(if (p.warn) "!" else "♥", x, cy + 5.8f * density, white)
        }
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
