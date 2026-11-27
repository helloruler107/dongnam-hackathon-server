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
import android.widget.TextView
import com.kakao.vectormap.LatLng as KLatLng
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.views.overlay.TilesOverlay
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.gestures.RotationGestureOverlay
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.File

/**
 * 독립 지도 위젯 (osmdroid, 키 불필요). 다크 타일 + 형광 연두 강조.
 * 핀치줌/이동/회전, 내 위치(프로필 물방울 핀), 꾹 누르면 원형 핑 휠, 경로 선, 안내 경로.
 */
class EudMapView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : FrameLayout(ctx, attrs) {
    companion object {
        const val LIME = 0xFFB9FA03.toInt()
        /** 카카오맵 앱 키. 비어 있으면 예전 벡터 지도(MapLibre)로 돌아간다. */
        @JvmStatic var kakaoKey: String = ""
        /** 지도 위에 얹는 어두운 반투명 면(ARGB). 0이면 끔. */
        @JvmStatic var dimColor: Int = 0
    }

    val map: MapView
    private val kakao: KakaoBackground                           // 배경: 카카오맵
    private val myLoc: MyLocationNewOverlay
    private var meBitmap: Bitmap? = null
    val roadOverlay: RoadOverlay
    val pinOverlay: PinOverlay
    val courseOverlay: CourseOverlay
    val layerOverlay: LayerOverlay          // 경사 구간(길 아래)
    val dotOverlay: LayerOverlay            // 신호등·횡단보도(길 위)
    private var approachLine: Polyline? = null
    private val flow: FlowOverlay
    private var flowAnim: android.animation.ValueAnimator? = null
    private var track: Polyline? = null
    private var guide: Polyline? = null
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

    val myLocation: GeoPoint? get() = myLoc.myLocation?.let { GeoPoint(it.latitude, it.longitude) }

    init {
        Configuration.getInstance().apply {
            // OSM 타일 이용 정책: 앱을 식별하는 User-Agent, 적은 동시 다운로드, 캐시 사용
            userAgentValue = "${ctx.packageName}/1.4.1 (Android; ddwigobo hackathon app)"
            tileDownloadThreads = 2; tileFileSystemThreads = 2
            osmdroidBasePath = File(ctx.cacheDir, "osmdroid")
            osmdroidTileCache = File(osmdroidBasePath, "tiles")
        }
        map = MapView(ctx).apply {
            setMultiTouchControls(true)
            isTilesScaledToDpi = true
            isFlingEnabled = true
            minZoomLevel = 8.0; maxZoomLevel = 20.0
            // 부울경 범위 밖은 지도를 넘기지 못하게 제한 (타일 자체를 자르진 않음)
            setScrollableAreaLimitLatitude(36.15, 34.35, 0)
            setScrollableAreaLimitLongitude(127.3, 129.95, 0)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(15.0)
            controller.setCenter(GeoPoint(35.1796, 129.0756))
        }
        val dens = resources.displayMetrics.density
        roadOverlay = RoadOverlay(dens).also { it.visible = false };   // 벡터 지도가 도로를 그리므로 기본 도로 선은 끔(길찾기 데이터로만 사용)
        pinOverlay = PinOverlay(dens); courseOverlay = CourseOverlay(dens); layerOverlay = LayerOverlay(dens).also { it.drawDots = false }; dotOverlay = LayerOverlay(dens).also { it.drawSlope = false }; flow = FlowOverlay(dens)
        map.overlayManager.tilesOverlay.isEnabled = false     // 래스터 타일은 쓰지 않는다 (겹쳐 그리는 레이어와 제스처만 osmdroid가 맡음)
        map.setUseDataConnection(false); map.setBackgroundColor(Color.TRANSPARENT)
        kakao = KakaoBackground(ctx, kakaoKey)
        myLoc = MyLocationNewOverlay(SmoothLocationProvider(ctx), map)
        val blank = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        myLoc.setPersonIcon(blank); myLoc.setDirectionArrow(blank, blank)
        map.overlays.add(myLoc)
        map.overlays.add(object : Overlay() { // 내 위치: 프로필 물방울 핀, 뾰족한 끝이 실제 위치
            override fun draw(c: Canvas, mv: MapView, shadow: Boolean) {
                if (shadow) return
                val l = myLoc.myLocation ?: return; val b = meBitmap ?: return
                val pt = Point(); mv.projection.toPixels(l, pt)
                if (navActive) { // 내비게이션: 가는 방향(앞)을 가리키는 뾰족한 화살촉
                    val ang = navBearing + mv.mapOrientation; val d = resources.displayMetrics.density
                    c.save(); c.translate(pt.x.toFloat(), pt.y.toFloat()); c.rotate(ang)
                    val tri = Path().apply { moveTo(0f, -34f * d); lineTo(12f * d, -8f * d); lineTo(0f, -14f * d); lineTo(-12f * d, -8f * d); close() }
                    val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LIME }; c.drawPath(tri, fp)
                    fp.style = Paint.Style.STROKE; fp.strokeWidth = 2f * d; fp.color = Color.WHITE; c.drawPath(tri, fp); c.restore()
                }
                c.drawBitmap(b, pt.x - b.width / 2f, pt.y - b.height.toFloat(), null)
            }
        })
        addView(kakao, LayoutParams(-1, -1))
        run {
            map.maxZoomLevel = 22.0; map.alpha = 0f   // 층은 카메라 계산용으로만 쓰고 화면에는 그리지 않는다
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
        addView(map, LayoutParams(-1, -1))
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
        meBitmap = bmp; map.invalidate()
    }

    private fun startWheel(x: Float, y: Float, g: GeoPoint) {
        menuPoint = g
        wheel.open(x, y, width, height)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val now = android.os.SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, x, y, 0)
        map.dispatchTouchEvent(cancel); kakao.forwardTouch(cancel); cancel.recycle()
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
            val l = myLoc.myLocation?.let { GeoPoint(it.latitude, it.longitude) } ?: cachedLast()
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
        val me = myLoc.myLocation?.let { GeoPoint(it.latitude, it.longitude) } ?: lastKnown() ?: return false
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
    private val START_LEVEL = 15   // 화면 가로 약 800m(내 주변 반경 약 400m)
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
        val p = map.projection.fromPixels(downX.toInt(), downY.toInt())
        startWheel(downX, downY, GeoPoint(p.latitude, p.longitude))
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
        val g = menuPoint ?: return dispatchMap(ev)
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
    private var mapGesture = true   // 카카오 모드: 탭만 우리 층이 받고, 끌기·확대·회전은 카카오 지도가 받는다
    private fun dispatchMap(ev: MotionEvent): Boolean {
        val k = kakao
        k.forwardTouch(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> mapGesture = true
            MotionEvent.ACTION_POINTER_DOWN -> if (mapGesture) { mapGesture = false; val c = MotionEvent.obtain(ev); c.action = MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(c); c.recycle() }
            MotionEvent.ACTION_MOVE -> if (mapGesture && kotlin.math.hypot(ev.x - downX, ev.y - downY) > slop) { mapGesture = false; val c = MotionEvent.obtain(ev); c.action = MotionEvent.ACTION_CANCEL; super.dispatchTouchEvent(c); c.recycle() }
        }
        return if (mapGesture || ev.actionMasked == MotionEvent.ACTION_DOWN) super.dispatchTouchEvent(ev) else true
    }
    private fun closeWheel() { menuPoint = null; wheel.close() }

    fun hasLocationPermission() =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun enableMyLocation() {
        if (!hasLocationPermission()) return
        myLoc.enableMyLocation()
        myLoc.runOnFirstFix { post {
            if (!centeredOnce || wantCenter) { if (flyToMe(START_LEVEL, if (wantCenter) 700 else 0)) { centeredOnce = true; wantCenter = false } }
            else if (waitingMe) { waitingMe = false; flyToMe(kakaoLevelFor(17.0), 400) }
        } }
        if (!centeredOnce) { if (flyToMe(START_LEVEL, 0)) centeredOnce = true }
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
    private fun line(old: Polyline?, pts: List<GeoPoint>, color: Int, width: Float, key: String = ""): Polyline? {
        run {   // 지도 안 선으로 그린다
            if (pts.size < 2 || width <= 0f) { kLineState.remove(key); kov?.setLine(key, emptyList(), color, 0f) }
            else { kLineState[key] = Triple(pts, color, width); kov?.setLine(key, pts.map { KLatLng.from(it.latitude, it.longitude) }, color, width) }
            return null
        }
        old?.let { map.overlays.remove(it) }
        if (pts.size < 2) return null
        return Polyline(map).also {
            it.setPoints(pts); it.outlinePaint.color = color; it.outlinePaint.strokeWidth = width
            it.outlinePaint.strokeCap = Paint.Cap.ROUND; it.outlinePaint.strokeJoin = Paint.Join.ROUND
            map.overlays.add(map.overlays.size - 1, it) // 내 위치 핀 아래
        }
    }

    private fun fit(points: List<GeoPoint>) {
        if (points.size < 2) return
        kakao.fitBounds(points.minOf { it.latitude }, points.maxOf { it.latitude }, points.minOf { it.longitude }, points.maxOf { it.longitude }, dp(60f).toInt())
    }

    /** 달린 경로 선. */
    fun setTrack(points: List<GeoPoint>, fit: Boolean = true) {
        track = line(track, points, trackColor, 14f, "track")
        if (fit) fit(points); map.invalidate()
    }

    /** 경사 구간과 신호등·횡단보도 레이어를 켜거나 끈다 */
    fun setLayers(segs: List<Seg>, dots: List<Dot>, on: Boolean) {
        layerOverlay.segs = segs; layerOverlay.showSlope = on
        dotOverlay.dots = dots; dotOverlay.showCross = on
        map.invalidate()
    }

    /** 안내 경로: 합류길까지(approach)는 흰색, 남은 코스(course)는 형광 연두. 위로 신호등·횡단보도, 맨 위에 흐르는 화살표 */
    fun setGuide(approach: List<GeoPoint>, course: List<GeoPoint>, extraSouth: Double = 0.0) {
        approachLine = line(approachLine, approach, Color.WHITE, 16f, "approach")
        guide = line(guide, course, LIME, 16f, "guide")
        val all = approach + course
        setFocus(true); startFlow(all)
        if (all.size >= 2) kakao.fitBounds(all.minOf { it.latitude }, all.maxOf { it.latitude }, all.minOf { it.longitude }, all.maxOf { it.longitude }, dp(50f).toInt(), dp(bottomInsetDp + 20f).toInt())
        map.invalidate()
    }
    fun clearGuide() { guide = line(guide, emptyList(), LIME, 0f, "guide"); approachLine = line(approachLine, emptyList(), Color.WHITE, 0f, "approach"); setFocus(false); stopFlow(); map.invalidate() }

    /** 길 안내 중에는 다른 길(코스·기본 도로)을 숨기고 가는 경로만 보이게 한다. */
    fun setFocus(on: Boolean) { courseOverlay.visible = !on; map.invalidate() }

    private fun startFlow(points: List<GeoPoint>) {
        run { kFlowState = points; kov?.setFlow(points.map { KLatLng.from(it.latitude, it.longitude) }); return }
        flow.path = points
        map.overlays.remove(flow); map.overlays.add(map.overlays.size - 1, flow)   // 경로 선 위, 내 위치 핀 아래
        if (flowAnim == null) flowAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1300; repeatCount = android.animation.ValueAnimator.INFINITE; interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { flow.phase = it.animatedValue as Float; map.postInvalidateOnAnimation() }
            start()
        }
    }
    private fun stopFlow() {
        run { kFlowState = emptyList(); kov?.setFlow(emptyList()); return }
        flowAnim?.cancel(); flowAnim = null; flow.path = emptyList(); map.overlays.remove(flow) }
    val hasGuide get() = guide != null || kLineState.containsKey("guide")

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

    fun onResume() { kakao.onResume(); map.onResume(); if (hasLocationPermission()) myLoc.enableMyLocation() }
    fun onPause() { kakao.onPause(); map.onPause(); myLoc.disableMyLocation() }
    fun onDestroy() { stopFlow(); kakao.onDestroy(); map.onDetach() }
}
