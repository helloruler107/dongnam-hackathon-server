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
    private val chart = ProfileChart(ctx); private val stats = TextView(ctx); private val goalText = TextView(ctx)
    val runButton: Button = Button(ctx).apply {
        textSize = 17f; typeface = Fonts.bold; setTextColor(0xFF0D0F13.toInt())
        background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(0xFFB9FA03.toInt()) }
        setOnClickListener { onRun() }
    }
    private val runBtn: Button get() = runButton
    /** 접힌 상태에서 보이는 높이: 머리글~날짜·시간 슬라이더까지 */
    var collapsedOffset = 0f
    var hiddenOffset = 0f      // 맨 아래로 내렸을 때(손잡이만 보임): 지도를 자세히 볼 수 있다
    var onSnap: ((Float) -> Unit)? = null
    fun snapTo(state: Int) { val t = when (state) { 0 -> 0f; 1 -> collapsedOffset; else -> hiddenOffset }; animate().translationY(t).setDuration(260).start(); onSnap?.invoke(t) }
    fun demoPickDir(i: Int) { plan.dirs.getOrNull(i)?.let { pick(it) } }
    private var head: LinearLayout? = null
    fun collapsedVisiblePx(): Int = (head?.height ?: 0) + title.top - dp(10)
    private val handler = Handler(Looper.getMainLooper()); private var typing: Runnable? = null
    private val dirChips = ArrayList<TextView>()
    private val listener: () -> Unit = { refreshRun() }

    private fun chip(t: String) = TextView(context).apply { text = t; textSize = 13f; gravity = Gravity.CENTER; setPadding(dp(16), dp(8), dp(16), dp(8)) }
    private fun paint(t: TextView, on: Boolean) {
        t.setTextColor(if (on) 0xFF0D0F13.toInt() else Color.WHITE)
        t.background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(if (on) 0xFFB9FA03.toInt() else 0x33FFFFFF) }
    }

    init {
        orientation = VERTICAL
        background = android.graphics.drawable.LayerDrawable(arrayOf(Glass.bg(d, 22f, 0xF2, true), GridDrawable(d, 0x00000000, dp(22).toFloat(), false)))
        elevation = 16 * d; isClickable = true
        val head = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(22), dp(10), dp(4)) }
        this.head = head
        head.addView(LinearLayout(ctx).apply {
            orientation = VERTICAL
            addView(TextView(ctx).apply { text = "${plan.course.badge}  ${plan.course.name}"; textSize = 19f; setTextColor(Color.WHITE); typeface = Fonts.bold })
            addView(TextView(ctx).apply { text = "가장 가까운 합류길까지 약 ${plan.approachM}m"; textSize = 12.5f; setTextColor(0xFFB9FA03.toInt()) })
        }, LayoutParams(0, -2, 1f))
        head.addView(ImageView(ctx).apply { setImageResource(com.eudero.gano.R.drawable.ic_g_close); setPadding(dp(8), dp(8), dp(8), dp(8)); setOnClickListener { onClose() } }, LayoutParams(dp(48), dp(48)))
        addView(head)
        // 위로 끌어올리는 손잡이 + 머리글을 잡고 끌 수 있음
        val handle = View(ctx).apply { background = GradientDrawable().apply { cornerRadius = dp(3).toFloat(); setColor(0x66FFFFFF) } }
        addView(handle, LayoutParams(dp(44), dp(5)).also { it.topMargin = dp(8); it.gravity = Gravity.CENTER_HORIZONTAL })
        removeView(handle); addView(handle, 0, LayoutParams(dp(44), dp(5)).also { it.topMargin = dp(8); it.gravity = Gravity.CENTER_HORIZONTAL })
        var sy = 0f; var st = 0f
        val drag = OnTouchListener { _, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { sy = ev.rawY; st = translationY }
                android.view.MotionEvent.ACTION_MOVE -> translationY = (st + ev.rawY - sy).coerceIn(0f, hiddenOffset.coerceAtLeast(collapsedOffset))
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    val t = listOf(0f, collapsedOffset, hiddenOffset.coerceAtLeast(collapsedOffset)).minByOrNull { Math.abs(it - translationY) } ?: 0f
                    animate().translationY(t).setDuration(220).start(); onSnap?.invoke(t)
                }
            }
            true
        }
        head.setOnTouchListener(drag); handle.setOnTouchListener(drag)

        val scroll = ScrollView(ctx); val col = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(dp(18), dp(4), dp(18), dp(16)) }
        val dirRow = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (plan.dirs.size > 1) plan.dirs.forEach { dd -> val c = chip(dd.label); dirChips.add(c); c.setOnClickListener { pick(dd) }; dirRow.addView(c, LayoutParams(-2, -2).also { it.rightMargin = dp(8) }) }
        else dirRow.addView(TextView(ctx).apply { text = "방향 A"; textSize = 13f; setTextColor(0xFF9AA0A9.toInt()) })
        dirRow.addView(View(ctx), LayoutParams(0, 1, 1f))
        val setBtn = chip("달리기 설정"); paint(setBtn, false); setBtn.setOnClickListener { openSettings() }
        dirRow.addView(setBtn)
        col.addView(dirRow, LayoutParams(-1, -2).also { it.bottomMargin = dp(8) })
        goalText.apply { textSize = 13f; setTextColor(0xFFD5D9E0.toInt()); visibility = GONE; setPadding(0, 0, 0, dp(6)) }; col.addView(goalText)
        stats.apply { textSize = 14f; setTextColor(0xFFB9FA03.toInt()); setPadding(0, 0, 0, dp(6)) }; col.addView(stats)
        col.addView(chart, LayoutParams(-1, dp(110)))
        col.addView(View(ctx), LayoutParams(-1, dp(14)))

        // 날짜: 앞뒤 화살표 + 가운데 날짜만
        val dayRow = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun arrow(t: String, step: Int) = TextView(ctx).apply { text = t; textSize = 22f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(dp(18), dp(6), dp(18), dp(6)); setOnClickListener { dayIdx = (dayIdx + step).coerceIn(0, Weather.days.size - 1); updateWeather() } }
        dayRow.addView(arrow("‹", -1)); dayText.apply { textSize = 16f; setTextColor(Color.WHITE); gravity = Gravity.CENTER; typeface = Fonts.bold }
        dayRow.addView(dayText, LayoutParams(0, -2, 1f)); dayRow.addView(arrow("›", 1))
        col.addView(dayRow)
        // 시간: 06:00 ~ 24:00 직접 지정
        val hourRow = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, 0) }
        hourText.apply { textSize = 15f; setTextColor(0xFFB9FA03.toInt()); typeface = Fonts.bold; minWidth = dp(64) }
        hourRow.addView(hourText)
        hourRow.addView(SeekBar(ctx).apply {
            max = 18; progress = hour - 6; progressTintList = android.content.res.ColorStateList.valueOf(0xFFB9FA03.toInt()); thumbTintList = android.content.res.ColorStateList.valueOf(0xFFB9FA03.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) { hour = 6 + p; updateWeather() }
                override fun onStartTrackingTouch(s: SeekBar) {}; override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }, LayoutParams(0, -2, 1f))
        col.addView(hourRow)
        title.apply { textSize = 24f; setPadding(0, dp(14), 0, dp(2)) }
        sub.apply { textSize = 13f; setTextColor(0xFF9AA0A9.toInt()); setPadding(0, 0, 0, dp(10)) }
        body.apply { textSize = 15f; setTextColor(0xFFD5D9E0.toInt()); setLineSpacing(0f, 1.35f) }
        best.apply { textSize = 13f; setTextColor(0xFFB9FA03.toInt()); setPadding(0, dp(12), 0, 0) }
        col.addView(title); col.addView(sub); col.addView(body); col.addView(best)
        col.addView(TextView(ctx).apply { text = "AI 추천은 틀릴 수 있어요. 날씨와 공기 정보는 실제 예보를 불러오도록 바꿀 예정이에요."; textSize = 11.5f; setTextColor(0xFF6E737C.toInt()); setPadding(0, dp(14), 0, 0) })
        scroll.addView(col); addView(scroll, LayoutParams(-1, 0, 1f))

        pick(dir); refreshRun()
    }

    val currentDir: Dir get() = dir

    private fun pick(dd: Dir) {
        dir = dd; dirChips.forEachIndexed { i, c -> paint(c, plan.dirs[i] === dd) }
        chart.pts = dd.chart
        stats.text = "%.1f km  ·  오르막 +%dm  ·  횡단보도 %d개".format(dd.courseM / 1000.0, dd.ascentM, plan.crosswalks)
        onDir(dd); updateWeather()
    }

    /** 달리기 설정: 거리/시간 중 하나만 고르고, 다이얼(휠)로 값과 페이스를 정한다 */
    private fun openSettings() {
        val ctx = context
        var type = if (RunState.goalType == 2) 2 else if (RunState.goalType == 3) 3 else 1
        val box = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(dp(20), dp(18), dp(20), dp(8)) }
        box.addView(TextView(ctx).apply { text = "목표 설정"; textSize = 20f; setTextColor(Color.WHITE); typeface = Fonts.bold })
        val tabs = LinearLayout(ctx).apply { orientation = HORIZONTAL; setPadding(0, dp(12), 0, dp(10)) }
        val tDist = chip("거리"); val tTime = chip("시간"); val tDone = chip("완주")
        tabs.addView(tDist, LayoutParams(0, -2, 1f).also { it.rightMargin = dp(8) }); tabs.addView(tTime, LayoutParams(0, -2, 1f).also { it.rightMargin = dp(8) }); tabs.addView(tDone, LayoutParams(0, -2, 1f))
        box.addView(tabs)
        fun picker(vals: Array<String>, idx: Int) = NumberPicker(ctx).apply {
            minValue = 0; maxValue = vals.size - 1; displayedValues = vals; value = idx.coerceIn(0, vals.size - 1); wrapSelectorWheel = false
            descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        }
        val kms = Array(84) { "%.1f".format(1.0 + it * 0.5) }                          // 1.0 ~ 42.5 km
        val mins = Array(36) { "${(it + 1) * 5}" }                                     // 5 ~ 180 분
        val distIdx = ((RunState.goalValue / 1000.0 - 1.0) / 0.5).toInt().let { if (RunState.goalType == 1) it else 8 }
        val timeIdx = (RunState.goalValue / 60 / 5 - 1).toInt().let { if (RunState.goalType == 2) it else 5 }
        val pDist = picker(kms, distIdx); val pTime = picker(mins, timeIdx)
        val pm = picker(Array(7) { "${it + 3}" }, RunState.paceSecPerKm / 60 - 3); val ps = picker(Array(12) { "%02d".format(it * 5) }, (RunState.paceSecPerKm % 60) / 5)
        fun lab(t: String) = TextView(ctx).apply { text = t; textSize = 13f; setTextColor(0xFF9AA0A9.toInt()); gravity = Gravity.CENTER }
        val gLabel = lab("")
        val goalCol = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.CENTER; addView(gLabel); addView(pDist); addView(pTime) }
        box.addView(goalCol, LayoutParams(-1, -2))
        box.addView(TextView(ctx).apply { text = "페이스 설정"; textSize = 20f; setTextColor(Color.WHITE); typeface = Fonts.bold; setPadding(0, dp(14), 0, dp(4)) })
        box.addView(lab("1km를 달리는 속도").apply { gravity = Gravity.START })
        box.addView(LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER; addView(pm); addView(lab("분")); addView(ps); addView(lab("초")) })
        fun refresh() {
            paint(tDist, type == 1); paint(tTime, type == 2); paint(tDone, type == 3)
            pDist.visibility = if (type == 1) VISIBLE else GONE; pTime.visibility = if (type == 2) VISIBLE else GONE
            gLabel.text = if (type == 1) "목표 거리 (km)" else if (type == 2) "목표 시간 (분)" else "선택한 길의 끝까지 달려요\n종점 30m 안이면 자동 완료"
        }
        tDist.setOnClickListener { type = 1; refresh() }; tTime.setOnClickListener { type = 2; refresh() }; tDone.setOnClickListener { type = 3; refresh() }
        refresh()
        val dlg = android.app.AlertDialog.Builder(ctx).setView(box)
            .setPositiveButton("확인") { _, _ ->
                RunState.goalType = type
                RunState.goalValue = if (type == 1) (1.0 + pDist.value * 0.5) * 1000.0 else if (type == 2) (pTime.value + 1) * 5 * 60.0 else 0.0
                RunState.paceSecPerKm = (pm.value + 3) * 60 + ps.value * 5
                updateGoalText()
            }.setNegativeButton("취소", null).create()
        dlg.show(); Glass.dialog(dlg)
    }
    private fun goalSummary(): String = (if (RunState.goalType == 1) "목표 %.1f km".format(RunState.goalValue / 1000.0) else if (RunState.goalType == 2) "목표 %d분".format((RunState.goalValue / 60).toInt()) else if (RunState.goalType == 3) "목표 완주" else "") +
        (if (RunState.goalType != 0) "  ·  " else "") + "페이스 %d'%02d\"".format(RunState.paceSecPerKm / 60, RunState.paceSecPerKm % 60)
    private fun updateGoalText() { if (RunState.goalType != 0) { goalText.text = goalSummary(); goalText.visibility = VISIBLE } }

    private var lastKey = ""
    private fun updateWeather() {
        dayText.text = Weather.dayLabel(dayIdx); hourText.text = Weather.timeLabel(hour)
        val v = Weather.judge(dayIdx, hour)
        val col = when (v.label) { "좋은" -> 0xFFB9FA03.toInt(); "무난한" -> Color.WHITE; "별로인" -> 0xFFFFB74D.toInt(); else -> 0xFFFF5252.toInt() }
        val t = SpannableString(v.lead + v.word + ".")
        t.setSpan(StyleSpan(android.graphics.Typeface.BOLD), v.lead.length, v.lead.length + v.word.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        t.setSpan(ForegroundColorSpan(col), v.lead.length, v.lead.length + v.word.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        title.setTextColor(Color.WHITE); title.text = t
        sub.text = v.subtitle; best.text = v.best + "."
        // AI가 글자를 써 내려가는 느낌의 타자 효과
        val key = "$dayIdx-$hour"; if (key == lastKey) return; lastKey = key
        typing?.let { handler.removeCallbacks(it) }
        var n = 0; val full = v.body
        val r = object : Runnable { override fun run() { n = minOf(full.length, n + 2); body.text = full.substring(0, n); if (n < full.length) handler.postDelayed(this, 22) } }
        typing = r; body.text = ""; handler.post(r)
    }

    private fun refreshRun() {
        runBtn.text = if (RunState.running) "달리기 종료  ·  ${RunState.timeStr()}  ${RunState.distStr()}" else "달리기 시작"
        (runBtn.background as GradientDrawable).setColor(if (RunState.running) 0xFFFF5252.toInt() else 0xFFB9FA03.toInt())
        runBtn.setTextColor(if (RunState.running) Color.WHITE else 0xFF0D0F13.toInt())
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); RunState.listen(listener) }
    override fun onDetachedFromWindow() { RunState.unlisten(listener); typing?.let { handler.removeCallbacks(it) }; super.onDetachedFromWindow() }
}
