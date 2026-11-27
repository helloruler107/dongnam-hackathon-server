package com.eudero.gano.ui

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.fragment.app.Fragment
import com.eudero.gano.data.ImageLoader
import com.eudero.gano.data.Nearby
import com.eudero.gano.data.Post
import com.eudero.gano.data.Repo
import com.eudero.maplib.EudMapView
import com.eudero.maplib.Pin
import com.eudero.maplib.Road
import org.osmdroid.util.GeoPoint
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class MapFragment : Fragment() {
    private var map: EudMapView? = null
    private lateinit var status: TextView

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext(); val d = resources.displayMetrics.density
        val m = EudMapView(ctx); map = m
        m.map.controller.setCenter(GeoPoint(35.1631, 129.1636)); m.map.controller.setZoom(15.5)
        m.onMenuAction = { act, p ->
            val mode = if (act == EudMapView.MenuAction.WARN) "warn" else "person"
            startActivity(Intent(ctx, PostActivity::class.java).putExtra("lat", p.latitude).putExtra("lon", p.longitude)
                .putExtra("mode", mode).putExtra("autoPhoto", act == EudMapView.MenuAction.PHOTO))
        }
        m.roadOverlay.onRoadTap = { r, p -> showRoad(r, p) }
        m.pinOverlay.onPinTap = { pin -> (pin.payload as? Post)?.let { showPost(it) } }

        status = TextView(ctx).apply {
            textSize = 12f; setTextColor(Color.WHITE); setPadding((10 * d).toInt(), (5 * d).toInt(), (10 * d).toInt(), (5 * d).toInt())
            setBackgroundColor(Color.parseColor("#99000000")); text = "해운대구 · 불러오는 중…"
        }
        val refresh = Button(ctx).apply { text = "⟳ 새로고침"; setOnClickListener { doRefresh(true) } }
        val root = FrameLayout(ctx)
        root.addView(m, FrameLayout.LayoutParams(-1, -1))
        root.addView(status, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).also { it.setMargins((8 * d).toInt(), (40 * d).toInt(), 0, 0) })
        root.addView(refresh, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).also { it.setMargins(0, (34 * d).toInt(), (8 * d).toInt(), 0) })

        thread {
            val ok = Repo.loadCache(ctx)
            activity?.runOnUiThread { apply() }
            if (!ok) doRefresh(false)
        }
        return root
    }

    private fun doRefresh(manual: Boolean) {
        val ctx = context ?: return
        activity?.runOnUiThread { status.text = "해운대구 · 서버에서 불러오는 중…" }
        thread {
            val ok = Repo.refresh(ctx)
            activity?.runOnUiThread {
                apply()
                if (manual) Toast.makeText(ctx, if (ok) "새로 불러왔어요" else "서버 연결 실패 (저장된 데이터 사용)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun apply() {
        val m = map ?: return; val ctx = context ?: return
        m.roadOverlay.roads = Repo.roads
        val posts = Repo.allPosts(ctx)
        m.pinOverlay.pins = posts.map { Pin(it.id, it.lat, it.lon, it.warn, it) }
        m.map.invalidate()
        val t = if (Repo.fetchedAt > 0) SimpleDateFormat("HH:mm", Locale.KOREA).format(Date(Repo.fetchedAt)) else "-"
        status.text = if (Repo.roads.isEmpty()) "해운대구 · 데이터 없음 (⟳ 눌러줘)" else "해운대구 · 길 ${Repo.roads.size} · 글 ${posts.size} · ${t} 갱신 (3시간 캐시)"
    }

    private fun slopeText(s: Float) = when {
        s < 0 -> "정보 없음"
        s < 3 -> "%.1f%% 평지".format(s); s < 6 -> "%.1f%% 완만".format(s); s < 10 -> "%.1f%% 오르막".format(s)
        else -> "%.1f%% 가파름 ⚠".format(s)
    }

    private fun showRoad(r: Road, p: GeoPoint) {
        val ctx = requireContext()
        val title = if (r.name.isEmpty()) "이름 없는 길" else r.name
        val base = (if (r.rawName.isNotEmpty() && r.rawName != r.name) "본래 이름: ${r.rawName}\n" else "") +
            "종류: ${r.hw}  (${r.region.label})\n경사: ${slopeText(r.slope)}\n"
        val dlg = AlertDialog.Builder(ctx).setTitle(title).setMessage(base + "\n주변 500m 확인 중…")
            .setPositiveButton("닫기") { _, _ -> map?.roadOverlay?.selected = null; map?.map?.invalidate() }.show()
        thread {
            val res = Nearby.query(p.latitude, p.longitude)
            activity?.runOnUiThread {
                dlg.findViewById<TextView>(android.R.id.message)?.text = base + "\n주변 500m\n" +
                    "신호등: ${if (res.signals > 0) "있음 (${res.signals})" else "없음"}\n" +
                    "횡단보도: ${if (res.crossings > 0) "있음 (${res.crossings})" else "없음"}\n" +
                    if (res.live) "(OSM 실시간 조회)" else "(저장된 DB 기준)"
            }
        }
    }

    private fun showPost(p: Post) {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 8) }
        val iv = ImageView(ctx).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }
        box.addView(iv, LinearLayout.LayoutParams(-1, -2))
        box.addView(TextView(ctx).apply {
            textSize = 15f; setPadding(0, 16, 0, 0)
            text = p.text + "\n\n" + p.author + (if (p.road.isNotEmpty()) " · ${p.road}" else "") +
                "\n" + SimpleDateFormat("M/d HH:mm", Locale.KOREA).format(Date(p.created)) + if (p.local) "  · 동기화 대기" else ""
        })
        ImageLoader.load(ctx, p.img, iv)
        AlertDialog.Builder(ctx).setTitle(when (p.type) { "warn" -> "⚠ 경고"; "ask" -> "❓ 문의"; else -> "♥ 러너 글" }).setView(box).setPositiveButton("닫기", null).show()
    }

    override fun onResume() { super.onResume(); map?.onResume(); map?.enableMyLocation(); apply() }
    override fun onPause() { map?.onPause(); super.onPause() }
    override fun onHiddenChanged(hidden: Boolean) { if (!hidden) { map?.enableMyLocation(); apply() } }
    override fun onDestroyView() { map?.onDestroy(); map = null; super.onDestroyView() }
}
