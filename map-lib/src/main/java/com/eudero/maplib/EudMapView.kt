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
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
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
    }

    val map: MapView
    private val vec: org.maplibre.android.maps.MapView?         // 배경: 벡터 타일 지도 (카카오 키가 없을 때)
    private val kakao: KakaoBackground?                          // 배경: 카카오맵 (키가 있을 때)
    private var vecMap: MapLibreMap? = null
    private var lastCam: CameraPosition? = null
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
        kakao = if (kakaoKey.isNotBlank()) KakaoBackground(ctx, kakaoKey) else null
        if (kakao == null) MapLibre.getInstance(ctx)
        vec = if (kakao != null) null else org.maplibre.android.maps.MapView(ctx, org.maplibre.android.maps.MapLibreMapOptions.createFromAttributes(ctx).textureMode(true)).also { v ->
            v.onCreate(null)
            v.getMapAsync { m ->
                vecMap = m; m.uiSettings.setAllGesturesEnabled(false); m.uiSettings.isLogoEnabled = false; m.uiSettings.isAttributionEnabled = false
                val json = ctx.assets.open("style_dark.json").bufferedReader().use { it.readText() }
                m.setStyle(Style.Builder().fromJson(json))
            }
        }
        map.overlays.add(0, object : Overlay() {   // 매 프레임 osmdroid 카메라 → 벡터 지도 카메라로 맞춤
            override fun draw(c: Canvas, mv: MapView, shadow: Boolean) {
                if (shadow) return
                val w = mv.width; val h = mv.height; if (w == 0 || h == 0) return
                val p = mv.projection.fromPixels(w / 2, h / 2)
                if (kakao != null) return   // 카카오 모드는 별도 틱(kakaoTick)이 맞춘다
                val m = vecMap ?: return
                val cam = CameraPosition.Builder().target(LatLng(p.latitude, p.longitude)).zoom(mv.zoomLevelDouble - 1.0).bearing((-mv.mapOrientation).toDouble()).build()
                val l = lastCam
                if (l == null || l.target?.latitude != cam.target?.latitude || l.target?.longitude != cam.target?.longitude || l.zoom != cam.zoom || l.bearing != cam.bearing) { m.moveCamera(CameraUpdateFactory.newCameraPosition(cam)); lastCam = cam }
            }
        })
        if (kakao == null) map.overlays.add(RotationGestureOverlay(map).also { it.isEnabled = true })
        map.overlays.add(roadOverlay); map.overlays.add(layerOverlay); map.overlays.add(dotOverlay); map.overlays.add(courseOverlay); map.overlays.add(pinOverlay)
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
        (kakao ?: vec)?.let { addView(it, LayoutParams(-1, -1)) }
        if (kakao != null) map.maxZoomLevel = 22.0
        if (kakao != null) post { if (!kTicking) { kTicking = true; kakaoTick() } }
        addView(map, LayoutParams(-1, -1))
        if (kakao != null) map.elevation = dp(1f)   // 카카오 지도 그림 위에 우리 길·핀이 그려지게
        // OpenStreetMap 라이선스(ODbL)가 요구하는 출처 표기
        if (kakao == null) addView(TextView(ctx).apply {
            text = "© OpenFreeMap © OpenMapTiles © OpenStreetMap"; textSize = 10f; setTextColor(0xCCFFFFFF.toInt()); setPadding(dp(8f).toInt(), dp(2f).toInt(), dp(8f).toInt(), dp(2f).toInt())
            background = GradientDrawable().apply { cornerRadius = dp(8f); setColor(0x66000000) }
            setOnClickListener { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://openfreemap.org")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).also { it.setMargins(dp(8f).toInt(), 0, 0, dp(8f).toInt()) })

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
        map.dispatchTouchEvent(cancel); kakao?.forwardTouch(cancel); cancel.recycle()
    }

    private val kSynced = doubleArrayOf(Double.NaN, 0.0, 0.0, 0.0)   // 마지막으로 맞춘 상태: 위도, 경도, 줌, 방위
    private var kPendingUntil = 0L
    private val kExpect = doubleArrayOf(0.0, 0.0); private var kExpectUntil = 0L
    private var kTicking = false
    private fun kakaoTick() {
        val k = kakao ?: return
        if (isAttachedToWindow && map.width > 0) {
            val p = map.projection.fromPixels(map.width / 2, map.height / 2)
            syncFromKakao(k, map, p.latitude, p.longitude)
        }
        map.postOnAnimation { kakaoTick() }
    }
    /** 카카오 지도를 기준으로 길·핀 층의 카메라를 맞춘다(손가락으로 움직일 때). 코드로 움직일 땐 반대로 보낸다. */
    private fun syncFromKakao(k: KakaoBackground, mv: MapView, osmLat: Double, osmLon: Double) {
        if (!k.ready) return
        val w = mv.width; val h = mv.height; val now = android.os.SystemClock.uptimeMillis()
        val rot = (-mv.mapOrientation).toDouble()
        if (!k.driven) {   // 코드가 움직인 경우: 층 → 카카오
            val s = kSynced
            if (s[0].isNaN() || Math.abs(osmLat - s[0]) > 1e-6 || Math.abs(osmLon - s[1]) > 1e-6 || Math.abs(mv.zoomLevelDouble - s[2]) > 0.01 || Math.abs(rot - s[3]) > 0.3) {
                k.push(osmLat, osmLon, mv.zoomLevelDouble, rot); kPendingUntil = now + 250; kExpect[0] = osmLat; kExpect[1] = osmLon; kExpectUntil = now + 1500
            }
        }
        if (now < kPendingUntil) return
        val c = k.read() ?: return
        if (now < kExpectUntil) { if (Math.abs(c[0] - kExpect[0]) > 2e-5 || Math.abs(c[1] - kExpect[1]) > 2e-5) return else kExpectUntil = 0L }   // 카카오가 보낸 위치에 도착한 뒤에만 읽어서 따라간다
        val a = mv.projection.fromPixels(0, h / 2); val b = mv.projection.fromPixels(w, h / 2)
        val kk = 111320.0
        val mppOsm = Math.hypot((b.longitude - a.longitude) * kk * Math.cos(Math.toRadians(osmLat)), (b.latitude - a.latitude) * kk) / w
        if (mppOsm <= 0.0 || c[2] <= 0.0) return
        val z = mv.zoomLevelDouble + Math.log(mppOsm / c[2]) / Math.log(2.0)
        if (z < 3.0 || z > 22.0) return
        val dz = Math.abs(z - mv.zoomLevelDouble); val dLat = Math.abs(c[0] - osmLat); val dLon = Math.abs(c[1] - osmLon)
        val dRot = Math.abs(((-c[3] - mv.mapOrientation) + 540f) % 360f - 180f)
        if (dz >= 0.002 || dLat >= 2e-7 || dLon >= 2e-7 || dRot >= 0.05) {
            if (dz >= 0.002) mv.controller.setZoom(z)
            mv.mapOrientation = (-c[3]).toFloat()
            mv.controller.setCenter(GeoPoint(c[0], c[1]))
            val g1 = mv.projection.fromPixels(w / 2, h / 2)           // 내비게이션 중 중심이 아래로 내려가 있으면 그만큼 보정
            if (Math.abs(g1.latitude - c[0]) > 1e-7 || Math.abs(g1.longitude - c[1]) > 1e-7) mv.controller.setCenter(GeoPoint(2 * c[0] - g1.latitude, 2 * c[1] - g1.longitude))
            mv.invalidate()
        }
        val q = mv.projection.fromPixels(w / 2, h / 2)
        kSynced[0] = q.latitude; kSynced[1] = q.longitude; kSynced[2] = mv.zoomLevelDouble; kSynced[3] = (-mv.mapOrientation).toDouble()
    }

    private var downX = 0f; private var downY = 0f
    private val slop by lazy { android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat() }
    private val longPress = Runnable {
        val p = map.projection.fromPixels(downX.toInt(), downY.toInt())
        startWheel(downX, downY, GeoPoint(p.latitude, p.longitude))
    }

    fun fit(minLat: Double, maxLat: Double, minLon: Double, maxLon: Double, extraSouth: Double = 0.0) {
        val h = maxLat - minLat
        map.post { runCatching { map.zoomToBoundingBox(BoundingBox(maxLat, maxLon, minLat - h * extraSouth, minLon), true, 100) } }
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
        val k = kakao ?: return super.dispatchTouchEvent(ev)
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
        myLoc.runOnFirstFix { post { myLoc.myLocation?.let { map.controller.animateTo(it) } } }
    }
    fun centerOnMe() {
        enableMyLocation()
        myLoc.myLocation?.let { map.controller.animateTo(it); map.controller.setZoom(17.0) }
    }

    private fun line(old: Polyline?, pts: List<GeoPoint>, color: Int, width: Float): Polyline? {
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
        val box = BoundingBox.fromGeoPoints(points)
        map.post { runCatching { map.zoomToBoundingBox(box, true, 140) } }
    }

    /** 달린 경로 선. */
    fun setTrack(points: List<GeoPoint>, fit: Boolean = true) {
        track = line(track, points, trackColor, 14f)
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
        approachLine = line(approachLine, approach, Color.WHITE, 16f)
        guide = line(guide, course, LIME, 16f)
        map.overlays.remove(dotOverlay); map.overlays.add(map.overlays.size - 1, dotOverlay)   // 길 선 위
        val all = approach + course
        setFocus(true); startFlow(all)
        if (all.size >= 2) {
            val b = BoundingBox.fromGeoPoints(all); val h = b.latNorth - b.latSouth
            val box = BoundingBox(b.latNorth, b.lonEast, b.latSouth - h * extraSouth, b.lonWest)
            map.post { runCatching { map.zoomToBoundingBox(box, true, 100) } }
        }
        map.invalidate()
    }
    fun clearGuide() { guide = line(guide, emptyList(), LIME, 0f); approachLine = line(approachLine, emptyList(), Color.WHITE, 0f); setFocus(false); stopFlow(); map.invalidate() }

    /** 길 안내 중에는 다른 길(코스·기본 도로)을 숨기고 가는 경로만 보이게 한다. */
    fun setFocus(on: Boolean) { courseOverlay.visible = !on; map.invalidate() }

    private fun startFlow(points: List<GeoPoint>) {
        flow.path = points
        map.overlays.remove(flow); map.overlays.add(map.overlays.size - 1, flow)   // 경로 선 위, 내 위치 핀 아래
        if (flowAnim == null) flowAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1300; repeatCount = android.animation.ValueAnimator.INFINITE; interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { flow.phase = it.animatedValue as Float; map.postInvalidateOnAnimation() }
            start()
        }
    }
    private fun stopFlow() { flowAnim?.cancel(); flowAnim = null; flow.path = emptyList(); map.overlays.remove(flow) }
    val hasGuide get() = guide != null

    fun setLockVisible(v: Boolean) { lockBtn.visibility = if (v) VISIBLE else GONE; if (v) setFollowLock(true) }
    fun setFollowLock(on: Boolean) { followLock = on; lockBtn.setImageBitmap(LockIcons.draw(128, on)); onLockChanged?.invoke(on) }
    var bottomInsetLockDp = 0f

    /** 내비게이션 모드: 내 위치를 화면 아래쪽에 두고 가는 방향이 위로 가게 지도를 돌리며 따라간다 */
    var navActive = false; private set
    fun setNav(on: Boolean) {
        navActive = on
        recenter.visibility = if (on) GONE else VISIBLE
        if (on) { map.setMapCenterOffset(0, (height * 0.22f).toInt()); map.controller.setZoom(map.zoomLevelDouble) }
        else { map.setMapCenterOffset(0, 0); map.mapOrientation = 0f; map.invalidate() }
    }
    fun navTo(me: GeoPoint, bearing: Float) {
        if (!navActive) return
        navBearing = bearing; map.invalidate()
        if (!followLock) return
        val target = -bearing; var diff = target - map.mapOrientation
        while (diff > 180) diff -= 360; while (diff < -180) diff += 360
        map.mapOrientation = map.mapOrientation + diff * 0.4f
        map.controller.animateTo(me, 18.6, 900L)
    }

    fun onResume() { vec?.onStart(); vec?.onResume(); kakao?.onResume(); map.onResume(); if (hasLocationPermission()) myLoc.enableMyLocation() }
    fun onPause() { vec?.onPause(); vec?.onStop(); kakao?.onPause(); map.onPause(); myLoc.disableMyLocation() }
    fun onDestroy() { stopFlow(); vec?.onDestroy(); kakao?.onDestroy(); map.onDetach() }
}
