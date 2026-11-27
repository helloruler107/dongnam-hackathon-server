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
    private fun say(t: String) = act.caption(t)

    fun start() {
        if (running) return
        if (RunState.running) { Toast.makeText(act, "달리기를 끝낸 뒤에 시연할 수 있어요", Toast.LENGTH_SHORT).show(); return }
        running = true; gen++; RunState.demo = true
        act.application.registerActivityLifecycleCallbacks(cb)
        act.showTab(R.id.nav_map)
        say("시연을 시작해요! 앱의 기능을 차례로 보여드려요")
        at(2800) { native()?.demoSelect(); say("① 지도에서 산책길을 눌러요") }
        at(6800) { native()?.demoGo(); say("② '이 길로 가기'로 길 안내를 열어요") }
        at(11500) { native()?.demoPickDir(1); say("③ 가는 방향을 골라요") }
        at(14500) { native()?.demoSnapSheet(2); say("④ 위쪽 손잡이를 내리면 지도를 자세히 볼 수 있어요") }
        at(18000) { native()?.demoSnapSheet(1); say("⑤ 달리기 목표는 '끝까지 완주'로 해요") }
        at(21000) { if (native()?.demoStartRun() == true) { say("⑥ 달리기 시작! (가짜로 걷는 중이에요)"); waitRunEnd(0) } else finish("길 안내를 열지 못해서 시연을 멈췄어요") }
    }

    private fun waitRunEnd(n: Int) {
        val g = gen
        h.postDelayed({
            if (!running || g != gen) return@postDelayed
            if (RunState.running && n < 150) { say(if (n < 4) "⑥ 달리기 시작! (가짜로 걷는 중이에요)" else "달리는 중이에요 · " + RunState.distStr() + "  " + RunState.timeStr()); waitRunEnd(n + 1) }
            else { say("⑦ 완주! 결과 팝업이 떠요"); afterRun() }
        }, 1000)
    }

    private fun afterRun() {
        at(5000) { native()?.demoDismissSummary(); act.showTab(R.id.nav_record); say("⑧ 달린 기록은 자동으로 저장돼요") }
        at(8500) {
            val r = RunStore.list(act).firstOrNull()
            if (r != null) { act.startActivity(Intent(act, RunDetailActivity::class.java).putExtra("id", r.id)); say("⑨ 기록을 누르면 달린 길과 사진을 볼 수 있어요") }
        }
        at(13500) { detail?.finish(); act.showTab(R.id.nav_map); say("⑩ 지도를 눌러 버블을 남겨요") }
        at(15500) { native()?.demoFocusMe(); native()?.demoBubble() }
        at(20500) { finish("시연이 끝났어요! 다시 보려면 알림의 '시연'을 눌러요") }
    }

    private fun finish(msg: String) {
        say(msg); RunState.demo = false; RunState.simSpeed = 20.0
        runCatching { act.application.unregisterActivityLifecycleCallbacks(cb) }
        val g = gen; h.postDelayed({ if (g == gen) { act.caption(null) } }, 3500); running = false
    }
}
