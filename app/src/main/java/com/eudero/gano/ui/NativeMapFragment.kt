package com.eudero.gano.ui

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import com.eudero.gano.R
import com.eudero.gano.data.*
import com.eudero.gano.run.GuideNotifier
import com.eudero.gano.run.RunService
import com.eudero.gano.run.RunState
import com.eudero.maplib.Course
import com.eudero.maplib.EudMapView
import com.eudero.maplib.Pin
import org.osmdroid.util.GeoPoint
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

/** 지도: 부울경 모든 달리기 길을 한꺼번에. 길을 누르면 카드, "이 길로 가기"(해운대만)로 길 안내. */
class NativeMapFragment : Fragment() {
    private var map: EudMapView? = null
    private lateinit var weather: TextView
    private lateinit var loading: FrameLayout
    private lateinit var loadingText: TextView
    private lateinit var card: LinearLayout
    private var friendsOnly = false
    private var plan: Plan? = null
    private val d get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private val avatarCache = HashMap<String, Bitmap?>()
    private val locPerm = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext()
        val m = EudMapView(ctx); map = m
        m.map.controller.setCenter(GeoPoint(Areas.current.lat, Areas.current.lon)); m.map.controller.setZoom(14.0)
        m.setMeMarker(Avatar.bitmap(ctx)); m.bottomInsetDp = 24f
        m.roadOverlay.tapEnabled = false
        m.onMenuAction = { act, p ->
            val mode = if (act == EudMapView.MenuAction.WARN) "warn" else "person"
            startActivity(Intent(ctx, PostActivity::class.java).putExtra("lat", p.latitude).putExtra("lon", p.longitude)
                .putExtra("mode", mode).putExtra("autoPhoto", act == EudMapView.MenuAction.PHOTO))
        }
        m.courseOverlay.onCourseTap = { showCourse(it) }
        m.pinOverlay.onPinTap = { pin -> (pin.payload as? Post)?.let { showPost(it) } }

        weather = TextView(ctx).apply {
            textSize = 12f; setTextColor(Color.WHITE); setPadding(dp(12), dp(6), dp(12), dp(6)); visibility = View.GONE; Glass.apply(this, 18f, 0xCC)
        }
        val refresh = ImageButton(ctx).apply {
            setImageResource(R.drawable.ic_refresh); setColorFilter(0xFF0D0F13.toInt()); scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(dp(11), dp(11), dp(11), dp(11)); background = GradientDrawable().apply { cornerRadius = 14 * d; setColor(EudMapView.LIME) }
            setOnClickListener { load(true) }
        }
        card = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(16)); visibility = View.GONE; elevation = 12 * d; Glass.apply(this, 22f, 0xD0) }
        // 처음 로딩: 형광 연두 + 가운데 아이콘 + 정보를 불러오는 중 (n/4)
        loadingText = TextView(ctx).apply { textSize = 15f; setTextColor(0xFF0D0F13.toInt()); gravity = Gravity.CENTER; typeface = Fonts.bold }
        loading = FrameLayout(ctx).apply {
            setBackgroundColor(0xFFB6FF1A.toInt()); isClickable = true
            addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_launcher_fg); scaleType = ImageView.ScaleType.FIT_CENTER }, FrameLayout.LayoutParams(dp(180), dp(180), Gravity.CENTER).also { it.bottomMargin = dp(40) })
            addView(loadingText, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).also { it.topMargin = dp(120) })
        }
        val root = FrameLayout(ctx)
        root.addView(m, FrameLayout.LayoutParams(-1, -1))
        root.addView(weather, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).also { it.setMargins(dp(12), dp(64), 0, 0) })
        root.addView(refresh, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.TOP or Gravity.END).also { it.setMargins(0, dp(58), dp(12), 0) })
        root.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).also { it.setMargins(dp(12), 0, dp(12), dp(16)) })
        root.addView(loading, FrameLayout.LayoutParams(-1, -1))
        load(false)
        return root
    }

    fun setFriendsOnly(v: Boolean) { friendsOnly = v; apply() }

    private fun load(force: Boolean) {
        val ctx = context ?: return
        loading.alpha = 1f; loading.visibility = View.VISIBLE; loadingText.text = "정보를 불러오는 중 (0/4)"
        thread {
            val ok = CourseRepo.loadAll(ctx, force, 4) { n -> activity?.runOnUiThread { loadingText.text = "정보를 불러오는 중 ($n/4)" } }
            activity?.runOnUiThread {
                apply()
                if (!ok) { loadingText.text = "정보를 불러오지 못했어요\n화면을 눌러 다시 시도해줘"; loading.setOnClickListener { load(true) } }
                else { loading.animate().alpha(0f).setDuration(380).withEndAction { loading.visibility = View.GONE }.start(); if (force) Toast.makeText(ctx, "새 소식을 불러왔어요", Toast.LENGTH_SHORT).show() }
            }
        }
    }

    private fun avatarOf(ctx: android.content.Context, id: String): Bitmap? = avatarCache.getOrPut(id) {
        SampleData.avatar(ctx, SampleData.person(ctx, id))?.let { Bitmap.createScaledBitmap(it, 96, 96, true) }
    }

    private fun apply() {
        val m = map ?: return; val ctx = context ?: return
        m.courseOverlay.courses = CourseRepo.all
        m.roadOverlay.roads = Repo.roads
        val posts = Repo.allPosts(ctx).filter { visible(ctx, it) }
        m.pinOverlay.pins = posts.map { p ->
            val rel = SampleData.person(ctx, p.authorId)?.relation ?: if (p.local) "me" else "other"
            val kind = if (p.warn) 3 else when (rel) { "me" -> 2; "friend" -> 1; else -> 0 }
            Pin(p.id, p.lat, p.lon, p.warn, p, kind, if (p.warn) null else avatarOf(ctx, p.authorId.ifEmpty { "p1" }))
        }
        if (CourseRepo.weatherScore >= 0) { weather.visibility = View.VISIBLE; weather.text = "오늘 해운대 러닝 ${CourseRepo.weatherScore}점 · ${CourseRepo.weatherLabel}" }
        m.map.invalidate()
    }

    /** 전체 공개: 공개 글 + 내 글. 친구 공개: 친구와 내 글(공개 범위 상관없이). */
    private fun visible(ctx: android.content.Context, p: Post): Boolean {
        val rel = SampleData.person(ctx, p.authorId)?.relation ?: if (p.local) "me" else "other"
        return if (friendsOnly) rel == "friend" || rel == "me" else p.visibility == "public" || rel == "me"
    }

    private fun closeCourse() {
        plan = null
        GuideNotifier.hide(requireContext()); RunState.simPath = null
        map?.let { it.courseOverlay.selected = null; it.layerOverlay.showSlope = false; it.layerOverlay.showCross = false; it.clearGuide(); it.bottomInsetDp = 24f; it.map.invalidate() }
        card.animate().alpha(0f).translationY(dp(30).toFloat()).setDuration(180).withEndAction { card.visibility = View.GONE }.start()
    }

    /** 길을 누르면: 이름·소개·거리만. 오르막·신호등·횡단보도는 "이 길로 가기" 때 계산. */
    private fun showCourse(c: Course) {
        val m = map ?: return; val ctx = requireContext()
        m.fit(c.minLat, c.maxLat, c.minLon, c.maxLon, extraSouth = 0.8); m.bottomInsetDp = 280f
        card.removeAllViews()
        // 코스 사진 (assets/courses/<코드>.jpg 가 있으면 카드에 보여줌)
        val photo = runCatching { ctx.assets.open("courses/${c.code}.jpg").use { android.graphics.BitmapFactory.decodeStream(it) } }.getOrNull()
        if (photo != null) card.addView(ImageView(ctx).apply { setImageBitmap(photo); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
            background = GradientDrawable().apply { cornerRadius = 14 * d; setColor(0xFF1B1F26.toInt()) } }, LinearLayout.LayoutParams(-1, dp(120)).also { it.bottomMargin = dp(10) })
        card.addView(TextView(ctx).apply { text = "${c.badge}  ${c.name}"; textSize = 19f; setTextColor(Color.WHITE); typeface = Fonts.bold })
        card.addView(TextView(ctx).apply { text = "${c.region} · %.1f km".format(c.lengthM / 1000.0); textSize = 13f; setTextColor(EudMapView.LIME); setPadding(0, dp(2), 0, dp(4)) })
        card.addView(TextView(ctx).apply { text = c.tagline; textSize = if (c.detail) 14f else 15f; setTextColor(0xFFD5D9E0.toInt()); setPadding(0, 0, 0, dp(12)) })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(ctx).apply {
            text = if (c.detail) "이 길로 가기" else "이 길로 가기 (준비 중)"; textSize = 15f
            setTextColor(if (c.detail) 0xFF0D0F13.toInt() else 0xFFB8BEC8.toInt())
            background = GradientDrawable().apply { cornerRadius = 14 * d; setColor(if (c.detail) EudMapView.LIME else 0x33FFFFFF) }
            setOnClickListener { if (c.detail) goTo(c) else notReady(c) }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).also { it.rightMargin = dp(8) })
        row.addView(Button(ctx).apply { text = "닫기"; setTextColor(Color.WHITE); background = GradientDrawable().apply { cornerRadius = 14 * d; setColor(0x33FFFFFF) }; setOnClickListener { closeCourse() } }, LinearLayout.LayoutParams(dp(86), dp(48)))
        card.addView(row)
        card.visibility = View.VISIBLE; card.alpha = 0f; card.translationY = dp(40).toFloat()
        card.animate().alpha(1f).translationY(0f).setDuration(260).start()
    }

    /** 해운대 밖 지역: 길 안내·달리기는 막고, 쉬운 말로 안내 */
    private fun notReady(c: Course) {
        val ctx = requireContext()
        val dlg = AlertDialog.Builder(ctx).setTitle("아직 준비 중인 지역이에요")
            .setMessage("${c.region}의 '${c.name}'은 설명만 볼 수 있어요.\n길 안내와 달리기는 해운대 길부터 열어뒀어요. 곧 다른 지역도 열릴 거예요!")
            .setPositiveButton("확인", null).create()
        dlg.show(); Glass.dialog(dlg)
    }

    /** 이 길로 가기: 레이어 켜기 + 합류길 진입 + 방향 A/B + 정보 계산 (해운대만) */
    private fun goTo(c: Course) {
        val m = map ?: return; val ctx = requireContext()
        val me = m.myLocation ?: GeoPoint(Areas.current.lat, Areas.current.lon).also {
            Toast.makeText(ctx, "내 위치를 찾는 중이라 해운대 해수욕장을 기준으로 안내할게", Toast.LENGTH_SHORT).show(); m.enableMyLocation() }
        thread {
            val pl = GuidePlanner.plan(ctx, c, me)
            activity?.runOnUiThread {
                if (pl == null) { Toast.makeText(ctx, "이 길은 아직 안내할 수 없어요", Toast.LENGTH_SHORT).show(); return@runOnUiThread }
                plan = pl
                m.layerOverlay.segs = pl.layers.segs; m.layerOverlay.dots = pl.layers.dots; m.layerOverlay.showSlope = true; m.layerOverlay.showCross = true
                card.visibility = View.GONE; m.bottomInsetDp = 330f
                (parentFragment as? MapHostFragment)?.showGuide(pl, { closeCourse() }, { dir ->
                    m.setGuide(dir.path, extraSouth = 1.0)
                    RunState.simPath = dir.path; RunState.courseName = "${c.name} ${dir.label}"
                    GuideNotifier.show(ctx, "${c.name} · ${dir.label}")
                }, { toggleRun() })
            }
        }
    }

    private fun toggleRun() {
        val ctx = requireContext()
        if (RunState.running) { RunService.stop(ctx); return }
        if (ctx.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            locPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS)); return
        }
        RunService.start(ctx)
    }

    private fun showPost(p: Post) {
        val ctx = requireContext()
        val who = SampleData.person(ctx, p.authorId)
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(8)) }
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val av = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2), if (p.warn) 0xFFFF4D4D.toInt() else if (who?.relation == "me" || p.local) Color.WHITE else EudMapView.LIME) } }
        (SampleData.avatar(ctx, who ?: SampleData.person(ctx, "p1")))?.let { av.setImageBitmap(it) }
        head.addView(av, LinearLayout.LayoutParams(dp(44), dp(44)))
        head.addView(TextView(ctx).apply {
            text = (who?.name ?: p.author) + (when (who?.relation) { "friend" -> "  · 친구"; "me" -> "  · 나"; else -> if (p.local) "  · 나" else "" })
            textSize = 15f; setTextColor(Color.WHITE); typeface = Fonts.bold; setPadding(dp(12), 0, 0, 0) })
        box.addView(head)
        if (p.img.isNotEmpty()) { val iv = ImageView(ctx).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }; box.addView(iv, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = dp(12) }); ImageLoader.load(ctx, p.img, iv) }
        box.addView(TextView(ctx).apply {
            textSize = 15f; setPadding(0, dp(12), 0, 0); setTextColor(0xFFE6E9EE.toInt())
            text = p.text + "\n\n" + (if (p.road.isNotEmpty()) "${p.road} · " else "") + SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(Date(p.created)) + if (p.visibility == "friends") " · 친구 공개" else ""
        })
        val dlg = AlertDialog.Builder(ctx).setTitle(when (p.type) { "warn" -> "⚠ 경고"; "facility" -> "🛠 시설 신고"; "ask" -> "❓ 문의"; else -> "♥ 러너 이야기" }).setView(box).setPositiveButton("닫기", null).create()
        dlg.show(); Glass.dialog(dlg)
    }

    override fun onResume() { super.onResume(); map?.onResume(); map?.setMeMarker(Avatar.bitmap(requireContext())); map?.enableMyLocation(); apply() }
    override fun onPause() { map?.onPause(); super.onPause() }
    override fun onDestroyView() { map?.onDestroy(); map = null; super.onDestroyView() }
}
