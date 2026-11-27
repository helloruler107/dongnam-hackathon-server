package com.eudero.gano.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.webkit.*
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.health.connect.client.HealthConnectClient
import androidx.lifecycle.lifecycleScope
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kr.dongnam.running.health.SamsungHealthReader
import org.json.JSONArray
import org.json.JSONObject

/**
 * 팀 지도(웹): https://dongnam-hackathon.magabus.workers.dev/map/ 를 그대로 연다.
 * 삼성헬스(Health Connect) 연동은 팀 문서(docs/android-web-bridge.md) 규약의 WebKit 메시지 채널로 제공.
 * 건강 데이터는 서버로 보내지 않고 화면 표시에만 쓴다.
 */
class WebMapFragment : Fragment() {
    companion object {
        const val HOST = "dongnam-hackathon.magabus.workers.dev"
        const val ORIGIN = "https://$HOST"
        const val URL = "$ORIGIN/map/"
        private fun trusted(u: Uri?) = u != null && u.scheme == "https" && u.host == HOST && (u.port == -1 || u.port == 443) && u.userInfo == null
    }

    private var web: WebView? = null
    private lateinit var errorBox: View
    private var generation = 0
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingReply: JavaScriptReplyProxy? = null
    private var pendingGen = 0
    private lateinit var reader: SamsungHealthReader

    private val chooser = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data)); fileCallback = null
    }
    private val perm = registerForActivityResult(SamsungHealthReader.permissionContract()) { granted ->
        val reply = pendingReply; pendingReply = null
        if (reply != null && pendingGen == generation && trusted(Uri.parse(web?.url ?: "")))
            reply.postMessage(JSONObject().put("type", "permission").put("granted", granted.containsAll(SamsungHealthReader.READ_PERMISSIONS)).toString())
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreateView(i: LayoutInflater, c: ViewGroup?, s: Bundle?): View {
        val ctx = requireContext(); val d = resources.displayMetrics.density
        reader = SamsungHealthReader(ctx)
        val wv = WebView(ctx); web = wv
        wv.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true
            allowFileAccess = false; allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setGeolocationEnabled(true)
        }
        wv.setBackgroundColor(0xFF0D0F13.toInt())
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                if (trusted(r.url)) return false
                if (r.url.scheme == "http" || r.url.scheme == "https") runCatching { startActivity(Intent(Intent.ACTION_VIEW, r.url)) }
                return true
            }
            override fun onPageStarted(v: WebView, url: String?, f: Bitmap?) { generation++; errorBox.visibility = View.GONE }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) errorBox.visibility = View.VISIBLE }
        }
        wv.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCallback?.onReceiveValue(null); fileCallback = cb
                return try { chooser.launch(p.createIntent()); true } catch (e: Exception) { fileCallback = null; cb.onReceiveValue(null); false }
            }
            override fun onGeolocationPermissionsShowPrompt(origin: String, cb: GeolocationPermissions.Callback) {
                val ok = Uri.parse(origin).let { trusted(it) } && ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
                cb.invoke(origin, ok, false)
            }
        }
        installHealthBridge(wv)

        errorBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(0xFF0D0F13.toInt()); visibility = View.GONE
            addView(TextView(ctx).apply { text = "지도를 불러오지 못했어요\n인터넷 연결을 확인해줘"; textSize = 16f; gravity = Gravity.CENTER; setTextColor(0xFFFFFFFF.toInt()) })
            addView(Button(ctx).apply { text = "다시 시도"; setOnClickListener { errorBox.visibility = View.GONE; wv.loadUrl(URL) } })
        }
        val root = FrameLayout(ctx)
        root.addView(wv, FrameLayout.LayoutParams(-1, -1)); root.addView(errorBox, FrameLayout.LayoutParams(-1, -1))

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val showing = !isHidden && parentFragment?.isHidden != true && wv.canGoBack()
                if (showing) wv.goBack() else { isEnabled = false; requireActivity().onBackPressedDispatcher.onBackPressed(); isEnabled = true }
            }
        })
        wv.loadUrl(URL)
        return root
    }

    private fun installHealthBridge(wv: WebView) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return
        val origins = setOf(ORIGIN)
        WebViewCompat.addWebMessageListener(wv, "DongnamHealthNative", origins) { _, message, source, isMain, reply -> onBridge(message, source, isMain, reply) }
        val status = when (reader.sdkStatus()) {
            HealthConnectClient.SDK_AVAILABLE -> "available"
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> "update_required"
            else -> "unavailable"
        }
        val js = """(function(){var N=window.DongnamHealthNative;if(!N)return;var st="$status";
window.AndroidHealth={status:function(){return st;},
requestPermissions:function(){N.postMessage(JSON.stringify({t:"perm"}));},
readRecent:function(d){N.postMessage(JSON.stringify({t:"read",days:d}));}};
N.onmessage=function(e){try{var m=JSON.parse(e.data);if(window.onAndroidHealth)window.onAndroidHealth(m);}catch(x){}};})();"""
        WebViewCompat.addDocumentStartJavaScript(wv, js, origins)
    }

    private fun err(code: String) = JSONObject().put("type", "error").put("code", code).toString()

    private fun onBridge(message: WebMessageCompat, source: Uri, isMain: Boolean, reply: JavaScriptReplyProxy) {
        if (!isMain || !trusted(source)) return
        val msg = try { JSONObject(message.data ?: return) } catch (e: Exception) { return }
        val gen = generation
        fun alive() = gen == generation && trusted(Uri.parse(web?.url ?: "")) && isAdded
        when (msg.optString("t")) {
            "perm" -> {
                if (reader.sdkStatus() != HealthConnectClient.SDK_AVAILABLE) { reply.postMessage(err("unavailable")); return }
                pendingReply = reply; pendingGen = gen
                perm.launch(SamsungHealthReader.READ_PERMISSIONS)
            }
            "read" -> {
                val days = msg.opt("days")
                if (days !is Int || days !in 1..7) { reply.postMessage(err("failed")); return }
                viewLifecycleOwner.lifecycleScope.launch {
                    val out = try {
                        val s = reader.readRecentSummary(days.toLong())
                        val ses = JSONArray(); s.runningSessions.forEach {
                            ses.put(JSONObject().put("id", it.id).put("startMillis", it.start.toEpochMilli()).put("endMillis", it.end.toEpochMilli()).put("title", it.title ?: JSONObject.NULL))
                        }
                        JSONObject().put("type", "summary").put("days", days).put("startMillis", s.start.toEpochMilli()).put("endMillis", s.end.toEpochMilli())
                            .put("steps", s.steps ?: JSONObject.NULL).put("distanceMeters", s.distanceMeters ?: JSONObject.NULL).put("runningSessions", ses).toString()
                    } catch (e: CancellationException) { throw e
                    } catch (e: SecurityException) { err("permission_denied")
                    } catch (e: IllegalStateException) { err(if (reader.sdkStatus() == HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED) "update_required" else "unavailable")
                    } catch (e: Exception) { err("failed") }
                    if (alive()) reply.postMessage(out) // 탐색했다면 결과 폐기
                }
            }
        }
    }

    override fun onResume() { super.onResume(); web?.onResume() }
    override fun onPause() { web?.onPause(); super.onPause() }
    override fun onDestroyView() { web?.destroy(); web = null; super.onDestroyView() }
}
