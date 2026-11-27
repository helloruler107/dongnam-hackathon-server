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
    private val frags = linkedMapOf<Int, Fragment>()
    private val perms = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val container = FrameLayout(this).apply { id = R.id.container }
        val nav = BottomNavigationView(this).apply { inflateMenu(R.menu.bottom_nav); setBackgroundColor(0xFF14171C.toInt()); itemIconTintList = android.content.res.ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(0xFFB6FF1A.toInt(), 0xFF8A8F98.toInt())); itemTextColor = itemIconTintList; itemActiveIndicatorColor = android.content.res.ColorStateList.valueOf(0x22B6FF1A) }
        root.addView(container, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(nav, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)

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
            }.commit()
            true
        }

        perms.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS))
        Updater.check(this)
    }
}
