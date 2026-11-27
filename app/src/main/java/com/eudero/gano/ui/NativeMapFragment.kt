package com.eudero.gano.ui

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.fragment.app.Fragment
import com.eudero.gano.R
import com.eudero.gano.data.*
import com.eudero.maplib.EudMapView
import com.eudero.maplib.Pin
import com.eudero.maplib.Road
import org.osmdroid.util.GeoPoint
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

/** 러닝 지도: 해운대 산책길(형광 연두), 글/경고 핀, 원형 핑 휠, 내 위치 물방울 핀. */
class NativeMapFragment : Fragment() {
    private var map: EudMapView? = null
    private lateinit var status: TextView

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext(); val d = resources.displayMetrics.density
        val m = EudMapView(ctx); map = m
        m.map.controller.setCenter(GeoPoint(Areas.current.lat, Areas.current.lon)); m.map.controller.setZoom(15.5)
        m.setMeMarker(Avatar.bitmap(ctx))
        m.onMenuAction = { act, p ->
            val mode = if (act == EudMapView.MenuAction.WARN) "warn" else "person"
            startActivity(Intent(ctx, PostActivity::class.java).putExtra("lat", p.latitude).putExtra("lon", p.longitude)
                .putExtra("mode", mode).putExtra("autoPhoto", act == EudMapView.MenuAction.PHOTO))
        }
        m.roadOverlay.onRoadTap = { r, p -> showRoad(r, p) }
        m.pinOverlay.onPinTap = { pin -> (pin.payload as? Post)?.let { showPost(it) } }

        status = TextView(ctx).apply {
            textSize = 12f; setTextColor(Color.WHITE); setPadding((12 * d).toInt(), (6 * d).toInt(), (12 * d).toInt(), (6 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 20 * d; setColor(0xCC14171C.toInt()) }; text = "${Areas.current.label} · 불러오는 중…"
        }
        val refresh = ImageButton(ctx).apply {
            setImageResource(R.drawable.ic_refresh); setColorFilter(0xFF0D0F13.toInt()); scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding((11 * d).toInt(), (11 * d).toInt(), (11 * d).toInt(), (11 * d).toInt())
            background = GradientDrawable().apply { cornerRadius = 14 * d; setColor(EudMapView.LIME) }
            setOnClickListener { doRefresh(true) }
        }
        val root = FrameLayout(ctx)
        root.addView(m, FrameLayout.LayoutParams(-1, -1))
        root.addView(status, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).also { it.setMargins((12 * d).toInt(), (64 * d).toInt(), 0, 0) })
        root.addView(refresh, FrameLayout.LayoutParams((44 * d).toInt(), (44 * d).toInt(), Gravity.TOP or Gravity.END).also { it.setMargins(0, (58 * d).toInt(), (12 * d).toInt(), 0) })

        thread {
            val ok = Repo.loadCache(ctx)
            activity?.runOnUiThread { apply() }
            if (!ok) doRefresh(false)
        }
        return root
    }

    private fun doRefresh(manual: Boolean) {
        val ctx = context ?: return
        activity?.runOnUiThread { status.text = "${Areas.current.label} · 새 소식 불러오는 중…" }
        thread {
            val ok = Repo.refresh(ctx)
            activity?.runOnUiThread {
                apply()
                if (manual) Toast.makeText(ctx, if (ok) "새 소식을 불러왔어요" else "지금은 새 소식을 불러오지 못했어요", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun apply() {
        val m = map ?: return; val ctx = context ?: return
        m.roadOverlay.roads = Repo.roads
        val posts = Repo.allPosts(ctx)
        m.pinOverlay.pins = posts.map { Pin(it.id, it.lat, it.lon, it.warn, it) }
        m.map.invalidate()
        status.text = if (Repo.roads.isEmpty()) "${Areas.current.label} · 새로고침을 눌러줘" else "${Areas.current.label} · 산책길 ${Repo.roads.count { it.walk }}곳 · 이야기 ${posts.size}개"
    }

    private fun slopeText(s: Float) = when {
        s < 0 -> "정보 없음"
        s < 3 -> "평지 (%.1f%%)".format(s); s < 6 -> "완만해요 (%.1f%%)".format(s); s < 10 -> "오르막이에요 (%.1f%%)".format(s)
        else -> "꽤 가파라요 (%.1f%%)".format(s)
    }

    private fun showRoad(r: Road, p: GeoPoint) {
        val ctx = requireContext()
        val title = if (r.name.isEmpty()) (if (r.walk) "이름 없는 산책길" else "이름 없는 길") else r.name
        // 경사 정보는 산책길만 보여줌
        val base = (if (r.rawName.isNotEmpty() && r.rawName != r.name) "원래 이름: ${r.rawName}\n" else "") +
            (if (r.walk) "경사: ${slopeText(r.slope)}\n" else "")
        val b = AlertDialog.Builder(ctx).setTitle(title).setMessage(base + "\n주변 500m 살펴보는 중…")
            .setNegativeButton("닫기") { _, _ -> map?.roadOverlay?.selected = null; map?.map?.invalidate() }
        if (r.walk) b.setPositiveButton("이 산책길로 간다") { _, _ -> goTo(r) }
        if (map?.hasGuide == true) b.setNeutralButton("경로 지우기") { _, _ -> map?.clearGuide() }
        val dlg = b.show()
        thread {
            val res = Nearby.query(p.latitude, p.longitude)
            activity?.runOnUiThread {
                dlg.findViewById<TextView>(android.R.id.message)?.text = base + "\n주변 500m\n" +
                    "신호등: ${if (res.signals > 0) "있어요" else "없어요"}\n" +
                    "횡단보도: ${if (res.crossings > 0) "있어요" else "없어요"}"
            }
        }
    }

    private fun goTo(r: Road) {
        val m = map ?: return
        val me = m.myLocation
        if (me == null) { Toast.makeText(requireContext(), "내 위치를 찾는 중이에요. 잠시 뒤 다시 눌러줘", Toast.LENGTH_SHORT).show(); m.enableMyLocation(); return }
        thread {
            val target = Router.closestOn(r, me)
            val path = Router.route(Repo.roads, me, target)
            activity?.runOnUiThread { map?.setGuide(path); Toast.makeText(requireContext(), "가장 가까운 지점까지 안내할게", Toast.LENGTH_SHORT).show() }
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
                "\n" + SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(Date(p.created))
        })
        ImageLoader.load(ctx, p.img, iv)
        AlertDialog.Builder(ctx).setTitle(when (p.type) { "warn" -> "⚠ 경고"; "ask" -> "❓ 문의"; else -> "♥ 러너 이야기" }).setView(box).setPositiveButton("닫기", null).show()
    }

    override fun onResume() { super.onResume(); map?.onResume(); map?.setMeMarker(Avatar.bitmap(requireContext())); map?.enableMyLocation(); apply() }
    override fun onPause() { map?.onPause(); super.onPause() }
    override fun onDestroyView() { map?.onDestroy(); map = null; super.onDestroyView() }
}
