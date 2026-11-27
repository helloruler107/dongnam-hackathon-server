package com.eudero.gano.ui

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.fragment.app.Fragment
import com.eudero.gano.R
import com.eudero.gano.data.*
import com.eudero.maplib.Course
import com.eudero.maplib.EudMapView
import com.eudero.maplib.Pin
import org.osmdroid.util.GeoPoint
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

/** 러닝 지도: 모든 추천 산책길을 한꺼번에 그리고, 길을 누르면 확대 + 경사/신호·횡단보도 2개 레이어. */
class NativeMapFragment : Fragment() {
    private var map: EudMapView? = null
    private lateinit var weather: TextView
    private lateinit var loading: LinearLayout
    private lateinit var loadingText: TextView
    private lateinit var card: LinearLayout
    private val d get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext()
        val m = EudMapView(ctx); map = m
        m.map.controller.setCenter(GeoPoint(Areas.current.lat, Areas.current.lon)); m.map.controller.setZoom(14.0)
        m.setMeMarker(Avatar.bitmap(ctx)); m.bottomInsetDp = 190f
        m.roadOverlay.tapEnabled = false
        m.onMenuAction = { act, p ->
            val mode = if (act == EudMapView.MenuAction.WARN) "warn" else "person"
            startActivity(Intent(ctx, PostActivity::class.java).putExtra("lat", p.latitude).putExtra("lon", p.longitude)
                .putExtra("mode", mode).putExtra("autoPhoto", act == EudMapView.MenuAction.PHOTO))
        }
        m.courseOverlay.onCourseTap = { showCourse(it) }
        m.pinOverlay.onPinTap = { pin -> (pin.payload as? Post)?.let { showPost(it) } }
        m.map.addMapListener(object : org.osmdroid.events.MapListener {
            override fun onScroll(e: org.osmdroid.events.ScrollEvent?) = false
            override fun onZoom(e: org.osmdroid.events.ZoomEvent?) = false
        })

        weather = TextView(ctx).apply {
            textSize = 12f; setTextColor(Color.WHITE); setPadding(dp(12), dp(6), dp(12), dp(6)); visibility = View.GONE
            background = GradientDrawable().apply { cornerRadius = 20 * d; setColor(0xCC14171C.toInt()) }
        }
        val refresh = ImageButton(ctx).apply {
            setImageResource(R.drawable.ic_refresh); setColorFilter(0xFF0D0F13.toInt()); scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(11), dp(11), dp(11), dp(11)); background = GradientDrawable().apply { cornerRadius = 14 * d; setColor(EudMapView.LIME) }
            setOnClickListener { load(true) }
        }
        card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(14)); visibility = View.GONE; elevation = 10 * d
            background = GradientDrawable().apply { cornerRadius = 20 * d; setColor(0xF014171C.toInt()); setStroke(dp(1), 0x55B6FF1A) }
        }
        loadingText = TextView(ctx).apply { textSize = 15f; setTextColor(Color.WHITE); gravity = Gravity.CENTER }
        loading = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(0xFF0D0F13.toInt()); isClickable = true
            addView(TextView(ctx).apply { text = "뛰고보자"; textSize = 28f; setTextColor(EudMapView.LIME); typeface = com.eudero.gano.ui.Fonts.bold; gravity = Gravity.CENTER })
            addView(loadingText, LinearLayout.LayoutParams(-2, -2).also { it.topMargin = dp(14) })
            addView(ProgressBar(ctx).apply { isIndeterminate = true }, LinearLayout.LayoutParams(dp(36), dp(36)).also { it.topMargin = dp(16) })
        }
        val root = FrameLayout(ctx)
        root.addView(m, FrameLayout.LayoutParams(-1, -1))
        root.addView(weather, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).also { it.setMargins(dp(12), dp(64), 0, 0) })
        root.addView(refresh, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.END).also { it.setMargins(0, dp(58), dp(12), 0) })
        root.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).also { it.setMargins(dp(12), 0, dp(12), dp(188)) })
        root.addView(loading, FrameLayout.LayoutParams(-1, -1))
        load(false)
        return root
    }

    /** 코스·경사·신호·횡단보도·오늘 점수·이야기를 전부 불러온 뒤 한꺼번에 보여준다. */
    private fun load(force: Boolean) {
        val ctx = context ?: return
        loading.visibility = View.VISIBLE; loadingText.text = "해운대 길을 준비하고 있어요 (0/4)"
        thread {
            val ok = CourseRepo.loadAll(ctx, force, 4) { n -> activity?.runOnUiThread { loadingText.text = "해운대 길을 준비하고 있어요 ($n/4)" } }
            activity?.runOnUiThread {
                apply()
                if (!ok) {
                    loadingText.text = "길 정보를 불러오지 못했어요\n인터넷을 확인하고 다시 눌러줘"
                    loading.setOnClickListener { load(true) }
                } else { loading.animate().alpha(0f).setDuration(350).withEndAction { loading.visibility = View.GONE; loading.alpha = 1f }.start(); if (force) Toast.makeText(ctx, "새 소식을 불러왔어요", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun apply() {
        val m = map ?: return; val ctx = context ?: return
        m.courseOverlay.courses = CourseRepo.courses
        m.roadOverlay.roads = Repo.roads
        m.pinOverlay.pins = Repo.allPosts(ctx).map { Pin(it.id, it.lat, it.lon, it.warn, it) }
        if (CourseRepo.weatherScore >= 0) { weather.visibility = View.VISIBLE; weather.text = "오늘 해운대 러닝 ${CourseRepo.weatherScore}점 · ${CourseRepo.weatherLabel}" }
        m.map.invalidate()
    }

    private fun closeCourse() {
        map?.bottomInsetDp = 190f
        map?.let { it.courseOverlay.selected = null; it.layerOverlay.showSlope = false; it.layerOverlay.showCross = false; it.clearGuide(); it.map.invalidate() }
        card.animate().alpha(0f).translationY(dp(30).toFloat()).setDuration(180).withEndAction { card.visibility = View.GONE }.start()
    }

    private fun showCourse(c: Course) {
        val m = map ?: return; val ctx = requireContext()
        // 확대 + 레이어 2개(경사, 신호등·횡단보도) 켜기
        m.fit(c.minLat, c.maxLat, c.minLon, c.maxLon, extraSouth = 0.85); m.bottomInsetDp = 360f
        val ly = CourseRepo.layersFor(c)
        m.layerOverlay.segs = ly.segs; m.layerOverlay.dots = ly.dots; m.layerOverlay.showSlope = true; m.layerOverlay.showCross = true
        m.map.invalidate()
        val steep = ly.segs.count { it.grade >= 10 }
        val signals = ly.dots.count { it.signal }; val cross = ly.dots.count { !it.signal }
        card.removeAllViews()
        card.addView(TextView(ctx).apply { text = "${c.badge}  ${c.name}"; textSize = 19f; setTextColor(Color.WHITE); typeface = com.eudero.gano.ui.Fonts.bold })
        card.addView(TextView(ctx).apply { text = c.tagline; textSize = 13f; setTextColor(0xFFB8BEC8.toInt()); setPadding(0, dp(2), 0, dp(8)) })
        card.addView(TextView(ctx).apply {
            textSize = 14f; setTextColor(EudMapView.LIME)
            text = "%.1f km  ·  오르막 %s  ·  신호등 %s  ·  횡단보도 %s".format(c.lengthM / 1000.0,
                if (steep > 0) "${steep}곳" else "없음", if (signals > 0) "${signals}곳" else "없음", if (cross > 0) "${cross}곳" else "없음")
        })
        card.addView(TextView(ctx).apply { text = "● 주황·빨강: 가파른 구간   ● 노랑: 신호등   ● 흰색: 횡단보도"; textSize = 11f; setTextColor(0xFF8A8F98.toInt()); setPadding(0, dp(6), 0, dp(10)) })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(ctx).apply { text = "이 길로 가기"; setTextColor(0xFF0D0F13.toInt()); background = GradientDrawable().apply { cornerRadius = 12 * d; setColor(EudMapView.LIME) }; setOnClickListener { goTo(c) } }, LinearLayout.LayoutParams(0, dp(46), 1f).also { it.rightMargin = dp(8) })
        row.addView(Button(ctx).apply { text = "닫기"; setTextColor(Color.WHITE); background = GradientDrawable().apply { cornerRadius = 12 * d; setColor(0x33FFFFFF) }; setOnClickListener { closeCourse() } }, LinearLayout.LayoutParams(dp(90), dp(46)))
        card.addView(row)
        card.visibility = View.VISIBLE; card.alpha = 0f; card.translationY = dp(40).toFloat()
        card.animate().alpha(1f).translationY(0f).setDuration(260).start()
    }

    private fun goTo(c: Course) {
        val m = map ?: return
        val me = m.myLocation
        if (me == null) { Toast.makeText(requireContext(), "내 위치를 찾는 중이에요. 잠시 뒤 다시 눌러줘", Toast.LENGTH_SHORT).show(); m.enableMyLocation(); return }
        thread {
            // 코스에서 내 위치와 가장 가까운 점까지 길 따라 안내
            var best: GeoPoint? = null; var bd = Double.MAX_VALUE
            for (l in c.lines) for (i in l.lat.indices) { val dy = l.lat[i] - me.latitude; val dx = (l.lon[i] - me.longitude) * 0.82; val dd = dy * dy + dx * dx; if (dd < bd) { bd = dd; best = GeoPoint(l.lat[i], l.lon[i]) } }
            val path = Router.route(Repo.roads, me, best!!)
            var meters = 0.0; for (i in 1 until path.size) meters += path[i - 1].distanceToAsDouble(path[i])
            activity?.runOnUiThread {
                val mm = map ?: return@runOnUiThread
                mm.setGuide(path, extraSouth = 1.0)
                card.visibility = View.GONE
                mm.bottomInsetDp = 330f
                (parentFragment as? MapHostFragment)?.showGuide(c, meters.toInt()) { mm.bottomInsetDp = 190f; closeCourse() }
            }
        }
    }

    private fun showPost(p: Post) {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 8) }
        val iv = ImageView(ctx).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }
        box.addView(iv, LinearLayout.LayoutParams(-1, -2))
        box.addView(TextView(ctx).apply {
            textSize = 15f; setPadding(0, 16, 0, 0)
            text = p.text + "\n\n" + p.author + (if (p.road.isNotEmpty()) " · ${p.road}" else "") + "\n" + SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(Date(p.created))
        })
        ImageLoader.load(ctx, p.img, iv)
        AlertDialog.Builder(ctx).setTitle(when (p.type) { "warn" -> "⚠ 경고"; "facility" -> "🛠 시설 신고"; "ask" -> "❓ 문의"; else -> "♥ 러너 이야기" }).setView(box).setPositiveButton("닫기", null).show()
    }

    override fun onResume() { super.onResume(); map?.onResume(); map?.setMeMarker(Avatar.bitmap(requireContext())); map?.enableMyLocation(); apply() }
    override fun onPause() { map?.onPause(); super.onPause() }
    override fun onDestroyView() { map?.onDestroy(); map = null; super.onDestroyView() }
}
