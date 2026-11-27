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
        box.addView(TextView(this).apply { text = if (warnMode) "⚠ 경고 / 문의" else "새 글 쓰기"; textSize = 24f })
        box.addView(TextView(this).apply { text = "📍 %.5f, %.5f".format(lat, lon); setTextColor(Color.GRAY); setPadding(0, 16, 0, 16) })
        val kind = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        if (warnMode) {
            kind.addView(RadioButton(this).apply { text = "경고"; id = 1; isChecked = true })
            kind.addView(RadioButton(this).apply { text = "문의"; id = 2 })
            box.addView(kind)
        }
        val et = EditText(this).apply { hint = if (warnMode) "무슨 일이야? (붕괴, 범람, 공사, 어두움...)" else "이 길 어땠어?"; minLines = 4; gravity = android.view.Gravity.TOP }
        box.addView(et)
        preview = ImageView(this).apply { adjustViewBounds = true }
        box.addView(preview, LinearLayout.LayoutParams(-1, -2))
        box.addView(Button(this).apply { text = "📷 사진 찍기"; setOnClickListener { takePhoto() } })
        box.addView(Button(this).apply {
            text = "올리기"
            setOnClickListener {
                val type = if (!warnMode) "person" else if (kind.checkedRadioButtonId == 2) "ask" else "warn"
                val now = System.currentTimeMillis()
                Repo.addLocal(context, Post("L$now", lat, lon, type, Repo.nearestRoad(lat, lon), "나(Guest)", et.text.toString().ifBlank { "(내용 없음)" }, photo?.path ?: "", now, true))
                Toast.makeText(context, "올렸어요 (내 폰에 먼저 저장, 새로고침 때 DB 동기화 예정)", Toast.LENGTH_LONG).show()
                finish()
            }
        })
        setContentView(ScrollView(this).apply { addView(box) })
        if (intent.getBooleanExtra("autoPhoto", false) && s == null) takePhoto()
    }
}
