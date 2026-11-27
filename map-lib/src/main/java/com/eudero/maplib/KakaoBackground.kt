package com.eudero.maplib

import android.content.Context
import android.util.Log
import android.view.MotionEvent
import android.widget.FrameLayout
import com.kakao.vectormap.GestureType
import com.kakao.vectormap.KakaoMap
import com.kakao.vectormap.KakaoMapReadyCallback
import com.kakao.vectormap.KakaoMapSdk
import com.kakao.vectormap.MapLifeCycleCallback
import com.kakao.vectormap.MapView
import com.kakao.vectormap.camera.CameraPosition
import com.kakao.vectormap.camera.CameraUpdateFactory
import kotlin.math.*

/**
 * 카카오맵 배경. 손가락 제스처는 카카오 지도가 직접 받고(EudMapView가 터치를 그대로 전달),
 * 위에 겹친 길·핀 층(osmdroid)은 매 프레임 카카오 지도의 실제 카메라를 읽어 그대로 따라간다.
 * 코드로 움직일 때(내 위치로, 길 전체 보기 등)는 반대로 층의 카메라를 카카오 지도에 보낸다.
 */
class KakaoBackground(ctx: Context, key: String) : FrameLayout(ctx) {
    private val view: MapView
    private var kmap: KakaoMap? = null
    /** 카카오 지도가 손가락으로 움직이는 중(관성 포함)이면 true. */
    @Volatile var driven = false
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
                m.setGestureEnable(GestureType.Tilt, false)
                m.setOnCameraMoveStartListener { _, g -> if (g != GestureType.Unknown) driven = true }
                m.setOnCameraMoveEndListener { _, _, _ -> driven = false }
                onState?.invoke("ready")
            }
        })
    }
    val ready get() = kmap != null
    val kakaoMap: KakaoMap? get() = kmap
    val zoomLevel: Int get() = kmap?.zoomLevel ?: 15

    /** 카카오 지도의 실제 화면 상태: [중심 위도, 중심 경도, 미터/픽셀, 위쪽 방위(도)]. */
    fun read(): DoubleArray? {
        val m = kmap ?: return null; val w = width; val h = height; if (w == 0 || h == 0) return null
        val c = runCatching { m.fromScreenPoint(w / 2, h / 2) }.getOrNull() ?: return null
        val l = runCatching { m.fromScreenPoint(0, h / 2) }.getOrNull() ?: return null
        val r = runCatching { m.fromScreenPoint(w, h / 2) }.getOrNull() ?: return null
        val k = 111320.0; val cosL = cos(Math.toRadians(c.latitude))
        val dx = (r.longitude - l.longitude) * k * cosL; val dy = (r.latitude - l.latitude) * k
        val mpp = hypot(dx, dy) / w
        val rightBearing = Math.toDegrees(atan2(dx, dy))      // 화면 오른쪽이 가리키는 방위
        return doubleArrayOf(c.latitude, c.longitude, mpp, rightBearing - 90.0)
    }

    private var lastKey = ""
    /** 층 → 카카오: 코드로 카메라를 옮길 때. 줌은 가장 가까운 단계로 맞춘다. */
    /** 카카오 단계 L은 층 줌 L+levelOffset 과 같은 크기(기기 화면 배율에 따라 달라질 수 있어 실제로 읽어 보정). */
    var levelOffset = 1.0
    var pushedLevel = -1
    fun push(lat: Double, lon: Double, osmZoom: Double, upBearing: Double) {
        val m = kmap ?: return
        val key = "%.7f,%.7f,%.2f,%.1f".format(lat, lon, osmZoom, upBearing); if (key == lastKey) return; lastKey = key
        val level = (osmZoom - levelOffset).roundToInt().coerceIn(0, 21); pushedLevel = level
        val pos = CameraPosition.from(lat, lon, level, 0.0, Math.toRadians(-upBearing), 0.0)
        runCatching { m.moveCamera(CameraUpdateFactory.newCameraPosition(pos)) }
    }
    fun resetPush() { lastKey = "" }

    fun forwardTouch(ev: MotionEvent) { view.dispatchTouchEvent(ev) }
    fun onResume() { view.resume() }
    fun onPause() { view.pause() }
    fun onDestroy() { runCatching { view.finish() } }
}
