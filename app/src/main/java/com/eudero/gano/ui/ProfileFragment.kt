package com.eudero.gano.ui

import android.content.Context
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
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import com.eudero.gano.BuildConfig
import com.eudero.gano.health.HeartRate
import com.eudero.gano.update.Updater

class ProfileFragment : Fragment() {
    private val hcPerm = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        Toast.makeText(requireContext(), if (HeartRate.permission in granted) "심박수를 연결했어요" else "연결하지 않았어요", Toast.LENGTH_SHORT).show()
    }
    private lateinit var scroll: ScrollView
    private lateinit var box: LinearLayout

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        box = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        scroll = ScrollView(requireContext()).apply { addView(box) }
        build()
        return scroll
    }

    private fun prefs() = requireContext().getSharedPreferences("app", Context.MODE_PRIVATE)
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun limeButton(t: String, on: () -> Unit) = Button(requireContext()).apply {
        text = t; setTextColor(0xFF0D0F13.toInt()); background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0xFFB6FF1A.toInt()) }
        setOnClickListener { on() }
    }

    private fun build() {
        box.removeAllViews()
        val ctx = requireContext()
        val guest = prefs().getBoolean("guest", false)
        // Guest는 일반 로그인 사용자와 다른 뒷배경
        scroll.background = if (guest) GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF2A3B0A.toInt(), 0xFF0D0F13.toInt(), 0xFF1B2A06.toInt()))
                            else GradientDrawable().apply { setColor(0xFF0D0F13.toInt()) }
        box.setPadding(dp(20), dp(72), dp(20), dp(32))

        val av = ImageView(ctx).apply {
            setImageBitmap(Avatar.bitmap(ctx)); scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(3), 0xFFB6FF1A.toInt()) }
        }
        box.addView(av, LinearLayout.LayoutParams(dp(104), dp(104)))
        box.addView(TextView(ctx).apply { text = if (guest) "Guest" else "뛰고보자"; textSize = 24f; setTextColor(Color.WHITE); typeface = android.graphics.Typeface.DEFAULT_BOLD; setPadding(0, dp(12), 0, dp(2)) })
        box.addView(TextView(ctx).apply { text = if (guest) "게스트로 둘러보는 중이에요" else "로그인하고 시작해봐"; textSize = 13f; setTextColor(0xFF9AA0A9.toInt()) })

        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(16), 0, dp(8)) }
        Avatar.ids.forEachIndexed { k, _ ->
            row.addView(ImageView(ctx).apply {
                setImageBitmap(Avatar.bitmap(ctx, k)); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2), if (k == Avatar.index(ctx)) 0xFFB6FF1A.toInt() else 0x33FFFFFF) }
                setOnClickListener { Avatar.set(ctx, k); build() }
            }, LinearLayout.LayoutParams(dp(52), dp(52)).also { it.setMargins(dp(6), 0, dp(6), 0) })
        }
        box.addView(row)

        box.addView(if (!guest) limeButton("Guest로 시작") { prefs().edit().putBoolean("guest", true).apply(); build() }
                    else limeButton("로그아웃") { prefs().edit().putBoolean("guest", false).apply(); build() },
            LinearLayout.LayoutParams(-1, dp(52)).also { it.topMargin = dp(8) })

        fun locked(t: String) = TextView(ctx).apply {
            text = "🔒  $t"; textSize = 15f; setTextColor(0xFF6E737C.toInt()); setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(0x14FFFFFF) }
        }
        listOf("Google 로그인 (곧 만나요)", "프로필 · 친구", "내가 쓴 이야기", "추천 코스").forEach {
            box.addView(locked(it), LinearLayout.LayoutParams(-1, -2).also { p -> p.topMargin = dp(10) })
        }
        box.addView(TextView(ctx).apply { text = "삼성 헬스"; textSize = 16f; setTextColor(Color.WHITE); setPadding(0, dp(24), 0, dp(6)) })
        box.addView(limeButton("삼성 헬스 심박수 연결") {
            if (HeartRate.status(ctx) == HealthConnectClient.SDK_AVAILABLE) hcPerm.launch(setOf(HeartRate.permission))
            else Toast.makeText(ctx, "이 폰에서는 아직 연결할 수 없어요", Toast.LENGTH_LONG).show()
        }, LinearLayout.LayoutParams(-1, dp(48)))
        box.addView(TextView(ctx).apply { text = "개인정보 안내 보기"; textSize = 13f; setTextColor(0xFF9AA0A9.toInt()); setPadding(0, dp(12), 0, 0)
            setOnClickListener { startActivity(Intent(ctx, PrivacyActivity::class.java)) } })
        box.addView(TextView(ctx).apply { text = "버전 ${BuildConfig.VERSION_NAME}"; textSize = 13f; setTextColor(0xFF6E737C.toInt()); setPadding(0, dp(18), 0, dp(4)) })
        box.addView(limeButton("업데이트 확인") { Updater.check(requireActivity(), true) }, LinearLayout.LayoutParams(-1, dp(48)))
    }
}
