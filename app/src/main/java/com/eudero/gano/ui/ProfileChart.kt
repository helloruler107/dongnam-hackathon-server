package com.eudero.gano.ui

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.abs

/** 길을 일자로 편 고도 그래프. 선으로 이어서 경사가 높으면 빨강, 낮으면 파랑. */
class ProfileChart(ctx: Context) : View(ctx) {
    var pts: List<Pair<Int, Float>> = emptyList()
        set(v) { field = v; invalidate() }
    private val d = resources.displayMetrics.density
    private val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 3.2f * d }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9AA0A9.toInt(); textSize = 11f * d }
    private val grid = Paint().apply { color = 0x22FFFFFF; strokeWidth = 1f }

    fun gradeColor(g: Float, alpha: Int = 255): Int {
        val t = (abs(g) / 8f).coerceIn(0f, 1f)
        val a = 0xFF2979FF.toInt(); val b = 0xFFFF1744.toInt()
        fun l(x: Int, y: Int) = (x + (y - x) * t).toInt()
        return Color.argb(alpha, l(Color.red(a), Color.red(b)), l(Color.green(a), Color.green(b)), l(Color.blue(a), Color.blue(b)))
    }

    override fun onDraw(c: Canvas) {
        if (pts.size < 3) return
        val left = 34 * d; val right = width - 8 * d; val top = 8 * d; val bottom = height - 22 * d
        val total = pts.last().first.toFloat().coerceAtLeast(1f)
        val emin = pts.minOf { it.second }; val emax = pts.maxOf { it.second }
        val lo = emin - 2f; val hi = maxOf(emax + 2f, lo + 12f)
        fun x(dist: Int) = left + (right - left) * dist / total
        fun y(e: Float) = bottom - (bottom - top) * (e - lo) / (hi - lo)
        for (k in 0..4) { val yy = top + (bottom - top) * k / 4f; c.drawLine(left, yy, right, yy, grid) }
        var km = 500; while (km < total) { c.drawLine(x(km), top, x(km), bottom, grid); km += 500 }
        for (i in 0 until pts.size - 1) {
            val k = 3; val a0 = pts[maxOf(0, i - k)]; val b0 = pts[minOf(pts.size - 1, i + k)]
            val g = if (b0.first != a0.first) (b0.second - a0.second) / (b0.first - a0.first).toFloat() * 100f * (if (b0.first > a0.first) 1 else -1) else 0f
            val p = pts[i]; val q = pts[i + 1]
            val path = Path().apply { moveTo(x(p.first), bottom); lineTo(x(p.first), y(p.second)); lineTo(x(q.first), y(q.second)); lineTo(x(q.first), bottom); close() }
            fillP.color = gradeColor(g, 70); c.drawPath(path, fillP)
            strokeP.color = gradeColor(g); c.drawLine(x(p.first), y(p.second), x(q.first), y(q.second), strokeP)
        }
        txt.textAlign = Paint.Align.RIGHT
        c.drawText("${hi.toInt()}m", left - 4 * d, top + 10 * d, txt); c.drawText("${lo.toInt()}m", left - 4 * d, bottom, txt)
        txt.textAlign = Paint.Align.LEFT; c.drawText("0", left, height - 6 * d, txt)
        txt.textAlign = Paint.Align.RIGHT; c.drawText("%.1f km".format(total / 1000f), right, height - 6 * d, txt)
    }
}
