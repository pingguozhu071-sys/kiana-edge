package com.kiana.crawler.ai

import android.util.Log
import com.kiana.crawler.data.AppState
import com.kiana.crawler.data.CrawledPage
import com.kiana.crawler.data.LogEntry
import com.kiana.crawler.data.LogLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * AI Orchestrator - Local + Cloud dual-layer inference
 *
 * Layer 1 (Local): TFLite models for fast classification (content type, language detection)
 * Layer 2 (Cloud): Cloudflare Workers AI for heavy tasks (summarization, embeddings, quality scoring)
 *
 * The orchestrator routes tasks to the appropriate layer based on:
 * - Task complexity
 * - Network availability
 * - User configuration
 */
class AIOrchestrator(
    private val workersAIClient: WorkersAIClient,
) {
    companion object { private const val TAG = "AIOrchestrator" }

    // Local model state
    private var localClassifierReady = false
    private var onnxRuntimeEnabled = false

    /** Initialize local AI models */
    fun initializeLocal() {
        try {
            // TFLite initialization would go here
            // For now, we use a heuristic-based classifier
            localClassifierReady = true
            Log.i(TAG, "Local AI models initialized (heuristic mode)")
            AppState.addLog(LogEntry(LogLevel.INFO, "AI: Local models ready", "AI"))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize local AI", e)
        }
    }

    /**
     * Analyze a crawled page using both local and cloud AI
     */
    suspend fun analyzePage(page: CrawledPage) {
        // Layer 1: Local classification (fast, offline)
        val category = classifyLocally(page)
        val language = detectLanguage(page.textPreview)

        // Update page with local analysis
        AppState.update { state ->
            val updatedPages = state.pages.map { p ->
                if (p.url == page.url) p.copy(category = category) else p
            }
            state.copy(pages = updatedPages)
        }

        // Layer 2: Cloud analysis (if enabled and available)
        if (AppState.uiState.value.config.useAIAnalysis && workersAIClient.isConfigured()) {
            try {
                // Summarize the page
                val summary = workersAIClient.summarize(page.textPreview)
                if (summary != null) {
                    AppState.update { state ->
                        val updatedPages = state.pages.map { p ->
                            if (p.url == page.url) p.copy(summary = summary) else p
                        }
                        state.copy(pages = updatedPages)
                    }
                }

                // Generate embedding for RAG
                workersAIClient.generateEmbedding(page.textPreview, mapOf(
                    "id" to page.url,
                    "url" to page.url,
                    "title" to page.title,
                ))

                // Quality score
                val quality = workersAIClient.scoreQuality(page.textPreview, page.title)
                if (quality != null) {
                    AppState.addLog(LogEntry(LogLevel.INFO,
                        "AI: Quality score for ${page.title}: $quality", "AI"))
                }

            } catch (e: Exception) {
                Log.e(TAG, "Cloud AI analysis failed for ${page.url}", e)
            }
        }
    }

    /**
     * Local content classification (heuristic-based)
     */
    private fun classifyLocally(page: CrawledPage): String {
        val text = page.textPreview.lowercase()
        val title = page.title.lowercase()
        val combined = "$title $text"

        return when {
            combined.contains("news") || combined.contains("报道") || combined.contains("新闻") -> "news"
            combined.contains("blog") || combined.contains("博客") -> "blog"
            combined.contains("buy") || combined.contains("price") || combined.contains("购买") || combined.contains("价格") -> "product"
            combined.contains("docs") || combined.contains("documentation") || combined.contains("文档") -> "documentation"
            combined.contains("forum") || combined.contains("讨论") -> "forum"
            combined.contains("video") || combined.contains("视频") -> "video"
            else -> "other"
        }
    }

    /**
     * Local language detection (heuristic)
     */
    private fun detectLanguage(text: String): String {
        if (text.isEmpty()) return "unknown"

        val chineseChars = text.count { it.code in 0x4E00..0x9FFF }
        val japaneseChars = text.count { it.code in 0x3040..0x30FF }
        val koreanChars = text.count { it.code in 0xAC00..0xD7AF }
        val latinChars = text.count { it.code in 0x41..0x7A || it.code in 0x61..0x7A }

        return when {
            chineseChars > text.length * 0.3 -> "zh-CN"
            japaneseChars > text.length * 0.1 -> "ja"
            koreanChars > text.length * 0.1 -> "ko"
            latinChars > text.length * 0.5 -> "en"
            else -> "other"
        }
    }

    /**
     * Semantic search using Cloudflare Vectorize
     */
    suspend fun semanticSearch(query: String, topK: Int = 10): List<SearchResult>? {
        if (!workersAIClient.isConfigured()) return null

        return withContext(Dispatchers.IO) {
            workersAIClient.semanticSearch(query, topK)
        }
    }
}

data class SearchResult(
    val url: String,
    val title: String,
    val score: Double,
    val text: String,
)
