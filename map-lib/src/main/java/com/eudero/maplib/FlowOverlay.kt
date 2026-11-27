package com.eudero.maplib

import android.graphics.*
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.atan2
import kotlin.math.hypot

/** 안내 경로 위에서 가는 방향으로 흘러가는 화살표 애니메이션. phase 는 0..1 로 계속 돈다. */
class FlowOverlay(private val d: Float) : Overlay() {
    var path: List<GeoPoint> = emptyList()
    var phase = 0f
    private val gp = GeoPoint(0.0, 0.0); private val pt = Point()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0D0F13.toInt(); style = Paint.Style.STROKE; strokeWidth = 2.2f * d; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }

    override fun draw(c: Canvas, mv: MapView, shadow: Boolean) {
        if (shadow || path.size < 2) return
        val proj = mv.projection
        val xs = FloatArray(path.size); val ys = FloatArray(path.size)
        for (i in path.indices) { gp.setCoords(path[i].latitude, path[i].longitude); proj.toPixels(gp, pt); xs[i] = pt.x.toFloat(); ys[i] = pt.y.toFloat() }
        val spacing = 34f * d
        var carry = phase * spacing   // 첫 화살표 위치. phase가 커질수록 경로를 따라 앞으로 흘러간다
        val arrow = Path()
        for (i in 0 until path.size - 1) {
            val dx = xs[i + 1] - xs[i]; val dy = ys[i + 1] - ys[i]; val len = hypot(dx, dy)
            if (len < 0.5f) continue
            var s = carry
            val ang = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
            while (s <= len) {
                val x = xs[i] + dx * s / len; val y = ys[i] + dy * s / len
                if (x > -40 && x < mv.width + 40 && y > -40 && y < mv.height + 40) {
                    c.save(); c.translate(x, y); c.rotate(ang)
                    arrow.rewind(); arrow.moveTo(-3f * d, -3.4f * d); arrow.lineTo(2.4f * d, 0f); arrow.lineTo(-3f * d, 3.4f * d)
                    c.drawPath(arrow, fill); c.restore()
                }
                s += spacing
            }
            carry = s - len
        }
    }
}
