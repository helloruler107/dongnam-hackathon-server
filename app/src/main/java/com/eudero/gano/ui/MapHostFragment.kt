package com.eudero.gano.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.eudero.gano.R

/** 지도 탭: 팀 지도(웹)와 러닝 지도(앱) 전환. 기본은 팀 지도. */
class MapHostFragment : Fragment() {
    private lateinit var web: Fragment
    private lateinit var native: Fragment
    private lateinit var tabs: List<TextView>

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext(); val d = resources.displayMetrics.density
        val holder = FrameLayout(ctx).apply { id = R.id.map_container }
        web = childFragmentManager.findFragmentByTag("web") ?: WebMapFragment()
        native = childFragmentManager.findFragmentByTag("native") ?: NativeMapFragment()
        if (s == null) childFragmentManager.beginTransaction().add(R.id.map_container, web, "web").add(R.id.map_container, native, "native").hide(native).commit()

        fun chip(t: String) = TextView(ctx).apply { text = t; textSize = 13f; typeface = android.graphics.Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setPadding((18 * d).toInt(), (8 * d).toInt(), (18 * d).toInt(), (8 * d).toInt()) }
        tabs = listOf(chip("팀 지도"), chip("러닝 지도"))
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; elevation = 8 * d
            background = GradientDrawable().apply { cornerRadius = 24 * d; setColor(0xE614171C.toInt()) }
            setPadding((4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())
            tabs.forEach { addView(it) }
        }
        fun select(i: Int) {
            childFragmentManager.beginTransaction().apply { if (i == 0) { show(web); hide(native) } else { show(native); hide(web) } }.commit()
            tabs.forEachIndexed { k, t ->
                t.setTextColor(if (k == i) 0xFF0D0F13.toInt() else Color.WHITE)
                t.background = if (k == i) GradientDrawable().apply { cornerRadius = 20 * d; setColor(0xFFB6FF1A.toInt()) } else null
            }
        }
        tabs.forEachIndexed { k, t -> t.setOnClickListener { select(k) } }
        select(0)
        val root = FrameLayout(ctx)
        root.addView(holder, FrameLayout.LayoutParams(-1, -1))
        root.addView(bar, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).also { it.topMargin = (10 * d).toInt() })
        return root
    }
}
