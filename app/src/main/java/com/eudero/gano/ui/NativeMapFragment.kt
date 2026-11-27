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
import com.eudero.maplib.GeoPoint
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

/** 지도: 부울경 모든 달리기 길을 한꺼번에. 길을 누르면 카드, "이 길로 가기"(해운대만)로 길 안내. */
class NativeMapFragment : Fragment() {
    private var map: EudMapView? = null
    private lateinit var loading: FrameLayout
    private lateinit var loadingText: TextView
    private lateinit var card: LinearLayout
    private var plan: Plan? = null
    private var curDir: Dir? = null
    private var nav: NavHelper? = null
    private var navOn = false
    private var guideCover = 0
    private lateinit var banner: TextView
    private lateinit var hint: TextView
    private var summaryDlg: AlertDialog? = null
    private var postDlg: AlertDialog? = null
    private val runListener: () -> Unit = { onRunChanged() }
    private val d get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private val avatarCache = HashMap<String, Bitmap?>()
    private val locPerm = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext()
        val m = EudMapView(ctx); map = m
        m.setStart(Areas.current.lat, Areas.current.lon, 14.0)
        m.setMeMarker(Avatar.bitmap(ctx)); m.bottomInsetDp = 24f
        fun ico(id: Int) = android.graphics.BitmapFactory.decodeResource(resources, id)
        m.setRecenterIcon(ico(R.drawable.ic_g_locate)); m.setWheelIcons(ico(R.drawable.ic_g_write), ico(R.drawable.ic_g_photo), ico(R.drawable.ic_g_report))
        m.onMenuAction = { act, p ->
            val here = currentPos(m)
            if (here == null) Toast.makeText(ctx, "내 위치를 찾는 중이에요. 잠시 뒤 다시 눌러줘", Toast.LENGTH_SHORT).show()
            else if (here.distanceToAsDouble(p) > 30.0) {   // 글·사진·신고는 내 주변 30m 안에서만
                val dlg = AlertDialog.Builder(ctx).setTitle("조금 더 가까이 가야 해요").setMessage("내 주변 30m 안에서만 쓸 수 있어요.").setPositiveButton("확인", null).create()
                dlg.show(); Glass.dialog(dlg)
            } else {
            val mode = if (act == EudMapView.MenuAction.WARN) "warn" else "person"
            startActivity(Intent(ctx, PostActivity::class.java).putExtra("lat", p.latitude).putExtra("lon", p.longitude)
                .putExtra("mode", mode))
            }
        }
        m.onMeTap = { showMe() }
        m.courseOverlay.onCourseTap = { m.courseOverlay.onlySelected = true; showCourse(it) }
        m.pinOverlay.onPinTap = { pin -> (pin.payload as? Post)?.let { showPost(it) } }

        card = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(16), dp(18), dp(16)); visibility = View.GONE; elevation = 12 * d; Glass.apply(this, 22f, 0xD0) }
        // 처음 로딩: 형광 연두 + 가운데 아이콘 + 정보를 불러오는 중 (n/4)
        loadingText = TextView(ctx).apply { textSize = 15f; setTextColor(0xFF0D0F13.toInt()); gravity = Gravity.CENTER; typeface = Fonts.bold }
        loading = FrameLayout(ctx).apply {
            setBackgroundColor(ctx.getColor(R.color.logo_lime)); isClickable = true
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            col.addView(ImageView(ctx).apply { setImageResource(R.drawable.logo_cc); scaleType = ImageView.ScaleType.FIT_CENTER }, LinearLayout.LayoutParams(dp(200), dp(200)))
            col.addView(ImageView(ctx).apply { setImageResource(R.drawable.wordmark); scaleType = ImageView.ScaleType.FIT_CENTER }, LinearLayout.LayoutParams(dp(230), dp(82)).also { it.topMargin = dp(4) })
            col.addView(loadingText, LinearLayout.LayoutParams(-2, -2).also { it.topMargin = dp(18) })
            addView(col, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        val root = FrameLayout(ctx)
        root.addView(m, FrameLayout.LayoutParams(-1, -1))
        root.addView(card, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).also { it.setMargins(dp(12), 0, dp(12), dp(16)) })
        banner = TextView(ctx).apply {
            textSize = 17f; setTextColor(Color.WHITE); typeface = Fonts.bold; gravity = Gravity.CENTER; visibility = View.GONE
            setPadding(dp(18), dp(12), dp(18), dp(12)); Glass.apply(this, 18f, 0xE0)
        }
        root.addView(banner, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).also { it.setMargins(dp(14), dp(60), dp(14), 0) })
        hint = TextView(ctx).apply {
            text = "화면을 눌러 버블을 남겨보세요! (위치 정보는 부정확할 수 있어요.)"; textSize = 11f; setTextColor(0xFF7B818B.toInt()); gravity = Gravity.CENTER
            setShadowLayer(6f, 0f, 0f, 0xFFFFFFFF.toInt()); isClickable = false
        }
        root.addView(hint, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).also { it.bottomMargin = dp(8) })
        root.addView(loading, FrameLayout.LayoutParams(-1, -1))
        load(false)
        return root
    }

    private fun load(force: Boolean) {
        val ctx = context ?: return
        loading.alpha = 1f; loading.visibility = View.VISIBLE; loadingText.text = "정보를 불러오는 중 (0/4)"
        thread {
            val ok = CourseRepo.loadAll(ctx, force, 4) { n -> activity?.runOnUiThread { loadingText.text = "정보를 불러오는 중 ($n/4)" } }
            activity?.runOnUiThread {
                apply()
                if (!ok) { loadingText.text = "정보를 불러오지 못했어요\n화면을 눌러 다시 시도해줘"; loading.setOnClickListener { load(true) } }
                else waitLocation(force)
            }
        }
    }

    /** 내 위치를 잡아야 앱 화면을 보여준다. 오래 걸리면 쉬운 안내와 다시 시도. */
    private fun waitLocation(force: Boolean) {
        val ctx = context ?: return
        loading.alpha = 1f; loading.visibility = View.VISIBLE
        loadingText.text = "내 위치를 찾는 중이에요"; loading.setOnClickListener(null); loading.isClickable = true
        val m = map ?: run { loading.visibility = View.GONE; return }
        m.whenLocated(25000) { ok ->
            if (!isAdded) return@whenLocated
            if (ok) {
                loading.animate().alpha(0f).setDuration(380).withEndAction { loading.visibility = View.GONE }.start()
                if (force) Toast.makeText(ctx, "새 소식을 불러왔어요", Toast.LENGTH_SHORT).show()
            } else if (!m.hasLocationPermission()) {
                loadingText.text = "위치 권한이 필요해요\n허용한 뒤 화면을 눌러줘"
                loading.setOnClickListener { locPerm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)); waitLocation(force) }
            } else {
                loadingText.text = "내 위치를 찾지 못했어요\n위치(GPS)를 켜고 화면을 눌러 다시 시도해줘"
                loading.setOnClickListener { waitLocation(force) }
            }
        }
    }

    private fun avatarOf(ctx: android.content.Context, id: String): Bitmap? = avatarCache.getOrPut(id) {
        SampleData.avatar(ctx, SampleData.person(ctx, id))?.let { Bitmap.createScaledBitmap(it, 96, 96, true) }
    }

    private fun apply() {
        val m = map ?: return; val ctx = context ?: return
        m.courseOverlay.courses = CourseRepo.all
        val posts = Repo.allPosts(ctx)
        m.pinOverlay.pins = posts.map { p ->
            val mine = p.local || p.authorId == "p1"
            val kind = if (p.warn) 3 else if (mine) 2 else 0   // 나=흰색, 경고=빨강, 다른 사람=연두
            Pin(p.id, p.lat, p.lon, p.warn, p, kind, if (p.warn) null else avatarOf(ctx, p.authorId.ifEmpty { "p1" }))
        }
    }

    /** 내 현재 위치: 달리는 중이면(시험 달리기 포함) 최근 기록 위치, 아니면 지도의 내 위치 */
    private fun currentPos(m: EudMapView): GeoPoint? =
        (if (RunState.running) RunState.points.lastOrNull()?.let { GeoPoint(it.lat, it.lon) } else null) ?: m.myLocation

    private fun closeCourse() {
        plan = null; map?.setRecenterVisible(true); hint.visibility = View.VISIBLE
        GuideNotifier.hide(requireContext()); RunState.simPath = null
        map?.let { it.courseOverlay.onlySelected = false; it.courseOverlay.selected = null; it.setLayers(emptyList(), emptyList(), false); it.clearGuide(); it.bottomInsetDp = 24f }
        card.animate().alpha(0f).translationY(dp(30).toFloat()).setDuration(180).withEndAction { card.visibility = View.GONE }.start()
    }

    /** 길을 누르면: 이름·소개·거리만. 오르막·신호등·횡단보도는 "이 길로 가기" 때 계산. */
    private fun showCourse(c: Course) {
        val m = map ?: return; val ctx = requireContext()
        m.setRecenterVisible(false); m.clearBubble(); hint.visibility = View.GONE
        m.fit(c.minLat, c.maxLat, c.minLon, c.maxLon, extraSouth = 0.8); m.bottomInsetDp = 280f; curDir = null
        card.removeAllViews()
        // 코스 사진 (assets/courses/<코드>.jpg 가 있으면 카드에 보여줌)
        val photo = runCatching { ctx.assets.open("courses/${c.code}.jpg").use { android.graphics.BitmapFactory.decodeStream(it) } }.getOrNull()
        if (photo != null) card.addView(ImageView(ctx).apply { setImageBitmap(photo); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
            background = GradientDrawable().apply { cornerRadius = 14 * d; setColor(0xFF1B1F26.toInt()) } }, LinearLayout.LayoutParams(-1, dp(120)).also { it.bottomMargin = dp(10) })
        // 해운대 코스: 이 길에서 러너들이 남긴 사진 (최대 3장)
        if (c.detail && photo == null) {
            val shots = Repo.allPosts(ctx).filter { it.img.isNotEmpty() && !it.warn && it.road.isNotEmpty() && c.name.contains(it.road.take(2)) }.take(3)
            val pics = if (shots.isNotEmpty()) shots else Repo.allPosts(ctx).filter { it.img.isNotEmpty() && !it.warn }.take(3)
            val strip = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            pics.forEach { p -> strip.addView(ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
                background = GradientDrawable().apply { cornerRadius = 12 * d; setColor(0xFF1B1F26.toInt()) }; ImageLoader.load(ctx, p.img, this) }, LinearLayout.LayoutParams(0, dp(78), 1f).also { it.rightMargin = dp(6) }) }
            if (pics.isNotEmpty()) card.addView(strip, LinearLayout.LayoutParams(-1, -2).also { it.bottomMargin = dp(10) })
        }
        card.addView(TextView(ctx).apply { text = "${c.badge}  ${c.name}"; textSize = 19f; setTextColor(Color.WHITE); typeface = Fonts.bold })
        card.addView(TextView(ctx).apply { text = "${c.region} · %.1f km".format(c.lengthM / 1000.0); textSize = 13f; setTextColor(EudMapView.LIME); setPadding(0, dp(2), 0, dp(4)) })
        card.addView(TextView(ctx).apply { text = c.tagline; textSize = 14f; setLineSpacing(0f, 1.18f); setTextColor(0xFFD5D9E0.toInt()); setPadding(0, 0, 0, dp(12)) })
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
                previewLayers(pl.dirs[0])   // 미리보기에서만: 오르막은 주황, 주변 신호등
                card.visibility = View.GONE; m.bottomInsetDp = 330f
                guideCover = (resources.displayMetrics.heightPixels * 0.55f).toInt()
                (parentFragment as? MapHostFragment)?.showGuide(pl, { closeCourse() }, { dir ->
                    curDir = dir; nav = NavHelper(dir.path); RunState.ascentM = dir.ascentM; previewLayers(dir); fitGuide()
                    RunState.simPath = dir.path; RunState.courseName = "${c.name} ${dir.label}"
                    GuideNotifier.show(ctx, "${c.name} · ${dir.label}")
                }, { toggleRun() })
            }
        }
    }

    /** 미리보기 전용: 가는 길의 오르막 구간(주황)과 주변 신호등을 지도에 겹쳐 보여준다. 달리기가 시작되면 지운다. */
    private fun previewLayers(dir: Dir) {
        val m = map ?: return
        val route = dir.approach + dir.segment.map { GeoPoint(it.lat, it.lon) }
        m.setLayers(CourseRepo.uphillOn(route), CourseRepo.signalsNear(route), true)
    }

    /** 안내 창이 가리는 만큼 위쪽에 경로가 오도록 지도를 맞춘다 */
    fun updateGuideCover(px: Int) { guideCover = px; map?.bottomInsetDp = px / d + 8f; fitGuide() }
    private fun fitGuide() {
        val m = map ?: return; val dir = curDir ?: return
        if (!m.followLock && !navOn) return   // 열림 상태: 지도를 그대로 둔다
        val h = m.height.coerceAtLeast(1); val visible = (h - guideCover).coerceAtLeast(h / 4)
        m.setGuide(dir.approach, dir.segment.map { GeoPoint(it.lat, it.lon) }, extraSouth = h.toDouble() / visible - 1.0)
    }

    /** 러닝이 끝나면 거리·시간·페이스·오르막·날짜와 달린 길 그림을 팝업으로 보여준다 */
    private fun showSummaryIfPending() {
        val id = RunState.pendingSummaryId; if (id == 0L || !isAdded) return
        RunState.pendingSummaryId = 0L
        val ctx = requireContext(); val r = RunStore.get(ctx, id) ?: return
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(20), dp(16), dp(20), dp(8)) }
        box.addView(ImageView(ctx).apply { setImageBitmap(RouteIcon.render(r, 420)) }, LinearLayout.LayoutParams(dp(170), dp(170)))
        box.addView(TextView(ctx).apply { text = RunState.distStr(r.distanceM); textSize = 34f; setTextColor(EudMapView.LIME); typeface = Fonts.bold; setPadding(0, dp(8), 0, 0) })
        fun row(k: String, v: String) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(4))
            addView(TextView(ctx).apply { text = k; textSize = 14f; setTextColor(0xFF9AA0A9.toInt()) }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(ctx).apply { text = v; textSize = 15f; setTextColor(Color.WHITE); typeface = Fonts.bold }) }
        box.addView(row("시간", RunState.timeStr(r.durationSec)), LinearLayout.LayoutParams(-1, -2))
        box.addView(row("평균 페이스", RunState.paceStr(r.durationSec, r.distanceM) + "/km"), LinearLayout.LayoutParams(-1, -2))
        box.addView(row("오르막", if (r.ascentM > 0) "+${r.ascentM}m" else "-"), LinearLayout.LayoutParams(-1, -2))
        box.addView(row("날짜", SimpleDateFormat("M월 d일 (E) a h:mm", Locale.KOREA).format(Date(r.startMs))), LinearLayout.LayoutParams(-1, -2))
        val dlg = AlertDialog.Builder(ctx).setTitle(if (RunState.completed) "완주했어요! 🎉" else "달리기 끝!").setView(box).setPositiveButton("확인", null).create()
        summaryDlg = dlg; dlg.show(); Glass.dialog(dlg)
    }

    /** 달리기 시작/종료에 맞춰 내비게이션 모드 전환 */
    private fun onRunChanged() {
        val m = map ?: return
        if (RunState.running && plan != null && !navOn) {
            navOn = true; m.setNav(true); banner.visibility = View.VISIBLE; m.setLayers(emptyList(), emptyList(), false)
            (parentFragment as? MapHostFragment)?.enterNav()
        }
        if (navOn && RunState.running) {
            val pts = RunState.points
            val me = pts.lastOrNull()?.let { GeoPoint(it.lat, it.lon) } ?: m.myLocation ?: return
            val st = nav?.step(me)
            banner.text = (st?.text ?: "") + (RunState.remainStr().let { r -> if (r.isNotEmpty()) "\n$r" else "" })
            var bearing = st?.bearing ?: 0f
            if (pts.size >= 2) { val a = pts[pts.size - 2]; val b = pts.last(); val ga = GeoPoint(a.lat, a.lon); if (ga.distanceToAsDouble(me) >= 6.0) bearing = (nav?.bearing(ga, me) ?: bearing.toDouble()).toFloat() }
            m.navTo(me, bearing)
        }
        if (navOn && !RunState.running) {   // 종료: 원래 지도 모드로
            navOn = false; m.setNav(false); banner.visibility = View.GONE
            (parentFragment as? MapHostFragment)?.hideGuide(true); closeCourse()
            showSummaryIfPending()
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

    /** 내 핀을 누르면: 프로필 사진과 이름 "나" */
    private fun showMe() {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(24), dp(20), dp(24), dp(8)) }
        box.addView(ImageView(ctx).apply {
            setImageBitmap(Avatar.photo(ctx)); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(3), Color.WHITE) }
        }, LinearLayout.LayoutParams(dp(110), dp(110)))
        box.addView(TextView(ctx).apply { text = "나"; textSize = 22f; setTextColor(Color.WHITE); typeface = Fonts.bold; setPadding(0, dp(12), 0, dp(4)) })
        val dlg = AlertDialog.Builder(ctx).setView(box).setPositiveButton("닫기", null).create()
        dlg.show(); Glass.dialog(dlg)
    }

    // ---- 시연 모드가 부르는 동작들 (사람이 누르는 것과 같은 흐름을 그대로 탄다) ----
    private var demoCourse: Course? = null
    fun demoSelect() {
        val m = map ?: return
        val c = CourseRepo.all.firstOrNull { it.code == "HD-BEACHPROM" } ?: CourseRepo.all.firstOrNull { it.detail } ?: return
        demoCourse = c; m.courseOverlay.selected = c; m.courseOverlay.onlySelected = true; showCourse(c)
    }
    fun demoGo() { demoCourse?.let { goTo(it) } }
    fun demoPickDir(i: Int) { (parentFragment as? MapHostFragment)?.demoPickDir(i) }
    fun demoSnapSheet(state: Int) { (parentFragment as? MapHostFragment)?.demoSnapSheet(state) }
    fun demoStartRun(): Boolean {
        val ctx = context ?: return false
        if (RunState.simPath == null) return false
        RunState.goalType = 3; RunState.goalValue = 0.0; RunState.simSpeed = 45.0
        RunService.startSim(ctx); return true
    }
    fun demoDismissSummary() { runCatching { summaryDlg?.dismiss() }; summaryDlg = null }
    fun demoBubble(): Boolean {
        val m = map ?: return false; val ctx = context ?: return false
        val p = RunState.points.lastOrNull()?.let { GeoPoint(it.lat, it.lon) } ?: m.myLocation ?: GeoPoint(Areas.current.lat, Areas.current.lon)
        m.setBubblePreview(p.latitude, p.longitude)
        view?.postDelayed({
            val now = System.currentTimeMillis()
            Repo.addLocal(ctx, Post("L$now", p.latitude, p.longitude, "person", Repo.nearestRoad(p.latitude, p.longitude), "나", "시연 중에 남긴 버블이에요! 바다 바람이 좋아요 🌊", "", now, true, false, "p1", "public"))
            m.clearBubble(); apply()
        }, 2000)
        return true
    }
    fun demoFocusMe() { map?.centerOnMe() }
    /** 시연: 위험·경고(느낌표) 글이 있는 곳으로 가서 내용을 열어 본다. */
    fun demoShowWarn(): Boolean {
        val ctx = context ?: return false; val m = map ?: return false
        val p = Repo.allPosts(ctx).firstOrNull { it.warn } ?: return false
        m.moveToPoint(p.lat, p.lon, 16)
        view?.postDelayed({ showPost(p) }, 1500)
        return true
    }
    fun demoDismissPost() { runCatching { postDlg?.dismiss() }; postDlg = null }

    private fun showPost(p: Post) {
        val ctx = requireContext()
        val who = SampleData.person(ctx, p.authorId)
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), dp(8)) }
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val av = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2), if (p.warn) 0xFFFF4D4D.toInt() else if (p.local || p.authorId == "p1") Color.WHITE else EudMapView.LIME) } }
        (SampleData.avatar(ctx, who ?: SampleData.person(ctx, "p1")))?.let { av.setImageBitmap(it) }
        head.addView(av, LinearLayout.LayoutParams(dp(44), dp(44)))
        head.addView(TextView(ctx).apply {
            text = (who?.name ?: p.author) + (if (p.local || p.authorId == "p1") "  · 나" else "")
            textSize = 15f; setTextColor(Color.WHITE); typeface = Fonts.bold; setPadding(dp(12), 0, 0, 0) })
        box.addView(head)
        if (p.img.isNotEmpty()) { val iv = ImageView(ctx).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }; box.addView(iv, LinearLayout.LayoutParams(-1, -2).also { it.topMargin = dp(12) }); ImageLoader.load(ctx, p.img, iv) }
        box.addView(TextView(ctx).apply {
            textSize = 15f; setPadding(0, dp(12), 0, 0); setTextColor(0xFFE6E9EE.toInt())
            text = p.text + "\n\n" + (if (p.road.isNotEmpty()) "${p.road} · " else "") + SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(Date(p.created))
        })
        val dlg = AlertDialog.Builder(ctx).setTitle(when (p.type) { "warn" -> "⚠ 경고"; "facility" -> "🛠 시설 신고"; "ask" -> "❓ 문의"; else -> "♥ 러너 이야기" }).setView(box).setPositiveButton("닫기", null).create()
        postDlg = dlg; dlg.show(); Glass.dialog(dlg)
    }

    override fun onResume() { RunState.listen(runListener); super.onResume(); if (!RunState.running) view?.post { showSummaryIfPending() }; map?.onResume(); map?.setMeMarker(Avatar.bitmap(requireContext())); map?.enableMyLocation(); apply() }
    override fun onPause() { RunState.unlisten(runListener); map?.onPause(); super.onPause() }
    override fun onDestroyView() { map?.onDestroy(); map = null; super.onDestroyView() }
}
