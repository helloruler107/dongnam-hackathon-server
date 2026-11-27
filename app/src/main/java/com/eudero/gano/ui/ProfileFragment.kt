package com.eudero.gano.ui

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.fragment.app.Fragment
import androidx.health.connect.client.PermissionController
import com.eudero.gano.BuildConfig
import com.eudero.gano.health.HeartRate
import com.eudero.gano.update.Updater

class ProfileFragment : Fragment() {
    private val hcPerm = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        Toast.makeText(requireContext(), if (HeartRate.permission in granted) "심박수 연결됨" else "허용 안 됨 (목업 값 사용)", Toast.LENGTH_SHORT).show()
    }
    private lateinit var box: LinearLayout

    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        box = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 80, 48, 48) }
        build()
        return ScrollView(requireContext()).apply { addView(box) }
    }

    private fun prefs() = requireContext().getSharedPreferences("app", Context.MODE_PRIVATE)

    private fun build() {
        box.removeAllViews()
        val ctx = requireContext()
        val guest = prefs().getBoolean("guest", false)
        fun text(t: String, size: Float = 16f, color: Int = Color.BLACK) =
            TextView(ctx).apply { text = t; textSize = size; setTextColor(color); setPadding(0, 18, 0, 18); box.addView(this) }

        text(if (guest) "Guest 님" else "뛰고보자 · 로그인이 필요해요", 24f)
        if (!guest) {
            box.addView(Button(ctx).apply { text = "Guest로 시작"; setOnClickListener { prefs().edit().putBoolean("guest", true).apply(); build() } })
        } else {
            box.addView(Button(ctx).apply { text = "로그아웃"; setOnClickListener { prefs().edit().putBoolean("guest", false).apply(); build() } })
        }
        text("🔒 Google 로그인 (준비 중)", color = Color.GRAY)
        text("🔒 프로필 / 친구 (준비 중)", color = Color.GRAY)
        text("🔒 내가 쓴 글 · 좋아요 (준비 중)", color = Color.GRAY)
        text("🔒 안전 코스 추천 (준비 중)", color = Color.GRAY)
        text("건강 데이터", 18f)
        box.addView(Button(ctx).apply {
            text = "삼성 헬스(Health Connect) 심박수 연결"
            setOnClickListener {
                if (HeartRate.status(ctx) == androidx.health.connect.client.HealthConnectClient.SDK_AVAILABLE) hcPerm.launch(setOf(HeartRate.permission))
                else Toast.makeText(ctx, "Health Connect가 없어요 → 목업 심박수 사용", Toast.LENGTH_LONG).show()
            }
        })
        text("버전 ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", 14f, Color.GRAY)
        box.addView(Button(ctx).apply { text = "업데이트 확인"; setOnClickListener { Updater.check(requireActivity(), true) } })
    }
}
