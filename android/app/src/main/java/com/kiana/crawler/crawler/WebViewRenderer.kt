package com.kiana.crawler.crawler

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Tier 2: WebView-based JS rendering
 *
 * Uses Android's built-in WebView to render JavaScript-heavy pages.
 * The WebView is kept off-screen and used only for rendering.
 */
class WebViewRenderer(private val context: Context) {

    companion object { private const val TAG = "WebViewRenderer" }

    data class RenderResult(
        val html: String,
        val title: String,
        val text: String,
    )

    private val handler = Handler(Looper.getMainLooper())

    /**
     * Render a page using WebView and extract the HTML content
     */
    suspend fun renderPage(url: String, timeoutMs: Long = 15000): RenderResult? {
        return suspendCancellableCoroutine { cont ->
            handler.post {
                try {
                    val webView = WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.userAgentString = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                        settings.blockNetworkImage = true
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportZoom(false)
                    }

                    var finished = false

                    webView.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            // Wait a bit for dynamic content
                            handler.postDelayed({
                                if (!finished && !cont.isCompleted) {
                                    finished = true
                                    extractContent(webView, cont)
                                }
                            }, 2000)
                        }
                    }

                    webView.webChromeClient = WebChromeClient()

                    // Timeout
                    handler.postDelayed({
                        if (!finished && !cont.isCompleted) {
                            finished = true
                            Log.w(TAG, "WebView render timeout for $url")
                            extractContent(webView, cont)
                        }
                    }, timeoutMs)

                    webView.loadUrl(url)

                    cont.invokeOnCancellation {
                        handler.post { webView.destroy() }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "WebView render error", e)
                    if (!cont.isCompleted) cont.resume(null)
                }
            }
        }
    }

    private fun extractContent(webView: WebView, cont: kotlin.coroutines.Continuation<RenderResult?>) {
        try {
            // Use evaluateJavascript to extract page content
            webView.evaluateJavascript("""
                (function() {
                    var title = document.title || '';
                    var body = document.body ? document.body.innerHTML : document.documentElement.innerHTML;
                    var text = document.body ? document.body.innerText : '';
                    return JSON.stringify({title: title, html: body, text: text.substring(0, 50000)});
                })()
            """.trimIndent()) { result ->
                handler.post {
                    try {
                        val jsonStr = result?.removeSurrounding("\"")?.replace("\\\"", "\"")?.replace("\\n", "\n")?.replace("\\/", "/")
                        val json = org.json.JSONObject(jsonStr ?: "{}")
                        val renderResult = RenderResult(
                            html = json.optString("html"),
                            title = json.optString("title"),
                            text = json.optString("text"),
                        )
                        webView.destroy()
                        if (!cont.isCompleted) cont.resume(renderResult)
                    } catch (e: Exception) {
                        Log.e(TAG, "Content extraction error", e)
                        webView.destroy()
                        if (!cont.isCompleted) cont.resume(null)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Extract content error", e)
            webView.destroy()
            if (!cont.isCompleted) cont.resume(null)
        }
    }
}
