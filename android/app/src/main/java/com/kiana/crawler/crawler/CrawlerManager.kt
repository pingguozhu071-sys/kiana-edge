package com.kiana.crawler.crawler

import android.content.Context
import android.util.Log
import com.kiana.crawler.ai.AIOrchestrator
import com.kiana.crawler.bridge.PythonBridge
import com.kiana.crawler.bridge.RustBridge
import com.kiana.crawler.data.*
import kotlinx.coroutines.*
import org.json.JSONObject

/**
 * Crawler Manager - Three-tier crawl orchestration
 *
 * Tier 1: Rust/Python HTTP direct fetch (fastest, covers static pages)
 * Tier 2: Android WebView JS rendering (covers simple dynamic pages)
 * Tier 3: Cloudflare Browser Rendering (covers complex anti-crawl pages)
 *
 * The manager coordinates all tiers, handles fallback, and routes
 * results through the AI orchestrator for analysis.
 */
class CrawlerManager(
    private val context: Context,
    private val aiOrchestrator: AIOrchestrator,
) : RustBridge.CrawlCallback {

    companion object { private const val TAG = "CrawlerManager" }

    private val rustBridge = RustBridge()
    private val pythonBridge = PythonBridge.getInstance(context)
    private var webViewRenderer: WebViewRenderer? = null
    private var crawlJob: Job? = null
    private var statsJob: Job? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Cloudflare proxy settings
    private var workerUrl: String = ""
    private var apiToken: String = ""

    /** Whether to use Rust core (true) or Python crawler (false) */
    private var useRustCore: Boolean = true

    fun setCloudflareConfig(url: String, token: String) {
        workerUrl = url
        apiToken = token
    }

    /**
     * Start a crawl session
     */
    fun startCrawl(config: CrawlConfig) {
        if (AppState.uiState.value.isRunning) {
            Log.w(TAG, "Crawl already running")
            return
        }

        // Validate URL
        val url = config.url.trim()
        if (url.isEmpty()) {
            AppState.addLog(LogEntry(LogLevel.ERROR, "URL is empty", "CrawlerManager"))
            return
        }

        // Fix common URL issues
        val fixedUrl = fixUrl(url)
        if (fixedUrl != url) {
            AppState.addLog(LogEntry(LogLevel.WARN, "URL fixed: $url -> $fixedUrl", "CrawlerManager"))
        }

        AppState.setRunning(true)
        AppState.addLog(LogEntry(LogLevel.INFO, "Starting crawl: $fixedUrl", "CrawlerManager"))

        // Initialize WebView renderer for Tier 2
        webViewRenderer = WebViewRenderer(context)

        crawlJob = scope.launch {
            try {
                if (useRustCore) {
                    startRustCrawl(fixedUrl, config)
                } else {
                    startPythonCrawl(fixedUrl, config)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Crawl failed", e)
                AppState.addLog(LogEntry(LogLevel.ERROR, "Crawl failed: ${e.message}", "CrawlerManager"))
                AppState.setRunning(false)
            }
        }

        // Start stats polling
        statsJob = scope.launch {
            while (isActive && AppState.uiState.value.isRunning) {
                delay(500)
                updateStats()
            }
        }
    }

    /** Start crawl using Rust core engine */
    private fun startRustCrawl(url: String, config: CrawlConfig) {
        rustBridge.startCrawl(
            url = url,
            maxDepth = config.maxDepth,
            maxPages = config.maxPages,
            useProxy = config.useProxy,
            proxyUrl = config.proxyUrl,
            callback = this,
        )
    }

    /** Start crawl using Python async crawler */
    private suspend fun startPythonCrawl(url: String, config: CrawlConfig) {
        val pyCallback = PythonCrawlCallback()
        withContext(Dispatchers.IO) {
            pythonBridge.startCrawl(
                url = url,
                maxDepth = config.maxDepth,
                maxPages = config.maxPages,
                concurrency = config.concurrency,
                callback = pyCallback,
            )
        }
    }

    /** Stop the current crawl */
    fun stopCrawl() {
        Log.i(TAG, "Stopping crawl...")
        AppState.addLog(LogEntry(LogLevel.INFO, "Stopping crawl...", "CrawlerManager"))

        crawlJob?.cancel()
        statsJob?.cancel()

        if (useRustCore) {
            rustBridge.stopCrawl()
        } else {
            pythonBridge.stopCrawl()
        }

        AppState.setRunning(false)
    }

    // ================================================================
    // RustBridge.CrawlCallback implementation
    // ================================================================

    override fun onPageCrawled(jsonResult: String) {
        try {
            val json = JSONObject(jsonResult)
            val success = json.optBoolean("success", false)

            if (success) {
                val page = CrawledPage(
                    url = json.optString("url"),
                    statusCode = json.optInt("status_code", 200),
                    title = json.optString("title"),
                    contentType = json.optString("content_type", "text/html"),
                    contentLength = json.optLong("content_length"),
                    linksCount = json.optInt("links_count"),
                    textLength = json.optInt("text_length"),
                    fetchTimeMs = json.optLong("fetch_time_ms"),
                    success = true,
                    depth = json.optInt("depth"),
                    textPreview = json.optString("text_preview"),
                )
                AppState.addPage(page)

                // If AI analysis is enabled, process in background
                if (AppState.uiState.value.config.useAIAnalysis && page.textPreview.isNotEmpty()) {
                    scope.launch {
                        aiOrchestrator.analyzePage(page)
                    }
                }

                // Extract files if any
                val filesArray = json.optJSONArray("files")
                if (filesArray != null) {
                    for (i in 0 until filesArray.length()) {
                        val fileObj = filesArray.getJSONObject(i)
                        val file = ExtractedFile(
                            url = fileObj.optString("url"),
                            filename = fileObj.optString("url").substringAfterLast("/"),
                            contentType = fileObj.optString("type", "document"),
                            type = fileObj.optString("type", "document"),
                            sourcePage = page.url,
                        )
                        AppState.addFile(file)
                    }
                }

                AppState.addLog(LogEntry(
                    LogLevel.INFO,
                    "[${page.depth}] ${page.title.ifEmpty { page.url }} (${page.linksCount} links, ${page.contentLength} bytes, ${page.fetchTimeMs}ms)",
                    "Crawler"
                ))
            } else {
                val error = json.optString("error", "Unknown error")
                val page = CrawledPage(
                    url = json.optString("url"),
                    success = false,
                    error = error,
                    depth = json.optInt("depth"),
                )
                AppState.addPage(page)

                // Check if we should try Tier 2 (WebView) or Tier 3 (Cloudflare)
                if (shouldFallbackToWebView(error)) {
                    AppState.addLog(LogEntry(LogLevel.WARN,
                        "Tier 1 failed for ${page.url}, trying Tier 2 (WebView)...", "Crawler"))
                    tryWebViewRender(page.url)
                }

                AppState.addLog(LogEntry(LogLevel.WARN,
                    "Failed: ${page.url} - $error", "Crawler"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error processing crawl result", e)
        }
    }

    override fun onCrawlComplete(jsonStats: String) {
        Log.i(TAG, "Crawl complete: $jsonStats")
        AppState.addLog(LogEntry(LogLevel.INFO, "Crawl complete: $jsonStats", "Crawler"))
        AppState.setRunning(false)
        statsJob?.cancel()
    }

    override fun onLog(level: Int, message: String) {
        AppState.addLog(LogEntry(LogLevel.fromInt(level), message, "RustCore"))
    }

    override fun onError(message: String) {
        AppState.addLog(LogEntry(LogLevel.ERROR, message, "RustCore"))
    }

    override fun onFileExtracted(jsonFile: String) {
        try {
            val json = JSONObject(jsonFile)
            val file = ExtractedFile(
                url = json.optString("url"),
                filename = json.optString("filename"),
                contentType = json.optString("content_type"),
                size = json.optLong("size"),
                sourcePage = json.optString("source_page"),
                type = json.optString("type", "document"),
            )
            AppState.addFile(file)
            AppState.addLog(LogEntry(LogLevel.INFO,
                "File extracted: ${file.filename} (${file.size} bytes)", "Crawler"))
        } catch (e: Exception) {
            Log.e(TAG, "Error processing file", e)
        }
    }

    // ================================================================
    // Three-tier fallback logic
    // ================================================================

    private fun shouldFallbackToWebView(error: String): Boolean {
        val lower = error.lowercase()
        return lower.contains("timeout") ||
               lower.contains("javascript") ||
               lower.contains("render") ||
               lower.contains("dynamic")
    }

    private fun tryWebViewRender(url: String) {
        scope.launch {
            try {
                val result = webViewRenderer?.renderPage(url)
                if (result != null) {
                    val page = CrawledPage(
                        url = url,
                        title = result.title,
                        contentLength = result.html.length.toLong(),
                        success = true,
                        depth = 0,
                        textPreview = result.text.take(500),
                    )
                    AppState.addPage(page)
                    AppState.addLog(LogEntry(LogLevel.INFO,
                        "Tier 2 (WebView) success: ${page.title}", "Crawler"))
                } else {
                    // Try Tier 3 (Cloudflare Browser Rendering)
                    AppState.addLog(LogEntry(LogLevel.WARN,
                        "Tier 2 failed, trying Tier 3 (Cloudflare)...", "Crawler"))
                    tryCloudflareRender(url)
                }
            } catch (e: Exception) {
                Log.e(TAG, "WebView render failed", e)
                tryCloudflareRender(url)
            }
        }
    }

    private suspend fun tryCloudflareRender(url: String) {
        if (workerUrl.isEmpty()) {
            AppState.addLog(LogEntry(LogLevel.WARN,
                "Cloudflare worker URL not configured, skipping Tier 3", "Crawler"))
            return
        }

        try {
            val client = okhttp3.OkHttpClient()
            val requestBody = okhttp3.RequestBody.create(
                "application/json".toMediaTypeOrNull(),
                """{"url": "$url"}"""
            )
            val request = okhttp3.Request.Builder()
                .url("$workerUrl/api/crawl/render")
                .addHeader("Authorization", "Bearer $apiToken")
                .post(requestBody)
                .build()

            val response = withContext(Dispatchers.IO) { client.newCall(request).execute() }
            val body = response.body?.string()
            if (response.isSuccessful && body != null) {
                val json = JSONObject(body)
                val page = CrawledPage(
                    url = url,
                    title = json.optString("title"),
                    contentLength = json.optLong("contentLength"),
                    success = json.optBoolean("success"),
                    fetchTimeMs = json.optLong("fetchTimeMs"),
                    depth = 0,
                )
                AppState.addPage(page)
                AppState.addLog(LogEntry(LogLevel.INFO,
                    "Tier 3 (Cloudflare) success: ${page.title}", "Crawler"))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Cloudflare render failed", e)
            AppState.addLog(LogEntry(LogLevel.ERROR,
                "All tiers failed for $url", "Crawler"))
        }
    }

    // ================================================================
    // Stats polling
    // ================================================================

    private fun updateStats() {
        if (useRustCore) {
            val json = rustBridge.getStats()
            val stats = CrawlStats(
                totalRequests = json.optLong("total_requests"),
                successful = json.optLong("successful"),
                failed = json.optLong("failed"),
                bytesDownloaded = json.optLong("bytes_downloaded"),
                urlsQueued = json.optLong("urls_queued"),
                urlsSeen = json.optLong("urls_seen"),
                elapsedMs = json.optLong("elapsed_ms"),
                requestsPerSecond = json.optDouble("requests_per_second"),
                running = json.optBoolean("running"),
            )
            AppState.updateStats(stats)
        }
    }

    // ================================================================
    // URL fixing
    // ================================================================

    private fun fixUrl(url: String): String {
        var fixed = url.trim()

        // Remove trailing period
        if (fixed.endsWith(".")) {
            fixed = fixed.dropLast(1)
        }

        // Add protocol if missing
        if (!fixed.startsWith("http://") && !fixed.startsWith("https://")) {
            fixed = "https://$fixed"
        }

        // Remove future dates in URL paths (common user error)
        val datePattern = Regex("""/(20\d{2})/(0[1-9]|1[0-2])/(\d{2})""")
        if (datePattern.containsMatchIn(fixed)) {
            val now = java.util.Calendar.getInstance()
            val currentYear = now.get(java.util.Calendar.YEAR)
            val match = datePattern.find(fixed)
            if (match != null) {
                val year = match.groupValues[1].toInt()
                if (year > currentYear) {
                    fixed = fixed.replace(datePattern, "")
                    Log.w(TAG, "Removed future date from URL: $url -> $fixed")
                }
            }
        }

        return fixed
    }

    /** Python crawl callback adapter */
    inner class PythonCrawlCallback {
        fun onPageCrawled(jsonResult: String) = this@CrawlerManager.onPageCrawled(jsonResult)
        fun onCrawlComplete(jsonStats: String) = this@CrawlerManager.onCrawlComplete(jsonStats)
        fun onLog(level: Int, message: String) = this@CrawlerManager.onLog(level, message)
        fun onError(message: String) = this@CrawlerManager.onError(message)
        fun onFileExtracted(jsonFile: String) = this@CrawlerManager.onFileExtracted(jsonFile)
        fun onStatsUpdate(jsonStats: String) {
            try {
                val json = JSONObject(jsonStats)
                updateStats()
            } catch (_: Exception) {}
        }
    }
}
