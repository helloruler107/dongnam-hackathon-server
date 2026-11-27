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
    private lateinit var photoHint: TextView

    private val cam = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) showPhoto() else photo = null
    }
    private val album = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            val f = File(File(filesDir, "photos").apply { mkdirs() }, "p${System.currentTimeMillis()}.jpg")
            contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            photo = f; showPhoto()
        }
    }
    private fun showPhoto() { photo?.let { preview.setImageURI(Uri.fromFile(it)); preview.visibility = android.view.View.VISIBLE; photoHint.visibility = android.view.View.GONE } }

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
        val et = EditText(this).apply { hint = if (warnMode) "무슨 일이야? (가로등 고장, 벤치 파손, 길 붕괴, 공사...)" else "여기에 글을 남겨보세요!"; setHintTextColor(0xFF8A8F98.toInt()); setTextColor(0xFFFFFFFF.toInt()); minLines = 4; gravity = android.view.Gravity.TOP }
        box.addView(et)
        // 사진 넣기 유도: 점선 네모 + 카메라 이모지
        val dens = resources.displayMetrics.density
        val dash = FrameLayout(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 16 * dens; setColor(0x14FFFFFF); setStroke((2 * dens).toInt(), 0xAAB9FA03.toInt(), 10 * dens, 7 * dens) }
            setOnClickListener {
                val dlg = android.app.AlertDialog.Builder(this@PostActivity).setItems(arrayOf("사진 찍기", "앨범에서 고르기")) { _, w -> if (w == 0) takePhoto() else album.launch("image/*") }.create()
                dlg.show(); Glass.dialog(dlg)
            }
        }
        photoHint = TextView(this).apply { text = "📷\n사진을 추가해보세요"; textSize = 15f; setTextColor(0xFFB9FA03.toInt()); gravity = android.view.Gravity.CENTER; setLineSpacing(0f, 1.25f) }
        dash.addView(photoHint, FrameLayout.LayoutParams(-1, -1, android.view.Gravity.CENTER))
        preview = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; visibility = android.view.View.GONE; clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 16 * dens } }
        dash.addView(preview, FrameLayout.LayoutParams(-1, -1))
        box.addView(dash, LinearLayout.LayoutParams(-1, dp(150)).also { it.topMargin = dp(12); it.bottomMargin = dp(12) })
        box.addView(Button(this).apply {
            text = if (warnMode) "신고하기" else "올리기"; setTextColor(0xFF0D0F13.toInt()); setBackgroundColor(0xFFB9FA03.toInt())
            setOnClickListener {
                if (et.text.isBlank() && photo == null) { Toast.makeText(context, "내용을 적어주세요", Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                if (!PostLimiter.allow(context)) { Toast.makeText(context, "잠시 후에 다시 올릴 수 있어요 (1분에 2개까지)", Toast.LENGTH_LONG).show(); return@setOnClickListener }
                PostLimiter.record(context)
                if (warnMode) {   // 신고: 화면과 흐름만. 서버로 보내지 않고 안내만 보여준다
                    Toast.makeText(context, "신고가 접수됐어요. 알려줘서 고마워요!", Toast.LENGTH_LONG).show(); finish(); return@setOnClickListener
                }
                val type = "person"
                val now = System.currentTimeMillis()
                Repo.addLocal(context, Post("L$now", lat, lon, type, Repo.nearestRoad(lat, lon), "나", et.text.toString().ifBlank { "📷" }, photo?.path ?: "", now, true, false, "p1", "public"))
                Toast.makeText(context, "올렸어요!", Toast.LENGTH_LONG).show()
                finish()
            }
        })
        setContentView(ScrollView(this).apply { addView(box) })
    }
}

/** 도배 방지: 1분에 최대 2개까지만 올릴 수 있다(시연 모드에서는 풀어둠). */
object PostLimiter {
    private const val KEY = "post_times"
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("post_limit", android.content.Context.MODE_PRIVATE)
    private fun recent(c: android.content.Context): List<Long> {
        val now = System.currentTimeMillis()
        return (prefs(c).getString(KEY, "") ?: "").split(",").mapNotNull { it.toLongOrNull() }.filter { now - it < 60_000 }
    }
    fun allow(c: android.content.Context) = com.eudero.gano.run.RunState.demo || recent(c).size < 2
    fun record(c: android.content.Context) { if (!com.eudero.gano.run.RunState.demo) prefs(c).edit().putString(KEY, (recent(c) + System.currentTimeMillis()).joinToString(",")).apply() }
}
