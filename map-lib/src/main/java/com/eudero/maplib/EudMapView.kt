package com.eudero.maplib

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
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
 * 독립 지도 위젯. OpenStreetMap(키 불필요), 핀치줌/이동/회전, 현재 위치, 꾹 누르면 + 버튼, 경로 선 그리기.
 * 다른 프로젝트에서는 `include(":map-lib")` 후 `EudMapView`만 쓰면 된다.
 */
class EudMapView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : FrameLayout(ctx, attrs) {

    val map: MapView
    private val myLoc: MyLocationNewOverlay
    private val recenter: TextView
    private var track: Polyline? = null
    val roadOverlay: RoadOverlay
    val pinOverlay: PinOverlay

    enum class MenuAction { WRITE, PHOTO, WARN }
    /** 꾹 누른 채 놓으면 WRITE, 왼쪽으로 끌고 놓으면 PHOTO, 오른쪽이면 WARN. */
    var onMenuAction: ((MenuAction, GeoPoint) -> Unit)? = null
    private var menuPoint: GeoPoint? = null
    private var menuX = 0f
    private var menuSel = MenuAction.WRITE
    private lateinit var menuView: LinearLayout
    private val menuItems = HashMap<MenuAction, TextView>()
    var trackColor: Int = Color.parseColor("#FF5A1F")

    init {
        Configuration.getInstance().apply {
            userAgentValue = ctx.packageName
            osmdroidBasePath = File(ctx.cacheDir, "osmdroid")
            osmdroidTileCache = File(osmdroidBasePath, "tiles")
        }
        map = MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)            // 핀치 줌 + 두 손가락 회전
            isTilesScaledToDpi = true
            isFlingEnabled = true
            minZoomLevel = 5.0
            maxZoomLevel = 20.0
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(15.0)
            controller.setCenter(GeoPoint(35.1796, 129.0756)) // 부산
        }
        map.overlays.add(RotationGestureOverlay(map).also { it.isEnabled = true })
        map.overlays.add(object : Overlay() {
            override fun onLongPress(e: MotionEvent, mv: MapView): Boolean {
                val p = mv.projection.fromPixels(e.x.toInt(), e.y.toInt())
                startMenu(e.x, e.y, GeoPoint(p.latitude, p.longitude))
                return true
            }
        })
        val dens = resources.displayMetrics.density
        roadOverlay = RoadOverlay(dens); pinOverlay = PinOverlay(dens)
        map.overlays.add(roadOverlay); map.overlays.add(pinOverlay)
        myLoc = MyLocationNewOverlay(GpsMyLocationProvider(ctx), map)
        map.overlays.add(myLoc)
        addView(map, LayoutParams(-1, -1))

        menuView = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; visibility = GONE; elevation = dp(8f) }
        for ((a, label) in listOf(MenuAction.PHOTO to "📷\n사진", MenuAction.WRITE to "✏\n글쓰기", MenuAction.WARN to "⚠\n경고")) {
            val t = TextView(ctx).apply { text = label; textSize = 13f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); setPadding(0, dp(6f).toInt(), 0, dp(6f).toInt()) }
            menuItems[a] = t; menuView.addView(t, LinearLayout.LayoutParams(dp(80f).toInt(), dp(64f).toInt()).also { it.setMargins(dp(4f).toInt(), 0, dp(4f).toInt(), 0) })
        }
        addView(menuView, LayoutParams(-2, -2))
        recenter = TextView(ctx).apply {
            text = "◎"; textSize = 22f; setTextColor(Color.parseColor("#333333")); gravity = Gravity.CENTER
            background = circle(Color.WHITE); elevation = dp(4f)
            setOnClickListener { centerOnMe() }
        }
        addView(recenter, LayoutParams(dp(44f).toInt(), dp(44f).toInt(), Gravity.BOTTOM or Gravity.END).also {
            it.setMargins(0, 0, dp(14f).toInt(), dp(14f).toInt())
        })
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun circle(c: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c) }

    private fun startMenu(x: Float, y: Float, g: GeoPoint) {
        menuPoint = g; menuX = x; menuSel = MenuAction.WRITE
        val w = dp(80f + 8f) * 3
        menuView.visibility = VISIBLE
        menuView.translationX = (x - w / 2).coerceIn(0f, (width - w).coerceAtLeast(0f))
        menuView.translationY = (y - dp(64f) - dp(60f)).coerceAtLeast(dp(8f))
        paintMenu()
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        val now = android.os.SystemClock.uptimeMillis()
        val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, x, y, 0)
        map.dispatchTouchEvent(cancel); cancel.recycle()
    }

    private fun paintMenu() {
        for ((a, t) in menuItems) t.background = GradientDrawable().apply {
            cornerRadius = dp(14f)
            setColor(when { a != menuSel -> Color.parseColor("#99000000"); a == MenuAction.WARN -> Color.parseColor("#E53935"); else -> Color.parseColor("#FF5A1F") })
        }
        menuItems[menuSel]?.animate()?.scaleX(1.1f)?.scaleY(1.1f)?.setDuration(80)?.start()
        for ((a, t) in menuItems) if (a != menuSel) t.animate().scaleX(1f).scaleY(1f).setDuration(80).start()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val g = menuPoint ?: return super.dispatchTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - menuX; val th = dp(50f)
                val sel = when { dx < -th -> MenuAction.PHOTO; dx > th -> MenuAction.WARN; else -> MenuAction.WRITE }
                if (sel != menuSel) { menuSel = sel; paintMenu() }
            }
            MotionEvent.ACTION_UP -> { val a = menuSel; closeMenu(); onMenuAction?.invoke(a, g) }
            MotionEvent.ACTION_CANCEL -> closeMenu()
        }
        return true
    }

    private fun closeMenu() { menuPoint = null; menuView.visibility = GONE }

    fun hasLocationPermission() =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** 현재 위치 표시를 켜고 처음 위치가 잡히면 그곳으로 이동. */
    fun enableMyLocation() {
        if (!hasLocationPermission()) return
        myLoc.enableMyLocation()
        if (!myLoc.isFollowLocationEnabled) {
            myLoc.runOnFirstFix { post { myLoc.myLocation?.let { map.controller.animateTo(it) } } }
        }
    }
    fun centerOnMe() {
        enableMyLocation()
        myLoc.myLocation?.let { map.controller.animateTo(it); map.controller.setZoom(17.0) }
    }

    /** 경로 선(폴리라인)을 그린다. 이미 있으면 교체. */
    fun setTrack(points: List<GeoPoint>, fit: Boolean = true) {
        track?.let { map.overlays.remove(it) }
        track = null
        if (points.size >= 2) {
            track = Polyline(map).also {
                it.setPoints(points)
                it.outlinePaint.color = trackColor
                it.outlinePaint.strokeWidth = 14f
                it.outlinePaint.strokeCap = android.graphics.Paint.Cap.ROUND
                map.overlays.add(it)
            }
            if (fit) {
                val box = BoundingBox.fromGeoPoints(points)
                map.post { runCatching { map.zoomToBoundingBox(box, true, 120) } }
            }
        }
        map.invalidate()
    }

    fun onResume() { map.onResume(); if (hasLocationPermission()) myLoc.enableMyLocation() }
    fun onPause() { map.onPause(); myLoc.disableMyLocation() }
    fun onDestroy() { map.onDetach() }
}
