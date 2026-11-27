package com.eudero.gano.ui

import android.content.Context
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ShapeDrawable
import android.graphics.drawable.shapes.RectShape
import android.view.Gravity
import android.view.View
import android.widget.*
import com.eudero.gano.data.Profiles
import com.eudero.gano.data.Weather
import com.eudero.maplib.Course

/** 길 안내 창: 위는 지도, 아래는 이 창만. 일자로 편 경사 그래프 + 날씨 안내. */
class GuidePanel(ctx: Context, course: Course, approachM: Int, private val onClose: () -> Unit) : LinearLayout(ctx) {
    private val d = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private var dayIdx = 1; private var hourIdx = Weather.HOURS.indexOf(22).coerceAtLeast(0)
    private val sentence = TextView(ctx); private val sub = TextView(ctx); private val body = TextView(ctx); private val best = TextView(ctx)
    private val dayChips = ArrayList<TextView>(); private val hourChips = ArrayList<TextView>()

    private fun chip(t: String) = TextView(context).apply { text = t; textSize = 12.5f; gravity = Gravity.CENTER; setPadding(dp(12), dp(7), dp(12), dp(7)) }
    private fun paint(t: TextView, on: Boolean) {
        t.setTextColor(if (on) 0xFF0D0F13.toInt() else Color.WHITE)
        t.background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(if (on) 0xFFB6FF1A.toInt() else 0x33FFFFFF) }
    }

    init {
        orientation = VERTICAL
        background = GridDrawable(d, 0xFF14171C.toInt(), dp(22).toFloat())
        elevation = 16 * d; isClickable = true
        val head = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), dp(14), dp(10), dp(4)) }
        head.addView(LinearLayout(ctx).apply {
            orientation = VERTICAL
            addView(TextView(ctx).apply { text = "${course.badge}  ${course.name}"; textSize = 19f; setTextColor(Color.WHITE); typeface = com.eudero.gano.ui.Fonts.bold })
            addView(TextView(ctx).apply { text = "코스까지 약 ${approachM}m · 안내 중"; textSize = 12.5f; setTextColor(0xFFB6FF1A.toInt()) })
        }, LayoutParams(0, -2, 1f))
        head.addView(TextView(ctx).apply { text = "✕"; textSize = 20f; setTextColor(Color.WHITE); setPadding(dp(14), dp(8), dp(14), dp(8)); setOnClickListener { onClose() } })
        addView(head)

        val scroll = ScrollView(ctx); val col = LinearLayout(ctx).apply { orientation = VERTICAL; setPadding(dp(18), dp(4), dp(18), dp(20)) }
        // 일자로 편 경사 그래프
        col.addView(TextView(ctx).apply { text = "길을 일자로 펴면"; textSize = 13f; setTextColor(0xFF9AA0A9.toInt()) })
        val prof = Profiles.get(ctx, course.code)
        val chart = ProfileChart(ctx).apply { pts = prof }
        col.addView(chart, LayoutParams(-1, dp(120)).also { it.topMargin = dp(4) })
        val up = prof.zipWithNext().sumOf { (a, b) -> maxOf(0f, b.second - a.second).toDouble() }.toInt()
        col.addView(LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(14))
            addView(TextView(ctx).apply { text = "평지"; textSize = 11f; setTextColor(0xFF2979FF.toInt()) })
            addView(View(ctx).apply { background = ShapeDrawable(RectShape()).apply { shaderFactory = object : ShapeDrawable.ShaderFactory() { override fun resize(w: Int, h: Int) = LinearGradient(0f, 0f, w.toFloat(), 0f, 0xFF2979FF.toInt(), 0xFFFF1744.toInt(), Shader.TileMode.CLAMP) } } }, LayoutParams(0, dp(6), 1f).also { it.setMargins(dp(8), 0, dp(8), 0) })
            addView(TextView(ctx).apply { text = "가파름"; textSize = 11f; setTextColor(0xFFFF1744.toInt()) })
            addView(TextView(ctx).apply { text = if (prof.isNotEmpty()) "   오르막 합계 +${up}m" else ""; textSize = 12f; setTextColor(Color.WHITE) })
        })

        // 날씨 안내
        col.addView(TextView(ctx).apply { text = "러닝 날씨"; textSize = 16f; setTextColor(Color.WHITE); typeface = com.eudero.gano.ui.Fonts.bold })
        val dayRow = LinearLayout(ctx).apply { orientation = HORIZONTAL }
        Weather.days.indices.forEach { i ->
            val c = chip(Weather.dayLabel(i)); dayChips.add(c); c.setOnClickListener { dayIdx = i; update() }
            dayRow.addView(c, LayoutParams(-2, -2).also { it.rightMargin = dp(6) })
        }
        col.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(dayRow) }, LayoutParams(-1, -2).also { it.topMargin = dp(8) })
        val hourRow = LinearLayout(ctx).apply { orientation = HORIZONTAL }
        Weather.HOURS.forEachIndexed { i, h ->
            val c = chip(Weather.timeLabel(h)); hourChips.add(c); c.setOnClickListener { hourIdx = i; update() }
            hourRow.addView(c, LayoutParams(-2, -2).also { it.rightMargin = dp(6) })
        }
        col.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(hourRow) }, LayoutParams(-1, -2).also { it.topMargin = dp(8) })
        sentence.apply { textSize = 24f; typeface = Fonts.bold; setPadding(0, dp(16), 0, dp(2)) }
        sub.apply { textSize = 13f; setTextColor(0xFF9AA0A9.toInt()); setPadding(0, 0, 0, dp(10)) }
        body.apply { textSize = 15f; setTextColor(0xFFD5D9E0.toInt()); setLineSpacing(0f, 1.35f) }
        best.apply { textSize = 13f; setTextColor(0xFFB6FF1A.toInt()); setPadding(0, dp(12), 0, 0) }
        col.addView(sentence); col.addView(sub); col.addView(body); col.addView(best)
        scroll.addView(col); addView(scroll, LayoutParams(-1, 0, 1f))
        update()
    }

    private fun update() {
        dayChips.forEachIndexed { i, c -> paint(c, i == dayIdx) }; hourChips.forEachIndexed { i, c -> paint(c, i == hourIdx) }
        val v = Weather.judge(dayIdx, hourIdx)
        sentence.text = v.title; sub.text = v.subtitle; body.text = v.body
        sentence.setTextColor(when (v.label) { "좋은" -> 0xFFB6FF1A.toInt(); "무난한" -> Color.WHITE; "별로인" -> 0xFFFFB74D.toInt(); else -> 0xFFFF5252.toInt() })
        best.text = "러닝 점수 ${v.score}점 · ${v.best}"
    }
}
