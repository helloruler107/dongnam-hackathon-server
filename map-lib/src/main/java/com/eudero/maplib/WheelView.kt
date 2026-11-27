package com.eudero.maplib

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** 롤(LoL) 핑 휠 같은 원형 메뉴. 손가락을 그 방향으로 끌어 놓으면 선택. */
class WheelView(ctx: Context) : View(ctx) {
    class Item(val icon: String, val label: String, val centerDeg: Float, val color: Int, var bmp: android.graphics.Bitmap? = null)

    var items: List<Item> = emptyList()
    var selected = -1; private set
    private var cx = 0f; private var cy = 0f
    private var active = false
    private val d = resources.displayMetrics.density
    private val outer = 92f * d; private val inner = 34f * d
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = MapFonts.bold }

    fun open(x: Float, y: Float, w: Int, h: Int) {
        cx = x.coerceIn(outer + 8 * d, (w - outer - 8 * d).coerceAtLeast(outer + 8 * d))
        cy = y.coerceIn(outer + 8 * d, (h - outer - 8 * d).coerceAtLeast(outer + 8 * d))
        selected = -1; active = true; visibility = VISIBLE; invalidate()
        pivotX = cx; pivotY = cy; scaleX = 0.7f; scaleY = 0.7f; alpha = 0f
        animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(160).start()
    }
    fun close() { active = false; selected = -1; visibility = GONE }

    /** @return 선택이 바뀌었으면 true */
    fun move(x: Float, y: Float): Boolean {
        val dx = x - cx; val dy = y - cy
        var s = -1
        if (hypot(dx, dy) > inner) {
            val ang = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
            var best = 60f
            items.forEachIndexed { i, it ->
                val diff = abs(((ang - it.centerDeg + 540f) % 360f) - 180f)
                if (diff < best) { best = diff; s = i }
            }
        }
        if (s != selected) { selected = s; invalidate(); return true }
        return false
    }

    override fun onDraw(c: Canvas) {
        if (!active) return
        val rect = RectF(cx - outer, cy - outer, cx + outer, cy + outer)
        items.forEachIndexed { i, it ->
            fill.color = if (i == selected) it.color else 0xCC14171C.toInt()
            c.drawArc(rect, it.centerDeg - 58f, 116f, true, fill)
        }
        fill.color = 0xEE0D0F13.toInt(); c.drawCircle(cx, cy, inner, fill)
        fill.color = 0xFFB9FA03.toInt(); c.drawCircle(cx, cy, 5f * d, fill)
        items.forEachIndexed { i, it ->
            val a = Math.toRadians(it.centerDeg.toDouble()); val r = (outer + inner) / 2f + 4f * d
            val x = cx + (r * cos(a)).toFloat(); val y = cy + (r * sin(a)).toFloat()
            val on = i == selected
            text.color = if (on) 0xFF0D0F13.toInt() else Color.WHITE
            val bm = it.bmp
            if (bm != null) c.drawBitmap(bm, null, RectF(x - 17f * d, y - 20f * d, x + 17f * d, y + 14f * d), null) else { text.textSize = 22f * d; c.drawText(it.icon, x, y + 2f * d, text) }
            text.textSize = 11f * d; c.drawText(it.label, x, y + 18f * d, text)
        }
    }
}
