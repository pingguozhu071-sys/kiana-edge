package com.kiana.crawler.bridge

import android.content.Context
import android.util.Log
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import org.json.JSONObject

/**
 * Bridge to the Python crawler layer via Chaquopy.
 *
 * Python provides:
 * - aiohttp-based async HTTP crawler
 * - lxml-based HTML parsing
 * - High-concurrency URL processing
 */
class PythonBridge private constructor(private val context: Context) {

    companion object {
        private const val TAG = "PythonBridge"
        @Volatile private var instance: PythonBridge? = null

        fun getInstance(context: Context): PythonBridge {
            return instance ?: synchronized(this) {
                instance ?: PythonBridge(context.applicationContext).also { instance = it }
            }
        }
    }

    private var python: Python? = null
    private var crawlerModule: Any? = null

    /** Initialize the Python runtime */
    fun initialize() {
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(context))
        }
        python = Python.getInstance()
        crawlerModule = python?.getModule("kiana.crawler")
        Log.i(TAG, "Python bridge initialized")
    }

    /**
     * Start a crawl using the Python async crawler
     * @return JSON string with final statistics
     */
    fun startCrawl(
        url: String,
        maxDepth: Int = 3,
        maxPages: Int = 500,
        concurrency: Int = 10,
        callback: Any,
    ): String {
        if (crawlerModule == null) {
            initialize()
        }

        val config = JSONObject().apply {
            put("url", url)
            put("max_depth", maxDepth)
            put("max_pages", maxPages)
            put("concurrency", concurrency)
            put("delay_ms", 200)
            put("timeout", 30)
            put("use_proxy", false)
            put("proxy_url", "")
            put("allowed_domains", emptyArray<String>())
            put("content_types", arrayOf("text/html"))
            put("follow_robots", true)
        }

        return try {
            crawlerModule?.callAttr("start_crawl", config.toString(), callback)?.toString()
                ?: """{"error": "Python module not available"}"""
        } catch (e: Exception) {
            Log.e(TAG, "Python crawl failed", e)
            """{"error": "${e.message}"}"""
        }
    }

    /** Stop the Python crawler */
    fun stopCrawl() {
        try {
            crawlerModule?.callAttr("stop_crawl")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop Python crawl", e)
        }
    }

    /** Check if Python is available */
    fun isAvailable(): Boolean = python != null
}
