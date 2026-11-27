package com.eudero.gano.ui

import android.graphics.Color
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
import com.eudero.gano.data.Dir
import com.eudero.gano.data.Plan

/** 지도 탭: 지도 + 위쪽 공개 범위 선택(전체/친구) + 길 안내창(아래). */
class MapHostFragment : Fragment() {
    private lateinit var native: NativeMapFragment
    private lateinit var root: FrameLayout
    private var guide: GuidePanel? = null
    private lateinit var tabs: List<TextView>

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext(); val d = resources.displayMetrics.density
        val holder = FrameLayout(ctx).apply { id = R.id.map_container }
        native = (childFragmentManager.findFragmentByTag("native") as? NativeMapFragment) ?: NativeMapFragment()
        if (s == null) childFragmentManager.beginTransaction().add(R.id.map_container, native, "native").commit()

        fun chip(t: String) = TextView(ctx).apply { text = t; textSize = 13f; typeface = Fonts.bold; gravity = Gravity.CENTER; setPadding((18 * d).toInt(), (8 * d).toInt(), (18 * d).toInt(), (8 * d).toInt()) }
        tabs = listOf(chip("전체 공개"), chip("친구 공개"))
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; elevation = 8 * d; Glass.apply(this, 24f, 0xCC)
            setPadding((4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt()); tabs.forEach { addView(it) }
        }
        fun select(i: Int) {
            native.setFriendsOnly(i == 1)
            tabs.forEachIndexed { k, t ->
                t.setTextColor(if (k == i) 0xFF0D0F13.toInt() else Color.WHITE)
                t.background = if (k == i) android.graphics.drawable.GradientDrawable().apply { cornerRadius = 20 * d; setColor(0xFFB6FF1A.toInt()) } else null
            }
        }
        tabs.forEachIndexed { k, t -> t.setOnClickListener { select(k) } }
        root = FrameLayout(ctx)
        root.addView(holder, FrameLayout.LayoutParams(-1, -1))
        root.addView(bar, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).also { it.topMargin = (10 * d).toInt() })
        root.post { select(0) }
        return root
    }

    /** 길 안내 시작: 아래 창만 보이고 위는 지도. 기존 창(코스 카드)은 가려진다. */
    fun showGuide(plan: Plan, onClose: () -> Unit, onDir: (Dir) -> Unit, onRun: () -> Unit) {
        hideGuide(false)
        val h = (resources.displayMetrics.heightPixels * 0.58f).toInt()
        guide = GuidePanel(requireContext(), plan, { hideGuide(true); onClose() }, onDir, onRun).also {
            root.addView(it, FrameLayout.LayoutParams(-1, h, Gravity.BOTTOM))
            it.translationY = h.toFloat(); it.animate().translationY(0f).setDuration(320).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
    }
    fun hideGuide(animate: Boolean) {
        guide?.let { g -> if (animate) g.animate().translationY(g.height.toFloat()).alpha(0f).setDuration(220).withEndAction { root.removeView(g) }.start() else root.removeView(g) }
        guide = null
    }
}
