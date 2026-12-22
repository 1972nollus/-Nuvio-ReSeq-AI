package com.nuvio.tv.ui.screens.player.audiosync

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

/** A private origin backed entirely by APK assets. No microphone, file access or remote pages. */
@SuppressLint("SetJavaScriptEnabled")
internal class CaptionTranslator(context: Context, target: String) : AutoCloseable {
    private val ready = CompletableDeferred<String>()
    private val requests = ConcurrentHashMap<Int, CompletableDeferred<String>>()
    private var sequence = 0
    private var dead = false
    private val assets = context.assets
    private val web = WebView(context)
    private val origin = "https://appassets.androidplatform.net/"
    private val allowed = setOf(
        "index.html", "bridge.js", "translator-worker.js", "bergamot-translator-worker.js",
        "bergamot-translator-worker.wasm", "vocab.en$target.spm",
        "lex.50.50.en$target.s2t.bin", "model.en$target.intgemm.alphas.bin",
    )

    init {
        require(target in setOf("nl", "fr", "de"))
        requests[0] = ready
        web.settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            javaScriptEnabled = true
            javaScriptCanOpenWindowsAutomatically = false
            cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val url = request.url
                val name = url.path.orEmpty().removePrefix("/")
                val mime = when {
                    name.endsWith(".js") -> "application/javascript"
                    name.endsWith(".wasm") -> "application/wasm"
                    name == "index.html" -> "text/html"
                    else -> "application/octet-stream"
                }
                if (url.toString().startsWith(origin) && name in allowed) {
                    val stream = runCatching { assets.open("live/$name") }.getOrNull()
                    if (stream != null) return WebResourceResponse(mime, null, stream)
                }
                return WebResourceResponse("text/plain", "utf-8", 404, "Missing", emptyMap(),
                    ByteArrayInputStream(ByteArray(0)))
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                close()
                return true
            }
        }
        web.addJavascriptInterface(object {
            @JavascriptInterface
            fun complete(id: Int, result: String) {
                requests.remove(id)?.complete(result.take(600))
            }
        }, "NativeCaptions")
        web.loadUrl(origin + "index.html?" + target)
    }

    suspend fun translate(text: String): String {
        check(!dead)
        check(withTimeout(30_000) { ready.await() } == "ok")
        val id = ++sequence
        val result = CompletableDeferred<String>()
        requests[id] = result
        try {
            val encoded = JSONObject.quote(text).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
            web.evaluateJavascript("window.caption($id, $encoded)", null)
            return withTimeout(12_000) { result.await() }.also { check(it.isNotBlank()) }
        } finally {
            requests.remove(id)
        }
    }

    override fun close() {
        if (dead) return
        dead = true
        requests.values.forEach { it.complete("") }
        requests.clear()
        web.destroy()
    }
}
