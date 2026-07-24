package com.kiana.crawler.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Crawl statistics */
data class CrawlStats(
    val totalRequests: Long = 0,
    val successful: Long = 0,
    val failed: Long = 0,
    val bytesDownloaded: Long = 0,
    val urlsQueued: Long = 0,
    val urlsSeen: Long = 0,
    val elapsedMs: Long = 0,
    val requestsPerSecond: Double = 0.0,
    val running: Boolean = false,
) {
    val successRate: Double
        get() = if (totalRequests > 0) successful.toDouble() / totalRequests * 100 else 0.0

    val totalMB: Double
        get() = bytesDownloaded.toDouble() / (1024 * 1024)
}

/** A crawled page result */
data class CrawledPage(
    val url: String,
    val statusCode: Int = 0,
    val title: String = "",
    val contentType: String = "",
    val contentLength: Long = 0,
    val linksCount: Int = 0,
    val textLength: Int = 0,
    val fetchTimeMs: Long = 0,
    val success: Boolean = false,
    val error: String = "",
    val depth: Int = 0,
    val textPreview: String = "",
    val links: List<String> = emptyList(),
    val files: List<ExtractedFile> = emptyList(),
    val summary: String = "",
    val category: String = "",
)

/** An extracted file */
data class ExtractedFile(
    val url: String,
    val filename: String,
    val contentType: String = "",
    val size: Long = 0,
    val sourcePage: String = "",
    val type: String = "document",
)

/** Log entry */
data class LogEntry(
    val level: LogLevel,
    val message: String,
    val timestamp: Long = System.currentTimeMillis(),
    val module: String = "",
)

enum class LogLevel(val value: Int) {
    DEBUG(0), INFO(1), WARN(2), ERROR(3);

    companion object {
        fun fromInt(v: Int) = entries.find { it.value == v } ?: INFO
    }
}

/** Crawl configuration */
data class CrawlConfig(
    val url: String = "",
    val maxDepth: Int = 3,
    val maxPages: Int = 500,
    val followRobots: Boolean = true,
    val useProxy: Boolean = false,
    val proxyUrl: String = "",
    val allowedDomains: List<String> = emptyList(),
    val concurrency: Int = 10,
    val delayMs: Int = 200,
    val useCloudflareProxy: Boolean = true,
    val useAIAnalysis: Boolean = true,
    val cloudflareWorkerUrl: String = "",
    val cloudflareApiToken: String = "",
)

/** UI state */
data class KianaUiState(
    val config: CrawlConfig = CrawlConfig(),
    val stats: CrawlStats = CrawlStats(),
    val pages: List<CrawledPage> = emptyList(),
    val files: List<ExtractedFile> = emptyList(),
    val logs: List<LogEntry> = emptyList(),
    val isRunning: Boolean = false,
    val selectedTab: Int = 0,
)

/** Singleton state manager */
object AppState {
    private val _uiState = MutableStateFlow(KianaUiState())
    val uiState: StateFlow<KianaUiState> = _uiState.asStateFlow()

    fun update(transform: (KianaUiState) -> KianaUiState) {
        _uiState.value = transform(_uiState.value)
    }

    fun addPage(page: CrawledPage) {
        update { it.copy(pages = listOf(page) + it.pages.take(499)) }
    }

    fun addFile(file: ExtractedFile) {
        update { it.copy(files = listOf(file) + it.files.take(499)) }
    }

    fun addLog(entry: LogEntry) {
        update { it.copy(logs = listOf(entry) + it.logs.take(999)) }
    }

    fun updateStats(stats: CrawlStats) {
        update { it.copy(stats = stats) }
    }

    fun setRunning(running: Boolean) {
        update { it.copy(isRunning = running) }
    }

    fun setConfig(config: CrawlConfig) {
        update { it.copy(config = config) }
    }

    fun setTab(tab: Int) {
        update { it.copy(selectedTab = tab) }
    }

    fun clearAll() {
        update {
            it.copy(
                stats = CrawlStats(),
                pages = emptyList(),
                files = emptyList(),
                logs = emptyList(),
            )
        }
    }
}
