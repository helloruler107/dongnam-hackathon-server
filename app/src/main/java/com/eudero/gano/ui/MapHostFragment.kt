package com.eudero.gano.ui

import android.Manifest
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
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.eudero.gano.R

/** 지도 탭: 러닝 지도(기본)와 팀 지도 전환 + 아래 러닝 패널. */
class MapHostFragment : Fragment() {
    private lateinit var web: Fragment
    private lateinit var native: Fragment
    private lateinit var tabs: List<TextView>
    private lateinit var panel: RunPanel
    private lateinit var root: FrameLayout
    private var guide: GuidePanel? = null
    private val locPerm = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r[Manifest.permission.ACCESS_FINE_LOCATION] == true) Toast.makeText(requireContext(), "이제 러닝 시작을 눌러줘", Toast.LENGTH_SHORT).show()
    }

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext(); val d = resources.displayMetrics.density
        val holder = FrameLayout(ctx).apply { id = R.id.map_container }
        web = childFragmentManager.findFragmentByTag("web") ?: WebMapFragment()
        native = childFragmentManager.findFragmentByTag("native") ?: NativeMapFragment()
        if (s == null) childFragmentManager.beginTransaction().add(R.id.map_container, native, "native").add(R.id.map_container, web, "web").hide(web).commit()

        fun chip(t: String) = TextView(ctx).apply { text = t; textSize = 13f; typeface = com.eudero.gano.ui.Fonts.bold; gravity = Gravity.CENTER; setPadding((18 * d).toInt(), (8 * d).toInt(), (18 * d).toInt(), (8 * d).toInt()) }
        tabs = listOf(chip("러닝 지도"), chip("팀 지도"))
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; elevation = 8 * d
            background = GradientDrawable().apply { cornerRadius = 24 * d; setColor(0xE614171C.toInt()) }
            setPadding((4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt()); tabs.forEach { addView(it) }
        }
        panel = RunPanel(ctx) {
            val missing = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS).filter { ctx.checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
            if (missing.contains(Manifest.permission.ACCESS_FINE_LOCATION)) { locPerm.launch(missing.toTypedArray()); true } else false
        }
        fun select(i: Int) {
            childFragmentManager.beginTransaction().setCustomAnimations(R.anim.fade_in, R.anim.fade_out).apply { if (i == 0) { show(native); hide(web) } else { show(web); hide(native) } }.commit()
            panel.visibility = if (i == 0) View.VISIBLE else View.GONE
            tabs.forEachIndexed { k, t ->
                t.setTextColor(if (k == i) 0xFF0D0F13.toInt() else Color.WHITE)
                t.background = if (k == i) GradientDrawable().apply { cornerRadius = 20 * d; setColor(0xFFB6FF1A.toInt()) } else null
            }
        }
        tabs.forEachIndexed { k, t -> t.setOnClickListener { select(k) } }
        select(0)
        root = FrameLayout(ctx)
        root.addView(holder, FrameLayout.LayoutParams(-1, -1))
        root.addView(bar, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).also { it.topMargin = (10 * d).toInt() })
        root.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        return root
    }

    /** 길 안내 시작: 아래 창만 보이고 위는 지도. 기존 창(러닝 패널, 코스 카드)은 가려진다. */
    fun showGuide(course: com.eudero.maplib.Course, approachM: Int, onClose: () -> Unit) {
        hideGuide()
        val h = (resources.displayMetrics.heightPixels * 0.58f).toInt()
        guide = GuidePanel(requireContext(), course, approachM) { hideGuide(); onClose() }.also {
            root.addView(it, FrameLayout.LayoutParams(-1, h, Gravity.BOTTOM))
            it.translationY = h.toFloat(); it.animate().translationY(0f).setDuration(320).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
        panel.visibility = View.GONE
    }
    fun hideGuide() { guide?.let { g -> g.animate().translationY(g.height.toFloat()).alpha(0f).setDuration(220).withEndAction { root.removeView(g) }.start() }; guide = null; if (tabs[0].currentTextColor == 0xFF0D0F13.toInt()) panel.visibility = View.VISIBLE }
}
