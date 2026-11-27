package com.eudero.gano.ui

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.abs

/** 꼬불꼬불한 길을 일자로 편 고도 그래프. 경사가 높으면 빨강, 낮으면 파랑. */
class ProfileChart(ctx: Context) : View(ctx) {
    var pts: List<Pair<Int, Float>> = emptyList()
    private val d = resources.displayMetrics.density
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9AA0A9.toInt(); textSize = 11f * d }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.6f * d }

    fun gradeColor(g: Float): Int {
        val t = (abs(g) / 8f).coerceIn(0f, 1f)
        val a = 0xFF2979FF.toInt(); val b = 0xFFFF1744.toInt()
        fun l(x: Int, y: Int) = (x + (y - x) * t).toInt()
        return Color.rgb(l(Color.red(a), Color.red(b)), l(Color.green(a), Color.green(b)), l(Color.blue(a), Color.blue(b)))
    }

    private val grid = Paint().apply { color = 0x22FFFFFF; strokeWidth = 1f }
    override fun onDraw(c: Canvas) {
        if (pts.size < 3) return
        val left = 34 * d; val right = width - 8 * d; val top = 8 * d; val bottom = height - 22 * d
        val total = pts.last().first.toFloat().coerceAtLeast(1f)
        val emin = pts.minOf { it.second }; val emax = pts.maxOf { it.second }
        val lo = emin - 2f; val hi = maxOf(emax + 2f, lo + 12f)
        fun x(dist: Int) = left + (right - left) * dist / total
        fun y(e: Float) = bottom - (bottom - top) * (e - lo) / (hi - lo)
        // 트랙 레인처럼 가로 선 + 500m 세로 눈금
        for (k in 0..4) { val yy = top + (bottom - top) * k / 4f; c.drawLine(left, yy, right, yy, grid) }
        var km = 500; while (km < total) { c.drawLine(x(km), top, x(km), bottom, grid); km += 500 }
        val path = Path()
        for (i in pts.indices) {
            val k = 3; val a = pts[maxOf(0, i - k)]; val b = pts[minOf(pts.size - 1, i + k)]
            val g = if (b.first > a.first) (b.second - a.second) / (b.first - a.first) * 100f else 0f
            bar.color = gradeColor(g)
            val x0 = x(pts[i].first); val x1 = if (i < pts.size - 1) x(pts[i + 1].first) else x0 + 1
            c.drawRect(x0, y(pts[i].second), x1 + 1f, bottom, bar)
            if (i == 0) path.moveTo(x0, y(pts[i].second)) else path.lineTo(x0, y(pts[i].second))
        }
        c.drawPath(path, line)
        txt.textAlign = Paint.Align.RIGHT
        c.drawText("${hi.toInt()}m", left - 4 * d, top + 10 * d, txt); c.drawText("${lo.toInt()}m", left - 4 * d, bottom, txt)
        txt.textAlign = Paint.Align.LEFT; c.drawText("0", left, height - 6 * d, txt)
        txt.textAlign = Paint.Align.RIGHT; c.drawText("%.1f km".format(total / 1000f), right, height - 6 * d, txt)
    }
}
