package com.eudero.gano.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.eudero.gano.R

/** 기본 프로필(얼굴 없는 실루엣). res/drawable-nodpi/profile_1.png 를 같은 이름으로 바꾸면 반영. */
object Avatar {
    fun bitmap(c: Context): Bitmap = BitmapFactory.decodeResource(c.resources, R.drawable.profile_1)
}
