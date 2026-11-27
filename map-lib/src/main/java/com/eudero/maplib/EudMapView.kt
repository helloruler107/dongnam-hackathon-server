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
import org.osmdroid.views.overlay.Marker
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
    private val plus: TextView
    private val recenter: TextView
    private var track: Polyline? = null
    private var pressMarker: Marker? = null
    private var pressPoint: GeoPoint? = null

    /** + 버튼을 눌렀을 때 (꾹 누른 지점의 좌표). */
    var onAddRequested: ((GeoPoint) -> Unit)? = null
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
                showPlus(GeoPoint(p.latitude, p.longitude))
                return true
            }
            override fun onSingleTapConfirmed(e: MotionEvent, mv: MapView): Boolean { hidePlus(); return false }
        })
        myLoc = MyLocationNewOverlay(GpsMyLocationProvider(ctx), map)
        map.overlays.add(myLoc)
        map.addMapListener(object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean { if (pressPoint != null) reposition(); return false }
            override fun onZoom(event: ZoomEvent?): Boolean { if (pressPoint != null) reposition(); return false }
        })
        addView(map, LayoutParams(-1, -1))

        plus = TextView(ctx).apply {
            text = "+"; textSize = 30f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            background = circle(Color.parseColor("#FF5A1F")); elevation = dp(6f); visibility = GONE
            setOnClickListener { pressPoint?.let { p -> onAddRequested?.invoke(p) }; hidePlus() }
        }
        addView(plus, LayoutParams(dp(56f).toInt(), dp(56f).toInt()))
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

    private fun showPlus(p: GeoPoint) {
        hidePlus()
        pressPoint = p
        pressMarker = Marker(map).also { it.position = p; it.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM); map.overlays.add(it) }
        map.invalidate()
        reposition()
        plus.visibility = VISIBLE
        plus.removeCallbacks(hideRunnable); plus.postDelayed(hideRunnable, 5000)
    }
    private val hideRunnable = Runnable { hidePlus() }

    private fun reposition() {
        val p = pressPoint ?: return
        val pt = map.projection.toPixels(p, Point())
        plus.translationX = pt.x - dp(28f)
        plus.translationY = pt.y - dp(56f) - dp(40f)
    }

    fun hidePlus() {
        plus.visibility = GONE
        pressPoint = null
        pressMarker?.let { map.overlays.remove(it) }
        pressMarker = null
        map.invalidate()
    }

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
