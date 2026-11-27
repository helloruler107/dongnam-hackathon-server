package com.eudero.maplib

import android.graphics.*
import android.view.MotionEvent
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.hypot

/** 모든 추천 산책길을 한꺼번에 형광 연두 선으로 그리고 이름표를 붙인다. 누르면 선택. */
class CourseOverlay(private val d: Float) : Overlay() {
    var courses: List<Course> = emptyList()
    var selected: Course? = null
    var visible = true
    var onlySelected = false   // 길을 누르면 그 길만 보이고, 닫기(X)를 눌러야 다시 모두 보인다
    var onCourseTap: ((Course) -> Unit)? = null

    private val casing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF0A0B0E.toInt(); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val lime = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFFB9FA03.toInt(); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    // 겹쳐도 구분되도록 형광 연두의 미묘한 변주 (색 계열은 유지)
    private val shades = intArrayOf(0xFFB9FA03.toInt(), 0xFF8EFF3C.toInt(), 0xFFD6FF3F.toInt(), 0xFFA8FF70.toInt(), 0xFFC2FF00.toInt(), 0xFF7CFF52.toInt())
    private val widths = floatArrayOf(5.5f, 4.2f, 5.0f, 3.6f)
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xEE0D0F13.toInt() }
    private val pillSel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB9FA03.toInt() }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f * d; typeface = MapFonts.bold; textAlign = Paint.Align.CENTER }
    private val gp = GeoPoint(0.0, 0.0); private val pt = Point()

    private fun path(c: Course, proj: org.osmdroid.views.Projection): Path {
        val p = Path()
        for (l in c.lines) for (i in l.lat.indices) {
            gp.setCoords(l.lat[i], l.lon[i]); proj.toPixels(gp, pt)
            if (i == 0) p.moveTo(pt.x.toFloat(), pt.y.toFloat()) else p.lineTo(pt.x.toFloat(), pt.y.toFloat())
        }
        return p
    }

    override fun draw(c: Canvas, mv: MapView, shadow: Boolean) {
        if (shadow || !visible || courses.isEmpty()) return
        val proj = mv.projection; val z = mv.zoomLevelDouble
        val w = if (z >= 15) 5.5f else 4f
        val labels = ArrayList<Triple<Course, Float, Float>>()
        for (course in courses) {
            if (onlySelected && course !== selected) continue
            val p = path(course, proj); val sel = course === selected
            casing.strokeWidth = (w + 4.5f) * d; c.drawPath(p, casing)
            if (sel) { white.strokeWidth = (w + 3f) * d; c.drawPath(p, white) }
            val h = (course.code.hashCode() and 0x7fffffff)
            lime.color = shades[h % shades.size]; lime.strokeWidth = (if (sel) w else w * widths[(h / 7) % widths.size] / 5.5f) * d; c.drawPath(p, lime)
            val l = course.lines.maxByOrNull { it.lat.size }!!; val m = l.lat.size / 2
            gp.setCoords(l.lat[m], l.lon[m]); proj.toPixels(gp, pt); labels.add(Triple(course, pt.x.toFloat(), pt.y.toFloat()))
        }
        if (z < 12.5) return
        val used = ArrayList<RectF>()
        for ((course, x, y) in labels.sortedByDescending { it.first === selected }) {
            val label = course.badge + " " + course.name
            val tw = txt.measureText(label); val rc = RectF(x - tw / 2 - 9 * d, y - 28 * d, x + tw / 2 + 9 * d, y - 6 * d)
            if (used.any { RectF.intersects(it, rc) }) continue
            used.add(rc)
            val sel = course === selected
            c.drawRoundRect(rc, 11 * d, 11 * d, if (sel) pillSel else pill)
            txt.color = if (sel) 0xFF0D0F13.toInt() else Color.WHITE
            c.drawText(label, x, y - 12.5f * d, txt)
        }
    }

    override fun onSingleTapConfirmed(e: MotionEvent, mv: MapView): Boolean {
        if (!visible || courses.isEmpty()) return false
        val proj = mv.projection; val a = Point(); val b = Point()
        var best: Course? = null; var bd = 28f * d
        for (course in courses) for (l in course.lines) {
            if (onlySelected && course !== selected) continue
            gp.setCoords(l.lat[0], l.lon[0]); proj.toPixels(gp, a)
            for (i in 1 until l.lat.size) {
                gp.setCoords(l.lat[i], l.lon[i]); proj.toPixels(gp, b)
                val dist = seg(e.x, e.y, a.x.toFloat(), a.y.toFloat(), b.x.toFloat(), b.y.toFloat())
                if (dist < bd) { bd = dist; best = course }
                a.set(b.x, b.y)
            }
        }
        val c = best ?: return false
        selected = c; mv.invalidate(); onCourseTap?.invoke(c); return true
    }

    private fun seg(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay; val l2 = dx * dx + dy * dy
        val t = if (l2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }
}
