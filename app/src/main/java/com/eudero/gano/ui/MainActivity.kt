package com.eudero.gano.ui

import android.Manifest
import android.os.Bundle
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.eudero.gano.R
import com.eudero.gano.update.Updater
import com.google.android.material.bottomnavigation.BottomNavigationView

class MainActivity : AppCompatActivity() {
    private lateinit var nav: BottomNavigationView
    private lateinit var captionView: android.widget.TextView
    private var demo: DemoMode? = null
    fun setNavVisible(v: Boolean) { nav.visibility = if (v) View.VISIBLE else View.GONE }
    fun showTab(id: Int) { nav.selectedItemId = id }
    fun mapHost(): MapHostFragment? = supportFragmentManager.findFragmentByTag("map") as? MapHostFragment
    /** 시연 자막(영상 녹화용): 위쪽에 잠깐 보여준다 */
    fun caption(t: String?) {
        if (t == null) { captionView.animate().alpha(0f).setDuration(200).start(); return }
        captionView.text = t; captionView.animate().cancel(); captionView.alpha = 0f; captionView.visibility = View.VISIBLE; captionView.animate().alpha(1f).setDuration(250).start()
    }
    fun startDemo() { if (demo == null) demo = DemoMode(this); demo!!.start() }
    private fun postDemoNotification() {
        val nm = getSystemService(android.app.NotificationManager::class.java)
        nm.createNotificationChannel(android.app.NotificationChannel("demo", "시연", android.app.NotificationManager.IMPORTANCE_LOW))
        val open = android.app.PendingIntent.getActivity(this, 20, android.content.Intent(this, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP), android.app.PendingIntent.FLAG_IMMUTABLE)
        val go = android.app.PendingIntent.getActivity(this, 21, android.content.Intent(this, MainActivity::class.java).putExtra("demo", true).addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP), android.app.PendingIntent.FLAG_IMMUTABLE)
        nm.notify(22, android.app.Notification.Builder(this, "demo").setSmallIcon(R.drawable.ic_stat_run).setContentTitle("뛰고보자").setContentText("시연을 누르면 모든 기능을 차례로 보여줘요")
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open)
            .addAction(android.app.Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_stat_run), "시연", go).build()).build())
    }
    override fun onNewIntent(i: android.content.Intent) { super.onNewIntent(i); setIntent(i); if (i.getBooleanExtra("demo", false)) { i.removeExtra("demo"); startDemo() } }
    private val frags = linkedMapOf<Int, Fragment>()
    private val perms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        // 상태바 뒤까지 꽉 채우는 화면(투명 상태바): 지도가 맨 위까지 보인다
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val container = FrameLayout(this).apply { id = R.id.container }
        nav = BottomNavigationView(this).apply { inflateMenu(R.menu.bottom_nav); setBackgroundColor(0xFF14171C.toInt()); itemIconTintList = null; itemIconTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(0xFFB9FA03.toInt(), 0xFF8A8F98.toInt())); itemTextColor = itemIconTintList; itemActiveIndicatorColor = android.content.res.ColorStateList.valueOf(0x22B9FA03) }
        root.addView(container, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(nav, LinearLayout.LayoutParams(-1, -2))
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins ->
            v.setPadding(0, 0, 0, ins.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()).bottom); ins
        }
        captionView = android.widget.TextView(this).apply {
            textSize = 16f; setTextColor(android.graphics.Color.WHITE); typeface = Fonts.bold; gravity = android.view.Gravity.CENTER; visibility = View.GONE
            val dd = resources.displayMetrics.density; setPadding((18 * dd).toInt(), (10 * dd).toInt(), (18 * dd).toInt(), (10 * dd).toInt()); Glass.apply(this, 18f, 0xEE); isClickable = false
        }
        val frame = FrameLayout(this)
        frame.addView(root, FrameLayout.LayoutParams(-1, -1))
        frame.addView(captionView, FrameLayout.LayoutParams(-2, -2, android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL).also { it.topMargin = (190 * resources.displayMetrics.density).toInt() })
        setContentView(frame)

        frags[R.id.nav_map] = supportFragmentManager.findFragmentByTag("map") ?: MapHostFragment()
        frags[R.id.nav_record] = supportFragmentManager.findFragmentByTag("record") ?: RecordFragment()
        frags[R.id.nav_me] = supportFragmentManager.findFragmentByTag("me") ?: ProfileFragment()
        val tags = mapOf(R.id.nav_map to "map", R.id.nav_record to "record", R.id.nav_me to "me")
        if (s == null) supportFragmentManager.beginTransaction().apply {
            frags.forEach { (id, f) -> add(R.id.container, f, tags[id]); if (id != R.id.nav_map) hide(f) }
        }.commit()
        nav.setOnItemSelectedListener { item ->
            supportFragmentManager.beginTransaction().setCustomAnimations(R.anim.fade_in, R.anim.fade_out).apply {
                frags.forEach { (id, f) -> if (id == item.itemId) show(f) else hide(f) }
            }.commitAllowingStateLoss()
            true
        }

        perms.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS))
        Updater.check(this)
        postDemoNotification()
        if (intent?.getBooleanExtra("demo", false) == true) { intent.removeExtra("demo"); window.decorView.postDelayed({ startDemo() }, 1500) }
    }

    override fun onDestroy() { if (isFinishing) getSystemService(android.app.NotificationManager::class.java).cancel(22); super.onDestroy() }
}
