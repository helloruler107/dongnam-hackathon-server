package com.eudero.gano.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.eudero.gano.R

object Avatar {
    val ids = intArrayOf(R.drawable.profile_1, R.drawable.profile_2, R.drawable.profile_3, R.drawable.profile_4)
    fun index(c: Context) = c.getSharedPreferences("app", Context.MODE_PRIVATE).getInt("avatar", 0).coerceIn(0, 3)
    fun set(c: Context, i: Int) = c.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putInt("avatar", i).apply()
    fun bitmap(c: Context, i: Int = index(c)): Bitmap = BitmapFactory.decodeResource(c.resources, ids[i])
}
