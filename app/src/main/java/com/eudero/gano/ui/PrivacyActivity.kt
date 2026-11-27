package com.eudero.gano.ui

import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** 건강 데이터 사용 안내 (Health Connect 권한 사유 화면 겸용). 초안이며 출시 전 정식 방침 URL 필요. */
class PrivacyActivity : AppCompatActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val logo = android.widget.ImageView(this).apply { setImageResource(com.eudero.gano.R.drawable.logo_cc); scaleType = android.widget.ImageView.ScaleType.FIT_CENTER; clipToOutline = true; background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 40f * resources.displayMetrics.density } }
        val t = TextView(this).apply {
            textSize = 15f; setPadding(56, 40, 56, 56); setTextColor(0xFFFFFFFF.toInt())
            text = "개인정보 안내\n\n" +
                "· 삼성 헬스(Health Connect)에서 걸음 수, 이동 거리, 러닝 기록, 심박수를 읽기만 해요.\n" +
                "· 읽은 건강 정보는 이 폰 화면에만 보여주고, 서버나 다른 곳으로 보내지 않아요.\n" +
                "· 권한은 언제든 Health Connect 설정에서 끌 수 있어요.\n" +
                "· 러닝 기록은 이 폰 안에만 저장돼요.\n· 내가 남긴 버블(글·사진·위치)은 다른 러너에게 보여주려고 뛰고보자 서버에 저장돼요.\n\n이미지 안내\n· 샘플 사진 속 사람과 상황은 AI로 생성한 가상의 이미지예요. 실제 인물이 아니에요.\n\n지도 출처\n· 지도 © OpenStreetMap 기여자 (ODbL, https://www.openstreetmap.org/copyright). 지도 화면 왼쪽 아래에도 표기해요.\n· 날씨 Open-Meteo\n· 산책길·신호·경사 정보 동남권 해커톤 팀 데이터\n\n(초안입니다. 정식 개인정보 처리방침은 출시 전에 준비해요.)\n\n오픈소스 라이선스\n· 글꼴 SUITE © 2023 SUNN (http://sun.fo/suite) — SIL Open Font License 1.1\n\n" + runCatching { assets.open("licenses/SUITE-OFL.txt").bufferedReader().use { it.readText() } }.getOrDefault("")
        }
        val col = android.widget.LinearLayout(this).apply { orientation = android.widget.LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER_HORIZONTAL; addView(logo, android.widget.LinearLayout.LayoutParams((110 * resources.displayMetrics.density).toInt(), (110 * resources.displayMetrics.density).toInt()).also { it.topMargin = (64 * resources.displayMetrics.density).toInt() }); addView(t) }
        setContentView(ScrollView(this).apply { addView(col) })
    }
}
