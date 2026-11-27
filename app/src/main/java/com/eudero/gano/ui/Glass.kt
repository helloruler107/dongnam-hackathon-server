package com.eudero.gano.ui

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.view.View
import android.view.WindowManager

/** 앱 전체 글래스(유리) 스타일: 반투명 + 위쪽 밝은 빛 + 얇은 밝은 테두리. 팝업은 지원 기기에서 뒤 화면 블러. */
object Glass {
    /** 반투명 유리 배경. radiusDp: 모서리, topOnly: 아래 모서리를 직각으로(하단 시트용) */
    fun bg(d: Float, radiusDp: Float = 20f, alpha: Int = 0xCC, topOnly: Boolean = false): GradientDrawable {
        val r = radiusDp * d
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(
            Color.argb(alpha, 0x2A, 0x30, 0x3A), Color.argb(alpha, 0x12, 0x15, 0x1A))).apply {
            if (topOnly) cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) else cornerRadius = r
            setStroke((1.2f * d).toInt().coerceAtLeast(1), 0x44FFFFFF)
        }
    }

    fun apply(v: View, radiusDp: Float = 20f, alpha: Int = 0xCC, topOnly: Boolean = false) { v.background = bg(v.resources.displayMetrics.density, radiusDp, alpha, topOnly) }

    /** 팝업(AlertDialog 등)에 유리 배경 + (Android 12+) 뒤 화면 블러 */
    fun dialog(dlg: Dialog) {
        val w = dlg.window ?: return; val d = dlg.context.resources.displayMetrics.density
        w.setBackgroundDrawable(LayerDrawable(arrayOf(bg(d, 22f, 0xE6))).also { })
        if (Build.VERSION.SDK_INT >= 31) {
            w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            w.attributes = w.attributes.apply { blurBehindRadius = 28 }
            w.setBackgroundBlurRadius(40)
        }
        w.setDimAmount(0.35f)
    }
}
