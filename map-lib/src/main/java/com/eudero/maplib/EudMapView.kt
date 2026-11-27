package com.eudero.maplib

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.widget.FrameLayout
import com.kakao.vectormap.LatLng as KLatLng

/**
 * 카카오맵 지도 위젯. 길·핀·내 위치·안내선은 모두 카카오 지도 안 요소로 그려 지도와 항상 함께 움직인다.
 * 제스처(이동·확대·회전)는 카카오 지도가 직접 처리하고, 꾹 누르면 원형 핑 휠.
 */
class EudMapView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : FrameLayout(ctx, attrs) {
    companion object {
        const val LIME = 0xFFB9FA03.toInt()
        /** 카카오맵 앱 키. 비어 있으면 예전 벡터 지도(MapLibre)로 돌아간다. */
        @JvmStatic var kakaoKey: String = ""
        /** 지도 위에 얹는 어두운 반투명 면(ARGB). 0이면 끔. */
        @JvmStatic var dimColor: Int = 0
    }

    private val kakao: KakaoBackground                           // 배경: 카카오맵
    private val loc = SmoothLocationProvider(ctx)
    private var meBitmap: Bitmap? = null
    val pinOverlay: PinOverlay
    val courseOverlay: CourseOverlay
    val layerOverlay: LayerOverlay          // 경사 구간(길 아래)
    private val wheel: WheelView
    private val recenter: android.widget.ImageView
    private val lockBtn: android.widget.ImageView
    /** 시점 잠금: 잠그면 내 위치를 따라가며 가는 방향이 위, 열면 지도를 마음대로 움직여도 그대로 유지 */
    var followLock = true; private set
    var onLockChanged: ((Boolean) -> Unit)? = null
    private var navBearing = 0f

    enum class MenuAction { WRITE, PHOTO, WARN }
    /** 핑 휠에서 선택하고 놓았을 때 (눌렀던 지점의 좌표). */
    var onMenuAction: ((MenuAction, GeoPoint) -> Unit)? = null
    private var menuPoint: GeoPoint? = null
    var trackColor: Int = LIME

    val myLocation: GeoPoint? get() = loc.last?.let { GeoPoint(it.latitude, it.longitude) }

    init {
        pinOverlay = PinOverlay(); courseOverlay = CourseOverlay(); layerOverlay = LayerOverlay()
        kakao = KakaoBackground(ctx, kakaoKey)
        addView(kakao, LayoutParams(-1, -1))
        run {
            kakao.onState = { st -> if (st == "ready") post {
                val km = kakao.kakaoMap
                if (km != null && kov == null) {
                    kov = KakaoOverlays(km, ctx, resources.displayMetrics.density, courseOverlay, pinOverlay, layerOverlay).also {
                        it.onPinTap = { p -> pinOverlay.onPinTap?.invoke(p) }
                        it.onCourseTap = { c -> courseOverlay.onCourseTap?.invoke(c) }
                    }
                    kov?.setDim(dimColor != 0, dimColor)
                    kApply()
                }
            } }
        }
        post { kakaoTick() }
        recenter = android.widget.ImageView(ctx).apply {
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER; setPadding(dp(7f).toInt(), dp(7f).toInt(), dp(7f).toInt(), dp(7f).toInt())
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xDD3A4250.toInt(), 0xDD12151A.toInt())).apply { shape = GradientDrawable.OVAL; setStroke(dp(1.2f).toInt(), 0x66FFFFFF) }
            elevation = dp(4f); setOnClickListener { centerOnMe() }
        }
        addView(recenter, LayoutParams(dp(46f).toInt(), dp(46f).toInt(), Gravity.BOTTOM or Gravity.END).also { it.setMargins(0, 0, dp(14f).toInt(), dp(14f).toInt()) })
        lockBtn = android.widget.ImageView(ctx).apply {
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER; setPadding(dp(9f).toInt(), dp(9f).toInt(), dp(9f).toInt(), dp(9f).toInt()); visibility = GONE
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xDD3A4250.toInt(), 0xDD12151A.toInt())).apply { shape = GradientDrawable.OVAL; setStroke(dp(1.2f).toInt(), 0x66FFFFFF) }
            elevation = dp(4f); setImageBitmap(LockIcons.draw(128, true))
            setOnClickListener { setFollowLock(!followLock) }
        }
        addView(lockBtn, LayoutParams(dp(46f).toInt(), dp(46f).toInt(), Gravity.BOTTOM or Gravity.END).also { it.setMargins(0, 0, dp(14f).toInt(), dp(14f + 56f).toInt()) })
        // 확대·축소 버튼(손가락 핀치도 그대로 됨)
        fun zoomBtn(label: String, delta: Int) = TextViewBtn(ctx, label).also { b -> b.setOnClickListener { kakao.zoomBy(delta) } }
        val zin = zoomBtn("+", 1); val zout = zoomBtn("−", -1)
        addView(zin, LayoutParams(dp(40f).toInt(), dp(40f).toInt(), Gravity.END or Gravity.CENTER_VERTICAL).also { it.setMargins(0, 0, dp(14f).toInt(), dp(24f).toInt()) })
        addView(zout, LayoutParams(dp(40f).toInt(), dp(40f).toInt(), Gravity.END or Gravity.CENTER_VERTICAL).also { it.setMargins(0, dp(24f).toInt(), dp(14f).toInt(), 0) })
        wheel = WheelView(ctx).apply {
            visibility = GONE
            items = listOf(
                WheelView.Item("✏", "글쓰기", -90f, LIME),
                WheelView.Item("📷", "사진", 150f, LIME),
                WheelView.Item("⚠", "신고", 30f, 0xFFFF5252.toInt()))
        }
        addView(wheel, LayoutParams(-1, -1))
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density

    /** 둥근 유리 느낌 글자 버튼 */
    private inner class TextViewBtn(c: Context, label: String) : android.widget.TextView(c) {
        init {
            text = label; textSize = 20f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; typeface = MapFonts.bold
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xDD3A4250.toInt(), 0xDD12151A.toInt())).apply { shape = GradientDrawable.OVAL; setStroke(dp(1.2f).toInt(), 0x66FFFFFF) }
            elevation = dp(4f)
        }
    }

    /** 앱이 가진 아이콘 이미지로 버튼/핑 휠을 바꿔 끼운다 */
    fun setRecenterIcon(b: Bitmap) { recenter.setImageBitmap(b) }
    fun setWheelIcons(write: Bitmap?, photo: Bitmap?, report: Bitmap?) { wheel.items.getOrNull(0)?.bmp = write; wheel.items.getOrNull(1)?.bmp = photo; wheel.items.getOrNull(2)?.bmp = report }

    /** 내 위치 핀 (흰색 유리 물방울, 프로필 얼굴). 아래쪽 뾰족한 끝이 실제 위치. */
    fun setMeMarker(face: Bitmap?) {
        val d = resources.displayMetrics.density; val w = (50 * d).toInt(); val h = (64 * d).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(bmp)
        val r = w / 2f - 3 * d; val cx = w / 2f; val cy = r + 3 * d
        val path = Path().apply { addCircle(cx, cy, r, Path.Direction.CW); moveTo(cx - r * 0.62f, cy + r * 0.78f); lineTo(cx, h - 1f * d); lineTo(cx + r * 0.62f, cy + r * 0.78f); close() }
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), 0xCC3A4250.toInt(), 0xCC12151A.toInt(), Shader.TileMode.CLAMP); c.drawPath(path, p); p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.6f * d; p.color = Color.WHITE; c.drawPath(path, p)
        val ir = r - 4.5f * d
        if (face != null) {
            val clip = Path().apply { addCircle(cx, cy, ir, Path.Direction.CW) }
            c.save(); c.clipPath(clip)
            c.drawBitmap(face, null, RectF(cx - ir, cy - ir, cx + ir, cy + ir), Paint(Paint.FILTER_BITMAP_FLAG))
            c.restore()
        }
        meBitmap = bmp
    }

    private fun startWheel(x: Float, y: Float, g: GeoPoint) {
        menuPoint = g
        wheel.open(x, y, width, height)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val now = android.os.SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, x, y, 0)
        kakao.forwardTouch(cancel); cancel.recycle()
    }

    private var lastMeKey = ""
    private var lastKnownAt = 0L; private var lastKnownVal: GeoPoint? = null
    private fun cachedLast(): GeoPoint? {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastKnownAt > 3000) { lastKnownAt = now; lastKnownVal = lastKnown() }
        return lastKnownVal
    }
    private fun kakaoTick() {
        kov?.let { o ->
            o.sync()
            val l = loc.last?.let { GeoPoint(it.latitude, it.longitude) } ?: cachedLast()
            if (l != null) {
                val key = "${l.latitude},${l.longitude},${meBitmap?.hashCode()},$navActive,$navBearing"
                if (key != lastMeKey) { lastMeKey = key; o.updateMe(l.latitude, l.longitude, meBitmap, navActive, navBearing) }
            }
        }
        postOnAnimation { kakaoTick() }
    }

    /** 처음 위치를 받아 지도를 거기로 맞춘다(사용자가 직접 움직이기 전까지 한 번). */
    private var centeredOnce = false
    private var wantCenter = false
    private fun lastKnown(): GeoPoint? {
        if (!hasLocationPermission()) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
        var best: android.location.Location? = null
        for (p in listOf("gps", "network", "fused", "passive")) runCatching { lm.getLastKnownLocation(p) }.getOrNull()?.let { if (best == null || it.time > best!!.time) best = it }
        return best?.let { GeoPoint(it.latitude, it.longitude) }
    }
    private fun flyToMe(level: Int, animMs: Int): Boolean {
        val me = loc.last?.let { GeoPoint(it.latitude, it.longitude) } ?: lastKnown() ?: return false
        kakao.moveTo(me.latitude, me.longitude, level, 0.0, animMs); return true
    }
    /** 내 위치를 잡을 때까지(최대 timeoutMs) 기다렸다가 지도를 거기로 맞추고 알려준다. 못 잡으면 기본 위치 그대로. */
    fun whenLocated(timeoutMs: Long, done: () -> Unit) {
        enableMyLocation()
        val t0 = android.os.SystemClock.uptimeMillis()
        val r = object : Runnable { override fun run() {
            if (centeredOnce || !hasLocationPermission() || android.os.SystemClock.uptimeMillis() - t0 > timeoutMs) { done(); return }
            if (flyToMe(START_LEVEL, 0)) { centeredOnce = true; postDelayed(done, 250); return }
            postDelayed(this, 150)
        } }
        r.run()
    }
    private val START_LEVEL = 14   // 화면 가로 약 1.6km(내 주변 반경 약 800m)
    private fun kakaoLevelFor(osmZoom: Double) = Math.round(osmZoom - 1.0).toInt()
    /** 시작 위치 지정 (내 위치를 아직 모를 때만 쓰는 기본 위치). */
    fun setStart(lat: Double, lon: Double, osmZoom: Double) {
        if (centeredOnce) return
        if (flyToMe(START_LEVEL, 0)) { centeredOnce = true; return }
        wantCenter = true
        kakao.moveTo(lat, lon, kakaoLevelFor(osmZoom), 0.0, 0)
    }

    private var downX = 0f; private var downY = 0f
    private val slop by lazy { android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat() }
    private val longPress = Runnable {
        val kp = kakao.kakaoMap?.fromScreenPoint(downX.toInt(), downY.toInt())
        if (kp != null) { startWheel(downX, downY, GeoPoint(kp.latitude, kp.longitude)); return@Runnable }
    }

    fun fit(minLat: Double, maxLat: Double, minLon: Double, maxLon: Double, extraSouth: Double = 0.0) {
        val h = maxLat - minLat
        kakao.fitBounds(minLat - h * extraSouth, maxLat, minLon, maxLon, dp(50f).toInt())
    }
    var bottomInsetDp: Float = 0f
        set(v) { field = v; (recenter.layoutParams as LayoutParams).bottomMargin = dp(14f + v).toInt(); recenter.requestLayout(); (lockBtn.layoutParams as LayoutParams).bottomMargin = dp(14f + v + 56f).toInt(); lockBtn.requestLayout() }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (menuPoint == null) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y; postDelayed(longPress, 480) }
                MotionEvent.ACTION_MOVE -> if (kotlin.math.hypot(ev.x - downX, ev.y - downY) > slop) removeCallbacks(longPress)
                else -> removeCallbacks(longPress)
            }
        }
        val g = menuPoint ?: return super.dispatchTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (wheel.move(ev.x, ev.y)) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            MotionEvent.ACTION_UP -> {
                val s = wheel.selected; closeWheel()
                if (s >= 0) onMenuAction?.invoke(MenuAction.values()[s], g)
            }
            MotionEvent.ACTION_CANCEL -> closeWheel()
        }
        return true
    }
    private fun closeWheel() { menuPoint = null; wheel.close() }

    fun hasLocationPermission() =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private var fixHandled = false
    fun enableMyLocation() {
        if (!hasLocationPermission()) return
        loc.start { _ -> onFix() }
        if (!centeredOnce) { if (flyToMe(START_LEVEL, 0)) centeredOnce = true }
    }
    private fun onFix() {
        if (!fixHandled) {
            fixHandled = true
            if (!centeredOnce || wantCenter) { if (flyToMe(START_LEVEL, if (wantCenter) 700 else 0)) { centeredOnce = true; wantCenter = false } }
        }
        if (waitingMe) { waitingMe = false; flyToMe(kakaoLevelFor(17.0), 400) }
    }
    private var waitingMe = false
    /** 내 위치 버튼: 위치를 알면 바로 그곳으로, 아직 모르면 찾는 대로 이동한다. */
    fun centerOnMe() {
        enableMyLocation()
        if (!hasLocationPermission()) { android.widget.Toast.makeText(context, "위치 권한을 허용하면 내 위치로 갈 수 있어요", android.widget.Toast.LENGTH_SHORT).show(); return }
        if (!flyToMe(kakaoLevelFor(17.0), 400)) { waitingMe = true; android.widget.Toast.makeText(context, "내 위치를 찾는 중이에요", android.widget.Toast.LENGTH_SHORT).show() }
    }

    private val kLineState = HashMap<String, Triple<List<GeoPoint>, Int, Float>>()
    private var kFlowState: List<GeoPoint> = emptyList()
    private var kov: KakaoOverlays? = null
    private fun kApply() {
        val o = kov ?: return
        for ((key, v) in kLineState) o.setLine(key, v.first.map { KLatLng.from(it.latitude, it.longitude) }, v.second, v.third)
        o.setFlow(kFlowState.map { KLatLng.from(it.latitude, it.longitude) })
    }
    private fun line(pts: List<GeoPoint>, color: Int, width: Float, key: String) {
        if (pts.size < 2 || width <= 0f) { kLineState.remove(key); kov?.setLine(key, emptyList(), color, 0f) }
        else { kLineState[key] = Triple(pts, color, width); kov?.setLine(key, pts.map { KLatLng.from(it.latitude, it.longitude) }, color, width) }
    }

    private fun fit(points: List<GeoPoint>) {
        if (points.size < 2) return
        kakao.fitBounds(points.minOf { it.latitude }, points.maxOf { it.latitude }, points.minOf { it.longitude }, points.maxOf { it.longitude }, dp(60f).toInt())
    }

    /** 달린 경로 선. */
    fun setTrack(points: List<GeoPoint>, fit: Boolean = true) {
        line(points, trackColor, 14f, "track")
        if (fit) fit(points)
    }

    /** 경사 구간과 신호등·횡단보도 레이어를 켜거나 끈다 */
    fun setLayers(segs: List<Seg>, dots: List<Dot>, on: Boolean) {
        layerOverlay.segs = segs; layerOverlay.showSlope = on   // 횡단보도 점은 그리지 않는다(개수만 안내)
    }

    /** 안내 경로: 합류길까지(approach)는 흰색, 남은 코스(course)는 형광 연두. 위로 신호등·횡단보도, 맨 위에 흐르는 화살표 */
    fun setGuide(approach: List<GeoPoint>, course: List<GeoPoint>, extraSouth: Double = 0.0) {
        line(approach, Color.WHITE, 16f, "approach")
        line(course, LIME, 16f, "guide")
        val all = approach + course
        setFocus(true); startFlow(all)
        if (all.size >= 2) kakao.fitBounds(all.minOf { it.latitude }, all.maxOf { it.latitude }, all.minOf { it.longitude }, all.maxOf { it.longitude }, dp(50f).toInt(), dp(bottomInsetDp + 20f).toInt())
    }
    fun clearGuide() { line(emptyList(), LIME, 0f, "guide"); line(emptyList(), Color.WHITE, 0f, "approach"); setFocus(false); stopFlow() }

    /** 길 안내 중에는 다른 길(코스·기본 도로)을 숨기고 가는 경로만 보이게 한다. */
    fun setFocus(on: Boolean) { courseOverlay.visible = !on }

    private fun startFlow(points: List<GeoPoint>) { kFlowState = points; kov?.setFlow(points.map { KLatLng.from(it.latitude, it.longitude) }) }
    private fun stopFlow() { kFlowState = emptyList(); kov?.setFlow(emptyList()) }
    val hasGuide get() = kLineState.containsKey("guide")

    fun setLockVisible(v: Boolean) { lockBtn.visibility = if (v) VISIBLE else GONE; if (v) setFollowLock(true) }
    fun setFollowLock(on: Boolean) { followLock = on; lockBtn.setImageBitmap(LockIcons.draw(128, on)); onLockChanged?.invoke(on) }
    var bottomInsetLockDp = 0f

    /** 내비게이션 모드: 내 위치를 화면 아래쪽에 두고 가는 방향이 위로 가게 지도를 돌리며 따라간다 */
    var navActive = false; private set
    fun setNav(on: Boolean) {
        navActive = on
        recenter.visibility = if (on) GONE else VISIBLE
        if (!on) kakao.moveTo(kakao.read()?.get(0) ?: 0.0, kakao.read()?.get(1) ?: 0.0, null, 0.0, 300)
    }
    fun navTo(me: GeoPoint, bearing: Float) {
        if (!navActive) return
        navBearing = bearing
        if (!followLock) return
        // 내 위치가 화면 아래쪽에 오도록 카메라 중심을 진행 방향 앞으로 밀어준다
        val mpp = kakao.read()?.get(2) ?: 0.5
        val ahead = height * 0.22 * mpp; val br = Math.toRadians(bearing.toDouble())
        val lat = me.latitude + Math.cos(br) * ahead / 111320.0
        val lon = me.longitude + Math.sin(br) * ahead / (111320.0 * Math.cos(Math.toRadians(me.latitude)))
        kakao.moveTo(lat, lon, 17, bearing.toDouble(), 900)
    }

    fun onResume() { kakao.onResume(); if (hasLocationPermission()) loc.start { _ -> onFix() } }
    fun onPause() { kakao.onPause(); loc.stop() }
    fun onDestroy() { stopFlow(); kakao.onDestroy() }
}
