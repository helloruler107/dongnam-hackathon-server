package com.eudero.gano.ui

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.eudero.gano.data.Post
import com.eudero.gano.data.Repo
import java.io.File

/** 글쓰기 / 사진 / 경고·문의. 저장은 로컬에 먼저(지도에 바로 표시), 서버 DB 동기화는 나중. */
class PostActivity : AppCompatActivity() {
    private var photo: File? = null
    private lateinit var preview: ImageView

    private val cam = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) photo?.let { preview.setImageURI(Uri.fromFile(it)) } else photo = null
    }

    private fun takePhoto() {
        val f = File(File(filesDir, "photos").apply { mkdirs() }, "p${System.currentTimeMillis()}.jpg")
        photo = f
        cam.launch(FileProvider.getUriForFile(this, "$packageName.fileprovider", f))
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val lat = intent.getDoubleExtra("lat", 0.0); val lon = intent.getDoubleExtra("lon", 0.0)
        val warnMode = intent.getStringExtra("mode") == "warn"
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        box.addView(TextView(this).apply { text = if (warnMode) "⚠ 신고하기" else "새 버블 남기기"; textSize = 24f; setTextColor(0xFFFFFFFF.toInt()) })
        box.addView(TextView(this).apply {
            text = "운동과 관련 없는 글은 알림 없이 삭제될 수 있어요."; textSize = 13f; setTextColor(0xFFB9FA03.toInt()); setPadding(dp(14), dp(10), dp(14), dp(10))
            background = Glass.bg(resources.displayMetrics.density, 12f, 0xB0)
        }, android.widget.LinearLayout.LayoutParams(-1, -2).also { it.topMargin = dp(10) })
        box.addView(TextView(this).apply { text = "📍 %.5f, %.5f".format(lat, lon); setTextColor(0xFF8A8F98.toInt()); setPadding(0, 16, 0, 16) })
        val kind = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        if (warnMode) {
            kind.addView(RadioButton(this).apply { text = "위험 경고"; id = 1; isChecked = true })
            kind.addView(RadioButton(this).apply { text = "시설 신고"; id = 3 })
            kind.addView(RadioButton(this).apply { text = "문의"; id = 2 })
            box.addView(kind)
        }
        val et = EditText(this).apply { hint = if (warnMode) "무슨 일이야? (가로등 고장, 벤치 파손, 길 붕괴, 공사...)" else "이 길 어땠어?"; setHintTextColor(0xFF8A8F98.toInt()); setTextColor(0xFFFFFFFF.toInt()); minLines = 4; gravity = android.view.Gravity.TOP }
        box.addView(et)
        preview = ImageView(this).apply { adjustViewBounds = true }
        box.addView(preview, LinearLayout.LayoutParams(-1, -2))
        box.addView(Button(this).apply { text = "📷 사진 찍기"; setTextColor(0xFFFFFFFF.toInt()); setOnClickListener { takePhoto() } })
        box.addView(Button(this).apply {
            text = if (warnMode) "신고하기" else "올리기"; setTextColor(0xFF0D0F13.toInt()); setBackgroundColor(0xFFB9FA03.toInt())
            setOnClickListener {
                if (warnMode) {   // 신고: 화면과 흐름만. 서버로 보내지 않고 안내만 보여준다
                    Toast.makeText(context, "신고가 접수됐어요. 알려줘서 고마워요!", Toast.LENGTH_LONG).show(); finish(); return@setOnClickListener
                }
                val type = "person"
                val now = System.currentTimeMillis()
                Repo.addLocal(context, Post("L$now", lat, lon, type, Repo.nearestRoad(lat, lon), "나", et.text.toString().ifBlank { "(내용 없음)" }, photo?.path ?: "", now, true, false, "p1", "public"))
                Toast.makeText(context, "올렸어요!", Toast.LENGTH_LONG).show()
                finish()
            }
        })
        setContentView(ScrollView(this).apply { addView(box) })
        if (intent.getBooleanExtra("autoPhoto", false) && s == null) takePhoto()
    }
}
