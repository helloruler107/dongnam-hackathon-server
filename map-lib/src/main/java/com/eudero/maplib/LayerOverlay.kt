package com.eudero.maplib

import android.graphics.*
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay

/** 코스를 선택했을 때 켜지는 2개 레이어: 경사 구간 / 신호등·횡단보도. */
class LayerOverlay(private val d: Float) : Overlay() {
    var segs: List<Seg> = emptyList()
    var dots: List<Dot> = emptyList()
    var showSlope = false
    var showCross = false
    var drawSlope = true
    var drawDots = true
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF0A0B0E.toInt(); strokeWidth = 1f * d }
    private val gp = GeoPoint(0.0, 0.0); private val a = Point(); private val b = Point()

    override fun draw(c: Canvas, mv: MapView, shadow: Boolean) {
        if (shadow) return
        val proj = mv.projection
        if (drawSlope && showSlope) for (s in segs) {
            gp.setCoords(s.aLat, s.aLon); proj.toPixels(gp, a); gp.setCoords(s.bLat, s.bLon); proj.toPixels(gp, b)
            line.color = when { s.grade >= 20 -> 0xFFFF1744.toInt(); s.grade >= 15 -> 0xFFFF7043.toInt(); else -> 0xFFFFC107.toInt() }
            line.strokeWidth = 6f * d
            c.drawLine(a.x.toFloat(), a.y.toFloat(), b.x.toFloat(), b.y.toFloat(), line)
        }
        if (drawDots && showCross && mv.zoomLevelDouble >= 14) for (p in dots) {
            gp.setCoords(p.lat, p.lon); proj.toPixels(gp, a)
            dot.color = if (p.signal) 0xFFFFEA00.toInt() else 0xFFFFFFFF.toInt()
            val r = (if (p.signal) 4.2f else 2.8f) * d
            c.drawCircle(a.x.toFloat(), a.y.toFloat(), r, dot); c.drawCircle(a.x.toFloat(), a.y.toFloat(), r, ring)
        }
    }
}
