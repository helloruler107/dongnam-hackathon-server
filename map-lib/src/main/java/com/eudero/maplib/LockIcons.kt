package com.eudero.maplib

import android.graphics.*

/** 글래스 느낌의 자물쇠 아이콘(잠김/열림)을 직접 그린다 */
object LockIcons {
    fun draw(size: Int, locked: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); val c = Canvas(bmp)
        val s = size / 100f
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 8f * s; strokeCap = Paint.Cap.ROUND; color = 0xFFEAF2FF.toInt() }
        // 걸쇠
        val sh = Path()
        if (locked) { sh.moveTo(33 * s, 48 * s); sh.lineTo(33 * s, 36 * s); sh.arcTo(RectF(33 * s, 14 * s, 67 * s, 58 * s), 180f, 180f); sh.lineTo(67 * s, 48 * s) }
        else { sh.moveTo(33 * s, 48 * s); sh.lineTo(33 * s, 30 * s); sh.arcTo(RectF(33 * s, 10 * s, 67 * s, 50 * s), 180f, 180f); sh.lineTo(67 * s, 36 * s) }
        c.drawPath(sh, line)
        // 몸통 (유리처럼: 반투명 채움 + 밝은 윤곽 + 위쪽 빛)
        val body = RectF(24 * s, 46 * s, 76 * s, 88 * s)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, body.top, 0f, body.bottom, 0xCCFFFFFF.toInt(), 0x66B9FA03, Shader.TileMode.CLAMP) }
        c.drawRoundRect(body, 10 * s, 10 * s, fill)
        line.strokeWidth = 4f * s; c.drawRoundRect(body, 10 * s, 10 * s, line)
        val key = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF14171C.toInt() }
        c.drawCircle(50 * s, 64 * s, 5.5f * s, key); c.drawRect(47.5f * s, 66 * s, 52.5f * s, 76 * s, key)
        return bmp
    }
}
