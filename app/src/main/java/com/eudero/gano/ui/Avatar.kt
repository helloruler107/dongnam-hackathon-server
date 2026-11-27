package com.eudero.gano.ui

import android.content.Context
import android.graphics.*

/** 내 프로필: 받은 프로필 사진 중 하나(samples/person_1.png). 지도 핀에는 "me" 표시를 얹는다. */
object Avatar {
    fun photo(c: Context): Bitmap =
        runCatching { c.assets.open("samples/person_1.png").use { BitmapFactory.decodeStream(it) } }.getOrNull()
            ?: Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(0xFF9AA0A9.toInt()) }

    fun bitmap(c: Context): Bitmap {
        val base = photo(c).copy(Bitmap.Config.ARGB_8888, true); val cv = Canvas(base); val s = base.width.toFloat()
        val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF2FFFFFF.toInt() }
        cv.drawRoundRect(RectF(s * 0.14f, s * 0.64f, s * 0.86f, s * 0.94f), s * 0.15f, s * 0.15f, pill)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF14171C.toInt(); typeface = Fonts.bold; textSize = s * 0.22f; textAlign = Paint.Align.CENTER }
        cv.drawText("me", s / 2, s * 0.86f, p)
        return base
    }
}
