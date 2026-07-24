package com.kiana.crawler.bridge

import android.util.Log
import org.json.JSONObject

/**
 * JNI Bridge to the Rust core engine.
 *
 * The Rust library (libkiana_core.so) provides:
 * - High-performance HTTP client (ureq)
 * - HTML parser (scraper)
 * - Bloom filter URL dedup
 * - Multi-threaded crawl execution
 *
 * All native methods are implemented in rust-core/src/lib.rs
 */
class RustBridge {

    companion object {
        private const val TAG = "RustBridge"

        init {
            try {
                System.loadLibrary("kiana_core")
                Log.i(TAG, "Rust core library loaded successfully")
            } catch (e: UnsatisfiedLinkError) {
                Log.e(TAG, "Failed to load Rust core library", e)
            }
        }
    }

    /**
     * Callback interface for Rust -> Kotlin communication
     */
    interface CrawlCallback {
        fun onPageCrawled(jsonResult: String)
        fun onCrawlComplete(jsonStats: String)
        fun onLog(level: Int, message: String)
        fun onError(message: String)
        fun onFileExtracted(jsonFile: String)
    }

    // Native methods implemented in Rust
    private external fun nativeStartCrawl(configJson: String, callback: Any): Long
    private external fun nativeStopCrawl()
    private external fun nativeGetStats(): String
    private external fun nativeIsUrlSeen(url: String): Int
    private external fun nativeAddUrl(url: String, depth: Int)

    /**
     * Start a crawl session
     * @return session ID
     */
    fun startCrawl(
        url: String,
        maxDepth: Int = 3,
        maxPages: Int = 500,
        useProxy: Boolean = false,
        proxyUrl: String = "",
        callback: CrawlCallback,
    ): Long {
        val config = JSONObject().apply {
            put("url", url)
            put("max_depth", maxDepth)
            put("max_pages", maxPages)
            put("follow_robots", true)
            put("use_proxy", useProxy)
            put("proxy_url", proxyUrl)
            put("allowed_domains", emptyArray<String>())
            put("content_types", arrayOf("text/html"))
        }

        return try {
            nativeStartCrawl(config.toString(), callback)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start crawl", e)
            -1L
        }
    }

    /** Stop the current crawl */
    fun stopCrawl() {
        try {
            nativeStopCrawl()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop crawl", e)
        }
    }

    /** Get current statistics as JSON */
    fun getStats(): JSONObject {
        return try {
            JSONObject(nativeGetStats())
        } catch (e: Exception) {
            JSONObject()
        }
    }

    /** Check if a URL has been seen (Bloom filter) */
    fun isUrlSeen(url: String): Boolean {
        return try { nativeIsUrlSeen(url) == 1 } catch (e: Exception) { false }
    }

    /** Add a URL to the frontier */
    fun addUrl(url: String, depth: Int = 0) {
        try { nativeAddUrl(url, depth) } catch (e: Exception) { }
    }
}
