package com.eudero.gano.ui

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.fragment.app.Fragment
import com.eudero.gano.data.RouteIcon
import com.eudero.gano.data.RunStore
import com.eudero.gano.data.SavedRun
import com.eudero.gano.run.RunState
import java.text.SimpleDateFormat
import java.util.*

/** 기록: 왼쪽에는 내가 달린 길을 선으로 그린 아이콘, 오른쪽에는 날짜·거리·시간. */
class RecordFragment : Fragment() {
    private lateinit var list: ListView
    private lateinit var empty: TextView
    private var runs: List<SavedRun> = emptyList()
    private val d get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext()
        list = ListView(ctx).apply { divider = null; dividerHeight = 0; setPadding(dp(14), 0, dp(14), dp(12)); clipToPadding = false }
        empty = TextView(ctx).apply { text = "아직 기록이 없어요\n지도에서 첫 러닝을 시작해봐!"; textSize = 15f; gravity = Gravity.CENTER; setTextColor(0xFF8A8F98.toInt()) }
        return FrameLayout(ctx).apply {
            addView(TextView(ctx).apply { text = "내 러닝"; textSize = 24f; setTextColor(Color.WHITE); typeface = com.eudero.gano.ui.Fonts.bold; setPadding(dp(20), dp(64), 0, dp(12)) }, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
            addView(list, FrameLayout.LayoutParams(-1, -1).also { it.topMargin = dp(112) })
            addView(empty, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
    }

    override fun onResume() { super.onResume(); load() }
    override fun onHiddenChanged(hidden: Boolean) { if (!hidden) load() }

    private fun load() {
        val ctx = context ?: return
        runs = RunStore.list(ctx)
        empty.visibility = if (runs.isEmpty()) View.VISIBLE else View.GONE
        val fmt = SimpleDateFormat("M월 d일 (E) a h:mm", Locale.KOREA)
        list.setOnItemClickListener { _, _, pos, _ -> startActivity(android.content.Intent(ctx, RunDetailActivity::class.java).putExtra("id", runs[pos].id)) }
        list.adapter = object : BaseAdapter() {
            override fun getCount() = runs.size
            override fun getItem(p: Int) = runs[p]
            override fun getItemId(p: Int) = runs[p].id
            override fun getView(p: Int, v: View?, parent: ViewGroup): View {
                val r = runs[p]
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(12), dp(16), dp(12))
                    Glass.apply(this, 18f, 0xB0)
                }
                val f = RouteIcon.file(ctx, r.id)
                val bmp = if (f.exists()) BitmapFactory.decodeFile(f.path) else RouteIcon.render(r)
                row.addView(ImageView(ctx).apply { setImageBitmap(bmp); scaleType = ImageView.ScaleType.FIT_CENTER }, LinearLayout.LayoutParams(dp(84), dp(84)))
                val info = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), 0, 0, 0) }
                if (r.title.isNotEmpty()) info.addView(TextView(ctx).apply { text = r.title; textSize = 14f; setTextColor(Color.WHITE); typeface = Fonts.bold })
                info.addView(TextView(ctx).apply { text = fmt.format(Date(r.startMs)); textSize = 13f; setTextColor(0xFF9AA0A9.toInt()) })
                info.addView(TextView(ctx).apply { text = RunState.distStr(r.distanceM); textSize = 26f; setTextColor(0xFFB6FF1A.toInt()); typeface = com.eudero.gano.ui.Fonts.bold })
                info.addView(TextView(ctx).apply { text = RunState.timeStr(r.durationSec); textSize = 16f; setTextColor(Color.WHITE) })
                row.addView(info)
                return FrameLayout(ctx).apply { setPadding(0, dp(5), 0, dp(5)); addView(row) }
            }
        }
    }
}
