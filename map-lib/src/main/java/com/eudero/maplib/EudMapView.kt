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
    }

    val map: MapView
    private val myLoc: MyLocationNewOverlay
    private var meBitmap: Bitmap? = null
    val roadOverlay: RoadOverlay
    val pinOverlay: PinOverlay
    val courseOverlay: CourseOverlay
    val layerOverlay: LayerOverlay
    private val flow: FlowOverlay
    private var flowAnim: android.animation.ValueAnimator? = null
    private var track: Polyline? = null
    private var guide: Polyline? = null
    private val wheel: WheelView
    private val recenter: android.widget.ImageView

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
            setTileSource(TileSourceFactory.MAPNIK)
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
        // 어두운 회색조 지도 (밝은 지도를 뒤집고 색을 빼서 형광 연두가 돋보이게)
        map.overlayManager.tilesOverlay.setColorFilter(android.graphics.ColorMatrixColorFilter(floatArrayOf(
            -0.30f, -0.59f, -0.11f, 0f, 236f,
            -0.30f, -0.59f, -0.11f, 0f, 238f,
            -0.28f, -0.57f, -0.10f, 0f, 246f,
            0f, 0f, 0f, 1f, 0f)))
        val dens = resources.displayMetrics.density
        roadOverlay = RoadOverlay(dens); pinOverlay = PinOverlay(dens); courseOverlay = CourseOverlay(dens); layerOverlay = LayerOverlay(dens); flow = FlowOverlay(dens)
        map.overlays.add(RotationGestureOverlay(map).also { it.isEnabled = true })
        map.overlays.add(roadOverlay); map.overlays.add(layerOverlay); map.overlays.add(courseOverlay); map.overlays.add(pinOverlay)
        myLoc = MyLocationNewOverlay(GpsMyLocationProvider(ctx), map)
        val blank = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        myLoc.setPersonIcon(blank); myLoc.setDirectionArrow(blank, blank)
        map.overlays.add(myLoc)
        map.overlays.add(object : Overlay() { // 내 위치: 프로필 물방울 핀, 뾰족한 끝이 실제 위치
            override fun draw(c: Canvas, mv: MapView, shadow: Boolean) {
                if (shadow) return
                val l = myLoc.myLocation ?: return; val b = meBitmap ?: return
                val pt = Point(); mv.projection.toPixels(l, pt)
                c.drawBitmap(b, pt.x - b.width / 2f, pt.y - b.height.toFloat(), null)
            }
        })
        addView(map, LayoutParams(-1, -1))
        // OpenStreetMap 라이선스(ODbL)가 요구하는 출처 표기
        addView(TextView(ctx).apply {
            text = "© OpenStreetMap"; textSize = 10f; setTextColor(0xCCFFFFFF.toInt()); setPadding(dp(8f).toInt(), dp(2f).toInt(), dp(8f).toInt(), dp(2f).toInt())
            background = GradientDrawable().apply { cornerRadius = dp(8f); setColor(0x66000000) }
            setOnClickListener { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.openstreetmap.org/copyright")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).also { it.setMargins(dp(8f).toInt(), 0, 0, dp(8f).toInt()) })

        recenter = android.widget.ImageView(ctx).apply {
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER; setPadding(dp(7f).toInt(), dp(7f).toInt(), dp(7f).toInt(), dp(7f).toInt())
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xDD3A4250.toInt(), 0xDD12151A.toInt())).apply { shape = GradientDrawable.OVAL; setStroke(dp(1.2f).toInt(), 0x66FFFFFF) }
            elevation = dp(4f); setOnClickListener { centerOnMe() }
        }
        addView(recenter, LayoutParams(dp(46f).toInt(), dp(46f).toInt(), Gravity.BOTTOM or Gravity.END).also { it.setMargins(0, 0, dp(14f).toInt(), dp(14f).toInt()) })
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
        map.dispatchTouchEvent(cancel); cancel.recycle()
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
        set(v) { field = v; (recenter.layoutParams as LayoutParams).bottomMargin = dp(14f + v).toInt(); recenter.requestLayout() }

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

    /** "이 산책길로 간다" 안내 경로 (형광 연두). */
    fun setGuide(points: List<GeoPoint>, extraSouth: Double = 0.0) {
        guide = line(guide, points, LIME, 16f)
        setFocus(true); startFlow(points)
        if (points.size >= 2) {
            val b = BoundingBox.fromGeoPoints(points); val h = b.latNorth - b.latSouth
            val box = BoundingBox(b.latNorth, b.lonEast, b.latSouth - h * extraSouth, b.lonWest)
            map.post { runCatching { map.zoomToBoundingBox(box, true, 100) } }
        }
        map.invalidate()
    }
    fun clearGuide() { guide = line(guide, emptyList(), LIME, 0f); setFocus(false); stopFlow(); map.invalidate() }

    /** 길 안내 중에는 다른 길(코스·기본 도로)을 숨기고 가는 경로만 보이게 한다. */
    fun setFocus(on: Boolean) { courseOverlay.visible = !on; roadOverlay.visible = !on; map.invalidate() }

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
        val target = -bearing; var diff = target - map.mapOrientation
        while (diff > 180) diff -= 360; while (diff < -180) diff += 360
        map.mapOrientation = map.mapOrientation + diff * 0.4f
        map.controller.animateTo(me, 18.6, 900L)
    }

    fun onResume() { map.onResume(); if (hasLocationPermission()) myLoc.enableMyLocation() }
    fun onPause() { map.onPause(); myLoc.disableMyLocation() }
    fun onDestroy() { stopFlow(); map.onDetach() }
}
