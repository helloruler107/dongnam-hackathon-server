package com.eudero.gano.ui

import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.fragment.app.Fragment
import com.eudero.gano.data.RunStore
import com.eudero.gano.data.SavedRun
import com.eudero.gano.run.RunService
import com.eudero.gano.run.RunState
import com.eudero.maplib.EudMapView
import org.osmdroid.util.GeoPoint
import java.text.SimpleDateFormat
import java.util.*

class RecordFragment : Fragment() {
    private lateinit var map: EudMapView
    private lateinit var stats: TextView
    private lateinit var btn: Button
    private lateinit var list: ListView
    private var runs: List<SavedRun> = emptyList()
    private var lastCount = -1
    private val listener: () -> Unit = { refresh() }

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        map = EudMapView(ctx)
        stats = TextView(ctx).apply { textSize = 18f; gravity = Gravity.CENTER; setPadding(0, (10 * d).toInt(), 0, (6 * d).toInt()) }
        btn = Button(ctx).apply { setBackgroundColor(0xFFB6FF1A.toInt()); setTextColor(0xFF0D0F13.toInt()); setOnClickListener { toggle() } }
        list = ListView(ctx)
        list.setOnItemClickListener { _, _, pos, _ ->
            val r = runs[pos]
            map.setTrack(r.pts.map { GeoPoint(it.lat, it.lon) })
            stats.text = "${fmt(r.startMs)}  ·  ${RunState.distStr(r.distanceM)}  ·  ${RunState.timeStr(r.durationSec)}  ·  ${RunState.paceStr(r.durationSec, r.distanceM)}/km"
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(map, LinearLayout.LayoutParams(-1, 0, 3f))
            addView(stats, LinearLayout.LayoutParams(-1, -2))
            addView(btn, LinearLayout.LayoutParams(-1, -2).also { it.setMargins((16 * d).toInt(), 0, (16 * d).toInt(), 0) })
            addView(list, LinearLayout.LayoutParams(-1, 0, 2f))
        }
    }

    private fun fmt(t: Long) = SimpleDateFormat("M/d HH:mm", Locale.KOREA).format(Date(t))

    private fun toggle() {
        val ctx = requireContext()
        if (RunState.running) { RunService.stop(ctx); return }
        if (!map.hasLocationPermission()) { Toast.makeText(ctx, "러닝을 기록하려면 위치 권한을 허용해줘", Toast.LENGTH_SHORT).show(); return }
        RunService.start(ctx)
    }

    private fun refresh() {
        if (!isAdded) return
        if (RunState.running) {
            btn.text = "러닝 종료"
            stats.text = "${RunState.timeStr()}   ${RunState.distStr()}   ${RunState.paceStr()}/km   ♥ ${RunState.hrStr()}"
            val n = RunState.points.size
            if (n != lastCount) { lastCount = n; map.setTrack(RunState.points.map { GeoPoint(it.lat, it.lon) }, fit = false) }
        } else {
            btn.text = "러닝 시작"
            if (lastCount != -1) { lastCount = -1; loadList() }
        }
    }

    private fun loadList() {
        runs = RunStore.list(requireContext())
        list.adapter = ArrayAdapter(requireContext(), android.R.layout.simple_list_item_1,
            runs.map { "${fmt(it.startMs)}   ${RunState.distStr(it.distanceM)}   ${RunState.timeStr(it.durationSec)}" })
        if (runs.isNotEmpty() && !RunState.running) {
            map.setTrack(runs[0].pts.map { GeoPoint(it.lat, it.lon) })
            stats.text = "최근 기록 · ${RunState.distStr(runs[0].distanceM)} · ${RunState.timeStr(runs[0].durationSec)}"
        } else if (runs.isEmpty()) stats.text = "아직 기록이 없어요. 첫 러닝을 시작해봐!"
    }

    override fun onResume() { super.onResume(); map.onResume(); RunState.listen(listener); loadList(); refresh() }
    override fun onPause() { RunState.unlisten(listener); map.onPause(); super.onPause() }
    override fun onDestroyView() { map.onDestroy(); super.onDestroyView() }
}
