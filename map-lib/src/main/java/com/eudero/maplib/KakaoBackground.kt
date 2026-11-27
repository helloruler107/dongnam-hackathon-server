package com.eudero.maplib

import android.content.Context
import android.util.Log
import android.widget.FrameLayout
import com.kakao.vectormap.KakaoMap
import com.kakao.vectormap.KakaoMapReadyCallback
import com.kakao.vectormap.KakaoMapSdk
import com.kakao.vectormap.LatLng
import com.kakao.vectormap.MapLifeCycleCallback
import com.kakao.vectormap.MapView
import com.kakao.vectormap.GestureType
import com.kakao.vectormap.camera.CameraPosition
import com.kakao.vectormap.camera.CameraUpdateFactory

/** 카카오맵 배경. 제스처는 위의 지도 층이 맡고, 카메라만 매 프레임 따라가게 한다. */
class KakaoBackground(ctx: Context, key: String) : FrameLayout(ctx) {
    private val view: MapView
    private var kmap: KakaoMap? = null
    private var h0 = 0.0
    var onState: ((String) -> Unit)? = null
    init {
        runCatching { KakaoMapSdk.init(ctx.applicationContext, key) }
        view = MapView(ctx); addView(view, LayoutParams(-1, -1))
        view.start(object : MapLifeCycleCallback() {
            override fun onMapDestroy() {}
            override fun onMapError(e: Exception) { Log.e("KakaoBg", "map error", e); onState?.invoke("error:" + e.message) }
        }, object : KakaoMapReadyCallback() {
            override fun onMapReady(m: KakaoMap) {
                kmap = m
                post { fixZ(view) }
                for (g in GestureType.values()) runCatching { m.setGestureEnable(g, false) }
                Log.i("KakaoBg", "ready cam=" + m.cameraPosition)
                onState?.invoke("ready")
            }
        })
    }
    private fun fixZ(v: android.view.View) {
        if (v is android.view.SurfaceView) { v.setZOrderOnTop(false); v.setZOrderMediaOverlay(false); Log.i("KakaoBg", "surface z fixed " + v.javaClass.simpleName) }
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) fixZ(v.getChildAt(i))
    }
    private var last = ""
    /** osmZoom: osmdroid 줌(소수 가능), bearing: 지도 회전(도). */
    fun setCamera(lat: Double, lon: Double, osmZoom: Double, bearing: Double) {
        val m = kmap ?: return
        val key = "$lat,$lon,$osmZoom,$bearing"; if (key == last) return; last = key
        val level = Math.round(osmZoom).toInt().coerceIn(0, 21)
        val pos = CameraPosition.from(lat, lon, level, 0.0, Math.toRadians(bearing), 0.0)
        runCatching { m.moveCamera(CameraUpdateFactory.newCameraPosition(pos)) }
    }
    fun onResume() { view.resume() }
    fun onPause() { view.pause() }
    fun onDestroy() { runCatching { view.finish() } }
}
