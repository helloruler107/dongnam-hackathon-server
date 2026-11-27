package com.eudero.gano.ui

import android.content.Context
import android.graphics.*
import com.eudero.gano.R

/** 내 프로필: 얼굴 없는 기본 실루엣 위에 "나" 글자. (res/drawable-nodpi/profile_1.png 를 바꾸면 배경 그림이 바뀐다) */
object Avatar {
    fun bitmap(c: Context): Bitmap {
        val base = BitmapFactory.decodeResource(c.resources, R.drawable.profile_1).copy(Bitmap.Config.ARGB_8888, true)
        val cv = Canvas(base); val s = base.width.toFloat()
        val dim = Paint().apply { color = 0x55FFFFFF }; cv.drawCircle(s / 2, s / 2, s * 0.30f, dim)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF14171C.toInt(); typeface = Fonts.bold; textSize = s * 0.42f; textAlign = Paint.Align.CENTER }
        cv.drawText("나", s / 2, s / 2 + s * 0.15f, p)
        return base
    }
}
