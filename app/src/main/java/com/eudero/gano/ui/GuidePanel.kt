package com.eudero.gano.ui

import android.content.Context
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RectShape
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.widget.*
import com.eudero.gano.data.Dir
import com.eudero.gano.data.Plan
import com.eudero.gano.data.Weather
import com.eudero.gano.run.RunState

/** 길 안내 창(아래 창만 보임): 방향 A/B, 이 길의 정보, 선형 경사 그래프, 날씨 안내, 달리기 시작. */
class GuidePanel(ctx: Context, private val plan: Plan, private val onClose: () -> Unit, private val onDir: (Dir) -> Unit, private val onRun: () -> Unit) : LinearLayout(ctx) {
    private val d = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private var dayIdx = 1; private var hour = 22
    private var dir: Dir = plan.dirs[0]
    private val title = TextView(ctx); private val sub = TextView(ctx); private val body = TextView(ctx); private val best = TextView(ctx)
    private val dayText = TextView(ctx); private val hourText = TextView(ctx)
    private val chart = ProfileChart(ctx); private val stats = TextView(ctx); private val runBtn: Button
    private val handler = Handler(Looper.getMainLooper()); private var typing: Runnable? = null
    private val dirChips = ArrayList<TextView>()
    private val listener: () -> Unit = { refreshRun() }

    private fun chip(t: String) = TextView(context).apply { text = t; textSize = 13f; gravity = Gravity.CENTER; setPadding(dp(16), dp(8), dp(16), dp(8)) }
    private fun paint(t: TextView, on: Boolean) {
        t.setTextColor(if (on) 0xFF0D0F13.toInt() else Color.WHITE)
        t.background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(if (on) 0xFFB6FF1A.toInt() else 0x33FFFFFF) }
    }

    init {
        orientation = VERTICAL
        background = android.graphics.drawable.LayerDrawable(arrayOf(Glass.bg(d, 22f, 0xF2, true), GridDrawable(d, 0x00000000, dp(22).toFloat(), false)))
        elevation = 16 * d; isClickable = true
        val head = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(14), dp(10), dp(4)) }
        head.addView(LinearLayout(ctx).apply {
            orientation = VERTICAL
            addView(TextView(ctx).apply { text = "${plan.course.badge}  ${plan.course.name}"; textSize = 19f; setTextColor(Color.WHITE); typeface = Fonts.bold })
            addView(TextView(ctx).apply { text = "가장 가까운 합류길까지 약 ${plan.approachM}m"; textSize = 12.5f; setTextColor(0xFFB6FF1A.toInt()) })
        }, LayoutParams(0, -2, 1f))
        head.addView(TextView(ctx).apply { text = "✕"; textSize = 20f; setTextColor(Color.WHITE); setPadding(dp(14), dp(8), dp(14), dp(8)); setOnClickListener { onClose() } })
        addView(head)

        val scroll = ScrollView(ctx); val col = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(dp(18), dp(4), dp(18), dp(16)) }
        if (plan.dirs.size > 1) {
            val row = LinearLayout(ctx).apply { orientation = HORIZONTAL }
            plan.dirs.forEach { dd -> val c = chip(dd.label); dirChips.add(c); c.setOnClickListener { pick(dd) }; row.addView(c, LayoutParams(-2, -2).also { it.rightMargin = dp(8) }) }
            col.addView(row, LayoutParams(-2, -2).also { it.bottomMargin = dp(8) })
        } else col.addView(TextView(ctx).apply { text = "방향 A"; textSize = 12f; setTextColor(0xFF9AA0A9.toInt()); setPadding(0, 0, 0, dp(6)) })
        stats.apply { textSize = 14f; setTextColor(0xFFB6FF1A.toInt()); setPadding(0, 0, 0, dp(6)) }; col.addView(stats)
        col.addView(chart, LayoutParams(-1, dp(130)))
        col.addView(LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(16))
            addView(TextView(ctx).apply { text = "평지"; textSize = 11f; setTextColor(0xFF2979FF.toInt()) })
            addView(View(ctx).apply { background = ShapeDrawable(RectShape()).apply { shaderFactory = object : ShapeDrawable.ShaderFactory() { override fun resize(w: Int, h: Int) = LinearGradient(0f, 0f, w.toFloat(), 0f, 0xFF2979FF.toInt(), 0xFFFF1744.toInt(), Shader.TileMode.CLAMP) } } }, LayoutParams(0, dp(6), 1f).also { it.setMargins(dp(8), 0, dp(8), 0) })
            addView(TextView(ctx).apply { text = "가파름"; textSize = 11f; setTextColor(0xFFFF1744.toInt()) })
        })

        // 날짜: 앞뒤 화살표 + 가운데 날짜만
        val dayRow = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun arrow(t: String, step: Int) = TextView(ctx).apply { text = t; textSize = 22f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(dp(18), dp(6), dp(18), dp(6)); setOnClickListener { dayIdx = (dayIdx + step).coerceIn(0, Weather.days.size - 1); updateWeather() } }
        dayRow.addView(arrow("‹", -1)); dayText.apply { textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; typeface = Fonts.bold }
        dayRow.addView(dayText, LayoutParams(0, -2, 1f)); dayRow.addView(arrow("›", 1))
        col.addView(dayRow)
        // 시간: 06:00 ~ 24:00 직접 지정
        val hourRow = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, 0) }
        hourText.apply { textSize = 15f; setTextColor(0xFFB6FF1A.toInt()); typeface = Fonts.bold; minWidth = dp(64) }
        hourRow.addView(hourText)
        hourRow.addView(SeekBar(ctx).apply {
            max = 18; progress = hour - 6; progressTintList = android.content.res.ColorStateList.valueOf(0xFFB6FF1A.toInt()); thumbTintList = android.content.res.ColorStateList.valueOf(0xFFB6FF1A.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) { hour = 6 + p; updateWeather() }
                override fun onStartTrackingTouch(s: SeekBar) {}; override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }, LayoutParams(0, -2, 1f))
        col.addView(hourRow)
        title.apply { textSize = 24f; setPadding(0, dp(14), 0, dp(2)) }
        sub.apply { textSize = 13f; setTextColor(0xFF9AA0A9.toInt()); setPadding(0, 0, 0, dp(10)) }
        body.apply { textSize = 15f; setTextColor(0xFFD5D9E0.toInt()); setLineSpacing(0f, 1.35f) }
        best.apply { textSize = 13f; setTextColor(0xFFB6FF1A.toInt()); setPadding(0, dp(12), 0, 0) }
        col.addView(title); col.addView(sub); col.addView(body); col.addView(best)
        col.addView(TextView(ctx).apply { text = "AI 추천은 틀릴 수 있어요. 날씨와 공기 정보는 실제 예보를 불러오도록 바꿀 예정이에요."; textSize = 11.5f; setTextColor(0xFF6E737C.toInt()); setPadding(0, dp(14), 0, 0) })
        scroll.addView(col); addView(scroll, LayoutParams(-1, 0, 1f))

        runBtn = Button(ctx).apply {
            textSize = 17f; typeface = Fonts.bold; setTextColor(0xFF0D0F13.toInt())
            background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(0xFFB6FF1A.toInt()) }
            setOnClickListener { onRun() }
        }
        addView(runBtn, LayoutParams(-1, dp(54)).also { it.setMargins(dp(14), dp(6), dp(14), dp(12)) })
        pick(dir); refreshRun()
    }

    val currentDir: Dir get() = dir

    private fun pick(dd: Dir) {
        dir = dd; dirChips.forEachIndexed { i, c -> paint(c, plan.dirs[i] === dd) }
        chart.pts = dd.chart
        stats.text = "%.1f km  ·  오르막 +%dm  ·  신호등 %d  ·  횡단보도 %d".format(dd.courseM / 1000.0, dd.ascentM, plan.signals, plan.crosswalks)
        onDir(dd); updateWeather()
    }

    private var lastKey = ""
    private fun updateWeather() {
        dayText.text = Weather.dayLabel(dayIdx); hourText.text = Weather.timeLabel(hour)
        val v = Weather.judge(dayIdx, hour)
        val col = when (v.label) { "좋은" -> 0xFFB6FF1A.toInt(); "무난한" -> Color.WHITE; "별로인" -> 0xFFFFB74D.toInt(); else -> 0xFFFF5252.toInt() }
        val t = SpannableString(v.lead + v.word + ".")
        t.setSpan(StyleSpan(android.graphics.Typeface.BOLD), v.lead.length, v.lead.length + v.word.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        t.setSpan(ForegroundColorSpan(col), v.lead.length, v.lead.length + v.word.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        title.setTextColor(Color.WHITE); title.text = t
        sub.text = v.subtitle; best.text = "러닝 점수 ${v.score}점 · ${v.best}"
        // AI가 글자를 써 내려가는 느낌의 타자 효과
        val key = "$dayIdx-$hour"; if (key == lastKey) return; lastKey = key
        typing?.let { handler.removeCallbacks(it) }
        var n = 0; val full = v.body
        val r = object : Runnable { override fun run() { n = minOf(full.length, n + 2); body.text = full.substring(0, n); if (n < full.length) handler.postDelayed(this, 22) } }
        typing = r; body.text = ""; handler.post(r)
    }

    private fun refreshRun() {
        runBtn.text = if (RunState.running) "달리기 종료  ·  ${RunState.timeStr()}  ${RunState.distStr()}" else "달리기 시작"
        (runBtn.background as GradientDrawable).setColor(if (RunState.running) 0xFFFF5252.toInt() else 0xFFB6FF1A.toInt())
        runBtn.setTextColor(if (RunState.running) Color.WHITE else 0xFF0D0F13.toInt())
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); RunState.listen(listener) }
    override fun onDetachedFromWindow() { RunState.unlisten(listener); typing?.let { handler.removeCallbacks(it) }; super.onDetachedFromWindow() }
}
