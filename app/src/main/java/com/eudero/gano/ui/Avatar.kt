package com.eudero.gano.ui

import android.content.Context
import android.graphics.*

/** 내 프로필: 받은 프로필 사진 중 하나(samples/person_1.png)에 "me" 표시. */
object Avatar {
    fun bitmap(c: Context): Bitmap {
        val src = runCatching { c.assets.open("samples/person_1.png").use { BitmapFactory.decodeStream(it) } }.getOrNull()
            ?: Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(0xFF9AA0A9.toInt()) }
        val base = src.copy(Bitmap.Config.ARGB_8888, true); val cv = Canvas(base); val s = base.width.toFloat()
        val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6FFFFFF.toInt() }
        cv.drawRoundRect(RectF(s * 0.28f, s * 0.74f, s * 0.72f, s * 0.92f), s * 0.09f, s * 0.09f, pill)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF14171C.toInt(); typeface = Fonts.bold; textSize = s * 0.15f; textAlign = Paint.Align.CENTER }
        cv.drawText("me", s / 2, s * 0.875f, p)
        return base
    }
}
