package com.eudero.gano.ui

import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.eudero.gano.data.RouteIcon
import com.eudero.gano.data.RunStore
import com.eudero.gano.data.SavedRun
import com.eudero.gano.run.RunState
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

/** 러닝 기록 상세: 달린 길, 기록, 찍은 사진, 오운완 글자 넣기, 이미지 자르기, 공유. */
class RunDetailActivity : AppCompatActivity() {
    private lateinit var run: SavedRun
    private val d get() = resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()
    private lateinit var photoRow: LinearLayout
    private lateinit var preview: ImageView
    private lateinit var caption: EditText
    private var selected: String? = null
    private var ratio = 0   // 0 원본, 1 정사각, 2 4:5
    private var pending: File? = null
    private val album = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            val f = File(File(filesDir, "runphotos").apply { mkdirs() }, "a${run.id}_${System.currentTimeMillis()}.jpg")
            contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            RunStore.addPhoto(this, run.id, f.path); run = RunStore.get(this, run.id)!!; selected = f.path; buildPhotos(); render()
        }
    }
    /** 사진이 없을 때 쓰는 코스 사진 (assets/courses/<코드>.jpg, 기록 제목이 코스 이름과 맞을 때) */
    private fun courseBitmap(): Bitmap? = runCatching {
        val code = com.eudero.gano.data.CourseRepo.all.firstOrNull { run.title.startsWith(it.name) }?.code ?: return null
        assets.open("courses/$code.jpg").use { BitmapFactory.decodeStream(it) }
    }.getOrNull()

    private val cam = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        pending?.let { f -> if (ok) { RunStore.addPhoto(this, run.id, f.path); run = RunStore.get(this, run.id)!!; selected = f.path; buildPhotos(); render() } }
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        run = RunStore.get(this, intent.getLongExtra("id", 0)) ?: run { finish(); return }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(52), dp(18), dp(24)) }
        val fmt = SimpleDateFormat("M월 d일 (E) a h:mm", Locale.KOREA)
        root.addView(TextView(this).apply { text = if (run.title.isNotEmpty()) run.title else "내 러닝"; textSize = 22f; setTextColor(Color.WHITE); typeface = Fonts.bold })
        root.addView(TextView(this).apply { text = fmt.format(Date(run.startMs)); textSize = 13f; setTextColor(0xFF9AA0A9.toInt()); setPadding(0, 0, 0, dp(12)) })
        val box = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(14), dp(14), dp(14)); Glass.apply(this, 20f, 0xB8) }
        box.addView(ImageView(this).apply { setImageBitmap(RouteIcon.render(run, 480)) }, LinearLayout.LayoutParams(dp(132), dp(132)))
        val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), 0, 0, 0) }
        info.addView(TextView(this).apply { text = RunState.distStr(run.distanceM); textSize = 30f; setTextColor(0xFFB9FA03.toInt()); typeface = Fonts.bold })
        info.addView(TextView(this).apply { text = RunState.timeStr(run.durationSec); textSize = 18f; setTextColor(Color.WHITE) })
        info.addView(TextView(this).apply { text = RunState.paceStr(run.durationSec, run.distanceM) + "/km"; textSize = 14f; setTextColor(0xFFB8BEC8.toInt()) })
        box.addView(info); root.addView(box)

        root.addView(TextView(this).apply { text = "찍은 사진"; textSize = 16f; setTextColor(Color.WHITE); typeface = Fonts.bold; setPadding(0, dp(20), 0, dp(8)) })
        photoRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(photoRow) })

        root.addView(TextView(this).apply { text = "오운완 만들기"; textSize = 16f; setTextColor(Color.WHITE); typeface = Fonts.bold; setPadding(0, dp(22), 0, dp(8)) })
        preview = ImageView(this).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER; Glass.apply(this, 16f, 0x60) }
        root.addView(preview, LinearLayout.LayoutParams(-1, -2))
        val rr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, dp(6)) }
        listOf("원본", "1:1", "4:5").forEachIndexed { i, t ->
            rr.addView(TextView(this).apply {
                text = "자르기 $t"; textSize = 13f; setPadding(dp(14), dp(7), dp(14), dp(7)); setTextColor(Color.WHITE)
                background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 16 * d; setColor(if (i == ratio) 0x80B9FA03.toInt() else 0x33FFFFFF) }
                setOnClickListener { ratio = i; (rr.parent as? LinearLayout)?.let { }; for (k in 0 until rr.childCount) (rr.getChildAt(k).background as android.graphics.drawable.GradientDrawable).setColor(if (k == i) 0x80B9FA03.toInt() else 0x33FFFFFF); render() }
            }, LinearLayout.LayoutParams(-2, -2).also { it.rightMargin = dp(8) })
        }
        root.addView(rr)
        caption = EditText(this).apply {
            setText((if (run.title.isNotEmpty()) "${run.title}\n" else "") + "${RunState.distStr(run.distanceM)} · ${RunState.timeStr(run.durationSec)}"); setTextColor(Color.WHITE)
            addTextChangedListener(object : android.text.TextWatcher { override fun afterTextChanged(e: android.text.Editable?) { render() }; override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}; override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {} })
        }
        root.addView(caption)
        root.addView(Button(this).apply { text = "공유하기"; setTextColor(0xFF0D0F13.toInt()); background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 14 * d; setColor(0xFFB9FA03.toInt()) }; setOnClickListener { share() } }, LinearLayout.LayoutParams(-1, dp(50)).also { it.topMargin = dp(10) })
        setContentView(ScrollView(this).apply { addView(root) })
        buildPhotos(); render()
    }

    private fun buildPhotos() {
        photoRow.removeAllViews()
        run.photos.forEach { path ->
            photoRow.addView(ImageView(this).apply {
                setImageBitmap(decode(path, 260)); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
                background = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 14 * d; setStroke(dp(if (path == selected) 3 else 0), 0xFFB9FA03.toInt()) }
                setOnClickListener { selected = path; buildPhotos(); render() }
            }, LinearLayout.LayoutParams(dp(88), dp(88)).also { it.rightMargin = dp(8) })
        }
        photoRow.addView(TextView(this).apply {
            text = "＋\n사진 추가"; gravity = Gravity.CENTER; textSize = 12f; setTextColor(0xFFB9FA03.toInt()); Glass.apply(this, 14f, 0x80)
            setOnClickListener {
                val f = File(File(filesDir, "runphotos").apply { mkdirs() }, "r${run.id}_${System.currentTimeMillis()}.jpg"); pending = f
                cam.launch(FileProvider.getUriForFile(this@RunDetailActivity, "$packageName.fileprovider", f))
            }
        }, LinearLayout.LayoutParams(dp(88), dp(88)).also { it.rightMargin = dp(8) })
        photoRow.addView(TextView(this).apply {
            text = "🖼\n앨범"; gravity = Gravity.CENTER; textSize = 12f; setTextColor(0xFFB9FA03.toInt()); Glass.apply(this, 14f, 0x80)
            setOnClickListener { album.launch("image/*") }
        }, LinearLayout.LayoutParams(dp(88), dp(88)))
    }

    private fun decode(path: String, max: Int): Bitmap? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(path, o)
        var s = 1; while (o.outWidth / s > max * 2) s *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })
    }.getOrNull()

    /** 오운완 카드: 사진 + 지역·"오운완"·코스 이름 + 오른쪽 아래 내 경로 카드 */
    private fun compose(): Bitmap {
        val base = selected?.let { decode(it, 1080) } ?: courseBitmap() ?: RouteIcon.render(run, 1080)
        val tw = when (ratio) { 1 -> 1f; 2 -> 0.8f; else -> base.width.toFloat() / base.height }
        var cw = base.width; var ch = (cw / tw).toInt()
        if (ch > base.height) { ch = base.height; cw = (ch * tw).toInt() }
        val out = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888); val c = Canvas(out)
        c.drawBitmap(base, -((base.width - cw) / 2f), -((base.height - ch) / 2f), null)
        val g = Paint().apply { shader = LinearGradient(0f, ch * 0.5f, 0f, ch.toFloat(), 0x00000000, 0xE6000000.toInt(), Shader.TileMode.CLAMP) }
        c.drawRect(0f, ch * 0.5f, cw.toFloat(), ch.toFloat(), g)
        val u = cw / 1080f; val pad = 46f * u
        val lines = caption.text.toString().split("\n").filter { it.isNotBlank() }
        val course = com.eudero.gano.data.CourseRepo.all.firstOrNull { run.title.startsWith(it.name) }
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.bold }
        var y = ch - pad
        // 캡션(코스 이름 등) 아래부터 위로 쌓기
        tp.color = Color.WHITE; tp.textSize = 40f * u
        for (l in lines.reversed()) { c.drawText(l, pad, y, tp); y -= 52f * u }
        tp.color = Color.WHITE; tp.textSize = 118f * u; y -= 10f * u; c.drawText("오운완", pad, y, tp)
        tp.color = 0xFFB9FA03.toInt(); tp.textSize = 36f * u; y -= 138f * u; c.drawText(course?.region ?: "내 러닝", pad, y, tp)
        // 오른쪽 아래: 내가 달린 길 카드
        val cs = 236f * u; val cx = cw - pad - cs; val cy = ch - pad - cs
        val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC15181D.toInt() }
        c.drawRoundRect(RectF(cx, cy, cx + cs, cy + cs), 28f * u, 28f * u, card)
        val rt = RouteIcon.render(run, 256); val dst = RectF(cx + 20f * u, cy + 14f * u, cx + cs - 20f * u, cy + cs - 54f * u)
        c.save(); c.clipRect(dst); c.drawBitmap(rt, null, RectF(dst.centerX() - dst.height() / 2, dst.top, dst.centerX() + dst.height() / 2, dst.bottom), Paint(Paint.FILTER_BITMAP_FLAG)); c.restore()
        tp.color = Color.WHITE; tp.textSize = 30f * u; tp.textAlign = Paint.Align.CENTER
        c.drawText("%.1f km".format(run.distanceM / 1000.0), cx + cs / 2, cy + cs - 16f * u, tp)
        return out
    }

    private fun render() { preview.setImageBitmap(compose()) }

    private fun share() {
        val f = File(File(cacheDir, "share").apply { mkdirs() }, "ohwan.png")
        f.outputStream().use { compose().compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri: Uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, caption.text.toString()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "오운완 공유"))
    }
}
