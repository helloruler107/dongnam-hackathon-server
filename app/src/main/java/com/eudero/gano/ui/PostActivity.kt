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

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val lat = intent.getDoubleExtra("lat", 0.0); val lon = intent.getDoubleExtra("lon", 0.0)
        val warnMode = intent.getStringExtra("mode") == "warn"
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48) }
        box.addView(TextView(this).apply { text = if (warnMode) "⚠ 신고하기" else "새 버블 남기기"; textSize = 24f; setTextColor(0xFFFFFFFF.toInt()) })
        box.addView(TextView(this).apply { text = "📍 %.5f, %.5f".format(lat, lon); setTextColor(0xFF8A8F98.toInt()); setPadding(0, 16, 0, 16) })
        val kind = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        if (warnMode) {
            kind.addView(RadioButton(this).apply { text = "위험 경고"; id = 1; isChecked = true })
            kind.addView(RadioButton(this).apply { text = "시설 신고"; id = 3 })
            kind.addView(RadioButton(this).apply { text = "문의"; id = 2 })
            box.addView(kind)
        }
        var visibility = "public"
        val visRow = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        visRow.addView(RadioButton(this).apply { text = "전체 공개"; id = 11; isChecked = true; setTextColor(0xFFFFFFFF.toInt()) })
        visRow.addView(RadioButton(this).apply { text = "친구 공개"; id = 12; setTextColor(0xFFFFFFFF.toInt()) })
        visRow.setOnCheckedChangeListener { _, id -> visibility = if (id == 12) "friends" else "public" }
        box.addView(visRow)
        val et = EditText(this).apply { hint = if (warnMode) "무슨 일이야? (가로등 고장, 벤치 파손, 길 붕괴, 공사...)" else "이 길 어땠어?"; setHintTextColor(0xFF8A8F98.toInt()); setTextColor(0xFFFFFFFF.toInt()); minLines = 4; gravity = android.view.Gravity.TOP }
        box.addView(et)
        preview = ImageView(this).apply { adjustViewBounds = true }
        box.addView(preview, LinearLayout.LayoutParams(-1, -2))
        box.addView(Button(this).apply { text = "📷 사진 찍기"; setTextColor(0xFFFFFFFF.toInt()); setOnClickListener { takePhoto() } })
        box.addView(Button(this).apply {
            text = "올리기"; setTextColor(0xFF0D0F13.toInt()); setBackgroundColor(0xFFB6FF1A.toInt())
            setOnClickListener {
                val type = if (!warnMode) "person" else when (kind.checkedRadioButtonId) { 2 -> "ask"; 3 -> "facility"; else -> "warn" }
                val now = System.currentTimeMillis()
                Repo.addLocal(context, Post("L$now", lat, lon, type, Repo.nearestRoad(lat, lon), "나", et.text.toString().ifBlank { "(내용 없음)" }, photo?.path ?: "", now, true, false, "p1", visibility))
                Toast.makeText(context, "올렸어요!", Toast.LENGTH_LONG).show()
                finish()
            }
        })
        setContentView(ScrollView(this).apply { addView(box) })
        if (intent.getBooleanExtra("autoPhoto", false) && s == null) takePhoto()
    }
}
