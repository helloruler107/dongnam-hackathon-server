package com.eudero.maplib

import android.graphics.*
import android.view.MotionEvent
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.hypot

/** 길(노란 선) + 길 이름 표시 + 탭으로 선택. */
class RoadOverlay(private val density: Float) : Overlay() {
    var roads: List<Road> = emptyList()
    var selected: Road? = null
    var tapEnabled = true
    var visible = true
    var onRoadTap: ((Road, GeoPoint) -> Unit)? = null

    private val casing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF0A0B0E.toInt(); alpha = 170; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val walkP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF8C95A3.toInt(); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val roadP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF7C828C.toInt(); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val selP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFFFFFFF.toInt(); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f * density; textAlign = Paint.Align.CENTER; typeface = MapFonts.bold }
    private val halo = Paint(txt).apply { style = Paint.Style.STROKE; strokeWidth = 3f * density; color = 0xFF0A0B0E.toInt() }
    private val wPath = Path(); private val rPath = Path()
    private val gp = GeoPoint(0.0, 0.0); private val pt = Point()

    override fun draw(c: Canvas, mv: MapView, shadow: Boolean) {
        if (shadow || !visible || roads.isEmpty()) return
        val z = mv.zoomLevelDouble
        if (z < 12.0) return
        val bb = mv.boundingBox; val proj = mv.projection
        wPath.rewind(); rPath.rewind()
        casing.strokeWidth = (if (z >= 16) 8f else 6f) * density
        walkP.strokeWidth = (if (z >= 16) 5f else 3.5f) * density
        roadP.strokeWidth = (if (z >= 16) 3.5f else 2.5f) * density
        val isWalk = ArrayList<Boolean>(); val seen = HashSet<String>(); val labels = ArrayList<Triple<String, Float, Region>>(); val lx = ArrayList<Float>(); val ly = ArrayList<Float>()
        for (r in roads) {
            if (r.maxLat < bb.latSouth || r.minLat > bb.latNorth || r.maxLon < bb.lonWest || r.minLon > bb.lonEast) continue
            if (z < 14.0 && !r.major) continue
            if (z < 15.5 && !r.major && r.name.isEmpty()) continue
            val p = if (r.walk) wPath else rPath
            for (i in r.lat.indices) {
                gp.setCoords(r.lat[i], r.lon[i]); proj.toPixels(gp, pt)
                if (i == 0) p.moveTo(pt.x.toFloat(), pt.y.toFloat()) else p.lineTo(pt.x.toFloat(), pt.y.toFloat())
            }
            if (z >= 15.5 && r.name.isNotEmpty() && r.lat.size >= 2 && seen.add(r.name)) {
                val m = r.lat.size / 2; gp.setCoords(r.lat[m], r.lon[m]); proj.toPixels(gp, pt)
                labels.add(Triple(r.name, 0f, r.region)); isWalk.add(r.walk); lx.add(pt.x.toFloat()); ly.add(pt.y.toFloat())
            }
        }
        c.drawPath(rPath, casing); c.drawPath(wPath, casing)
        c.drawPath(rPath, roadP); c.drawPath(wPath, walkP)
        selected?.let { s ->
            val sp = Path()
            for (i in s.lat.indices) { gp.setCoords(s.lat[i], s.lon[i]); proj.toPixels(gp, pt); if (i == 0) sp.moveTo(pt.x.toFloat(), pt.y.toFloat()) else sp.lineTo(pt.x.toFloat(), pt.y.toFloat()) }
            selP.strokeWidth = 7f * density; c.drawPath(sp, selP)
        }
        val used = ArrayList<RectF>()
        for (k in labels.indices) {
            val (name, _, reg) = labels[k]
            val w = txt.measureText(name); val x = lx[k]; val y = ly[k]
            val rc = RectF(x - w / 2, y - 14 * density, x + w / 2, y + 4 * density)
            if (used.any { RectF.intersects(it, rc) }) continue
            used.add(rc); txt.color = if (isWalk[k]) 0xFFB8BEC8.toInt() else 0xFF9AA0A9.toInt()
            c.drawText(name, x, y, halo); c.drawText(name, x, y, txt)
        }
    }

    override fun onSingleTapConfirmed(e: MotionEvent, mv: MapView): Boolean {
        if (!tapEnabled || roads.isEmpty() || mv.zoomLevelDouble < 14.0) return false
        val proj = mv.projection; val bb = mv.boundingBox
        var best: Road? = null; var bestD = 30f * density
        val a = Point(); val b = Point()
        for (r in roads) {
            if (r.maxLat < bb.latSouth || r.minLat > bb.latNorth || r.maxLon < bb.lonWest || r.minLon > bb.lonEast) continue
            if (mv.zoomLevelDouble < 15.5 && !r.major && r.name.isEmpty()) continue
            gp.setCoords(r.lat[0], r.lon[0]); proj.toPixels(gp, a)
            for (i in 1 until r.lat.size) {
                gp.setCoords(r.lat[i], r.lon[i]); proj.toPixels(gp, b)
                val d = segDist(e.x, e.y, a.x.toFloat(), a.y.toFloat(), b.x.toFloat(), b.y.toFloat())
                if (d < bestD) { bestD = d; best = r }
                a.set(b.x, b.y)
            }
        }
        val r = best ?: return false
        selected = r; mv.invalidate()
        val g = proj.fromPixels(e.x.toInt(), e.y.toInt())
        onRoadTap?.invoke(r, GeoPoint(g.latitude, g.longitude))
        return true
    }

    private fun segDist(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay; val l2 = dx * dx + dy * dy
        val t = if (l2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }
}
