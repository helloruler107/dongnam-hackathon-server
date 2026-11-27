package com.eudero.gano.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.*
import com.eudero.gano.run.RunService
import com.eudero.gano.run.RunState

/** 지도 아래 러닝 패널: 목표(거리/시간) + 구간 나누기 + 길게 한 줄 시작 버튼. 러닝 중에는 숫자가 보인다. */
class RunPanel(ctx: Context, private val needPermission: () -> Boolean) : LinearLayout(ctx) {
    private val d = resources.displayMetrics.density
    private var type = 0; private var value = 0.0; private var phases = true
    private val typeChips = ArrayList<TextView>(); private val valueRow = LinearLayout(ctx).apply { orientation = HORIZONTAL }
    private val live = TextView(ctx); private val goalBox = LinearLayout(ctx).apply { orientation = VERTICAL }
    private val phaseChip: TextView; private val button: Button
    private val listener: () -> Unit = { refresh() }

    private fun dp(v: Int) = (v * d).toInt()
    private fun chip(t: String, on: Boolean) = TextView(context).apply {
        text = t; textSize = 13f; gravity = Gravity.CENTER; setPadding(dp(14), dp(7), dp(14), dp(7)); typeface = com.eudero.gano.ui.Fonts.bold
        paint(this, on)
    }
    private fun paint(t: TextView, on: Boolean) {
        t.setTextColor(if (on) 0xFF0D0F13.toInt() else Color.WHITE)
        t.background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); if (on) setColor(0xFFB6FF1A.toInt()) else { setColor(0x33FFFFFF); } }
    }

    init {
        orientation = VERTICAL; setPadding(dp(14), dp(10), dp(14), dp(10)); layoutTransition = android.animation.LayoutTransition()
        background = GradientDrawable().apply { setColor(0xF014171C.toInt()); cornerRadii = floatArrayOf(dp(20).toFloat(), dp(20).toFloat(), dp(20).toFloat(), dp(20).toFloat(), 0f, 0f, 0f, 0f) }
        elevation = 12 * d
        live.apply { textSize = 22f; setTextColor(Color.WHITE); typeface = com.eudero.gano.ui.Fonts.bold; gravity = Gravity.CENTER; visibility = GONE }
        addView(live)
        val types = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        listOf("자유" to 0, "거리 목표" to 1, "시간 목표" to 2).forEachIndexed { i, (t, v) ->
            val c = chip(t, i == 0); typeChips.add(c)
            c.setOnClickListener { setType(v) }
            types.addView(c, LayoutParams(-2, -2).also { it.rightMargin = dp(8) })
        }
        phaseChip = chip("구간 나누기 ✓", true).also { it.setOnClickListener { _ -> phases = !phases; it.text = if (phases) "구간 나누기 ✓" else "구간 나누기"; paint(it, phases) } }
        types.addView(phaseChip)
        goalBox.addView(types); goalBox.addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(valueRow) }, LayoutParams(-1, -2).also { it.topMargin = dp(8) })
        addView(goalBox)
        button = Button(context).apply {
            text = "러닝 시작"; textSize = 17f; typeface = com.eudero.gano.ui.Fonts.bold; setTextColor(0xFF0D0F13.toInt())
            background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(0xFFB6FF1A.toInt()) }
            setOnClickListener { toggle() }
        }
        addView(button, LayoutParams(-1, dp(54)).also { it.topMargin = dp(10) })
        setType(0)
    }

    private fun setType(t: Int) {
        type = t; typeChips.forEachIndexed { i, c -> paint(c, i == t) }
        valueRow.removeAllViews()
        val opts: List<Pair<String, Double>> = when (t) {
            1 -> listOf("3 km" to 3000.0, "5 km" to 5000.0, "10 km" to 10000.0, "21 km" to 21097.0)
            2 -> listOf("20분" to 1200.0, "30분" to 1800.0, "45분" to 2700.0, "60분" to 3600.0)
            else -> emptyList()
        }
        value = opts.firstOrNull()?.second ?: 0.0
        val chips = opts.map { (l, v) -> chip(l, v == value).also { c -> c.tag = v } }
        chips.forEach { c -> c.setOnClickListener { value = c.tag as Double; chips.forEach { x -> paint(x, x.tag == value) } }; valueRow.addView(c, LayoutParams(-2, -2).also { it.rightMargin = dp(8) }) }
        valueRow.visibility = if (opts.isEmpty()) GONE else VISIBLE
        phaseChip.visibility = if (t == 0) GONE else VISIBLE
    }

    private fun toggle() {
        if (RunState.running) { RunService.stop(context); return }
        if (needPermission()) return
        RunService.start(context, type, value, phases)
    }

    fun refresh() {
        val run = RunState.running
        goalBox.visibility = if (run) GONE else VISIBLE
        live.visibility = if (run) VISIBLE else GONE
        button.text = if (run) "러닝 종료" else "러닝 시작"
        (button.background as GradientDrawable).setColor(if (run) 0xFFFF5252.toInt() else 0xFFB6FF1A.toInt())
        button.setTextColor(if (run) Color.WHITE else 0xFF0D0F13.toInt())
        if (run) {
            val remain = RunState.remainStr()
            live.text = "${RunState.phaseName()}\n${RunState.timeStr()}  ·  ${RunState.distStr()}" + if (remain.isNotEmpty()) "\n$remain" else ""
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); RunState.listen(listener); refresh() }
    override fun onDetachedFromWindow() { RunState.unlisten(listener); super.onDetachedFromWindow() }
}
