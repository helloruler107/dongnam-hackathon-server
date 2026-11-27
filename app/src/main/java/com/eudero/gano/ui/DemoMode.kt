package com.eudero.gano.ui

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.eudero.gano.R
import com.eudero.gano.data.RunStore
import com.eudero.gano.run.RunState

/**
 * 시연 모드: 영상 녹화를 염두에 두고 앱의 주요 기능을 순서대로 자동으로 보여준다.
 * 사람이 누르는 것과 같은 흐름(길 고르기 → 이 길로 가기 → 방향 → 달리기 → 결과 → 기록 → 버블)을 그대로 탄다.
 * 가짜로 걸은 기록은 실제 기록에 저장된다. 글쓰기 횟수 제한은 시연 중에는 걸리지 않는다.
 */
class DemoMode(private val act: MainActivity) {
    private val h = Handler(Looper.getMainLooper())
    private var running = false
    private var gen = 0
    private var detail: Activity? = null
    private val cb = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(a: Activity, s: Bundle?) { if (a is RunDetailActivity) detail = a }
        override fun onActivityStarted(a: Activity) {}; override fun onActivityResumed(a: Activity) {}; override fun onActivityPaused(a: Activity) {}
        override fun onActivityStopped(a: Activity) {}; override fun onActivitySaveInstanceState(a: Activity, s: Bundle) {}; override fun onActivityDestroyed(a: Activity) { if (a === detail) detail = null }
    }
    private fun native() = act.mapHost()?.nativeFrag

    private fun at(ms: Long, f: () -> Unit) { val g = gen; h.postDelayed({ if (running && g == gen) f() }, ms) }

    /** 녹화용이라 시연용 글자(자막·안내·토스트)는 절대 띄우지 않는다. 앱 원래 화면만 보인다. */
    fun start() {
        if (running) return
        if (RunState.running) return
        running = true; gen++; RunState.demo = true; com.eudero.maplib.EudMapView.fixedHeading = true
        act.application.registerActivityLifecycleCallbacks(cb)
        act.showTab(R.id.nav_map)
        at(3000) { native()?.demoSelect() }
        at(8000) { native()?.demoGo() }
        at(15000) { native()?.demoPickDir(1) }
        at(20000) { native()?.demoSnapSheet(2) }
        at(25000) { native()?.demoSnapSheet(1) }
        at(29500) { if (native()?.demoStartRun() == true) waitRunEnd(0) else finish() }
    }

    private fun waitRunEnd(n: Int) {
        val g = gen
        h.postDelayed({
            if (!running || g != gen) return@postDelayed
            if (RunState.running && n < 200) waitRunEnd(n + 1) else afterRun()
        }, 1000)
    }

    private fun afterRun() {
        at(7500) { native()?.demoDismissSummary(); act.showTab(R.id.nav_record) }
        at(13000) {
            val r = RunStore.list(act).firstOrNull()
            if (r != null) act.startActivity(Intent(act, RunDetailActivity::class.java).putExtra("id", r.id))
        }
        at(21000) { detail?.finish(); act.showTab(R.id.nav_map) }
        at(24500) { native()?.demoShowWarn() }          // 느낌표(위험·경고) 보기
        at(31000) { native()?.demoDismissPost() }
        at(33500) { native()?.demoFocusMe(); native()?.demoBubble() }
        at(41000) { finish() }
    }

    private fun finish() {
        RunState.demo = false; RunState.simSpeed = 20.0; com.eudero.maplib.EudMapView.fixedHeading = false
        runCatching { act.application.unregisterActivityLifecycleCallbacks(cb) }
        running = false
    }
}
