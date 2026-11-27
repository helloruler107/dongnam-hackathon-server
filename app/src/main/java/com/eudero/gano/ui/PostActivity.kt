package com.eudero.gano.ui

import android.graphics.Color
import android.os.Bundle
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

/** SNS 글 만들기 (목업: 저장 안 함). */
class PostActivity : AppCompatActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val lat = intent.getDoubleExtra("lat", 0.0); val lon = intent.getDoubleExtra("lon", 0.0)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        box.addView(TextView(this).apply { text = "새 글 쓰기"; textSize = 24f })
        box.addView(TextView(this).apply { text = "📍 %.5f, %.5f".format(lat, lon); setTextColor(Color.GRAY); setPadding(0, 16, 0, 16) })
        box.addView(EditText(this).apply { hint = "이 장소 어땠어? (경사, 날씨, 안전...)"; minLines = 5; gravity = android.view.Gravity.TOP })
        box.addView(Button(this).apply { text = "🔒 사진 추가 (준비 중)"; isEnabled = false })
        box.addView(Button(this).apply {
            text = "올리기 (목업)"
            setOnClickListener { Toast.makeText(context, "목업이라 저장되지 않아요", Toast.LENGTH_SHORT).show(); finish() }
        })
        setContentView(ScrollView(this).apply { addView(box) })
    }
}
