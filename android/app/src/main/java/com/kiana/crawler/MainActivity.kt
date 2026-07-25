package com.kiana.crawler

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kiana.crawler.ai.AIOrchestrator
import com.kiana.crawler.ai.WorkersAIClient
import com.kiana.crawler.crawler.CrawlerManager
import com.kiana.crawler.data.*

class MainActivity : ComponentActivity() {

    private lateinit var crawlerManager: CrawlerManager
    private lateinit var aiOrchestrator: AIOrchestrator
    private val workersAIClient = WorkersAIClient()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        aiOrchestrator = AIOrchestrator(workersAIClient)
        aiOrchestrator.initializeLocal()
        crawlerManager = CrawlerManager(this, aiOrchestrator)

        setContent {
            KianaTheme {
                KianaApp(
                    crawlerManager = crawlerManager,
                    workersAIClient = workersAIClient,
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        crawlerManager.stopCrawl()
    }
}

// ================================================================
// Theme
// ================================================================

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF6F6FFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3C2ECA),
    onPrimaryContainer = Color(0xFFCFD8FF),
    secondary = Color(0xFF27D2BF),
    onSecondary = Color.Black,
    background = Color(0xFF0A0E14),
    onBackground = Color(0xFFE5E5E5),
    surface = Color(0xFF141821),
    onSurface = Color(0xFFE5E5E5),
    surfaceVariant = Color(0xFF1E2330),
    onSurfaceVariant = Color(0xFFA1A1AA),
    error = Color(0xFFE8463A),
    onError = Color.White,
    outline = Color(0xFF2D3340),
    success = Color(0xFF1DC981),
    warning = Color(0xFFEFAA17),
)

@Composable
fun KianaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = Typography(
            bodyLarge = TextStyle(
                fontFamily = FontFamily.Default,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
            titleLarge = TextStyle(
                fontFamily = FontFamily.Default,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 24.sp,
            ),
            titleMedium = TextStyle(
                fontFamily = FontFamily.Default,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            ),
            labelSmall = TextStyle(
                fontFamily = FontFamily.Default,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            ),
        ),
        content = content,
    )
}

// ================================================================
// Main App
// ================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KianaApp(
    crawlerManager: CrawlerManager,
    workersAIClient: WorkersAIClient,
) {
    val uiState by AppState.uiState.collectAsState()
    var urlText by remember { mutableStateOf("") }
    var selectedTab by remember { mutableIntStateOf(0) }

    val tabs = listOf("Dashboard", "Pages", "Files", "Logs", "Settings")

    Scaffold(
        containerColor = Color(0xFF0A0E14),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Kiana Crawler",
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF6F6FFF),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0A0E14),
                ),
                actions = {
                    // Running status indicator
                    if (uiState.isRunning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = Color(0xFF27D2BF),
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF141821),
                contentColor = Color(0xFFE5E5E5),
            ) {
                tabs.forEachIndexed { index, label ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = {
                            Icon(
                                when (index) {
                                    0 -> Icons.Default.Dashboard
                                    1 -> Icons.Default.Web
                                    2 -> Icons.Default.Folder
                                    3 -> Icons.Default.Terminal
                                    else -> Icons.Default.Settings
                                },
                                contentDescription = label,
                            )
                        },
                        label = { Text(label, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color(0xFF6F6FFF),
                            selectedTextColor = Color(0xFF6F6FFF),
                            unselectedIconColor = Color(0xFF52525B),
                            unselectedTextColor = Color(0xFF52525B),
                        )
                    )
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(Color(0xFF0A0E14))
        ) {
            // URL input bar (always visible except on settings)
            if (selectedTab != 4) {
                UrlInputBar(
                    url = urlText,
                    onUrlChange = { urlText = it },
                    isRunning = uiState.isRunning,
                    onStart = {
                        AppState.setConfig(uiState.config.copy(url = urlText))
                        crawlerManager.startCrawl(uiState.config.copy(url = urlText))
                    },
                    onStop = { crawlerManager.stopCrawl() },
                )
            }

            // Tab content
            when (selectedTab) {
                0 -> DashboardTab(uiState)
                1 -> PagesTab(uiState)
                2 -> FilesTab(uiState)
                3 -> LogsTab(uiState)
                4 -> SettingsTab(uiState, workersAIClient, crawlerManager)
            }
        }
    }
}

// ================================================================
// URL Input Bar
// ================================================================

@Composable
fun UrlInputBar(
    url: String,
    onUrlChange: (String) -> Unit,
    isRunning: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = url,
            onValueChange = onUrlChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text("Enter URL to crawl...", color = Color(0xFF52525B), fontSize = 13.sp) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Color(0xFF6F6FFF),
                unfocusedBorderColor = Color(0xFF2D3340),
                focusedContainerColor = Color(0xFF141821),
                unfocusedContainerColor = Color(0xFF141821),
                cursorColor = Color(0xFF6F6FFF),
                focusedTextColor = Color(0xFFE5E5E5),
                unfocusedTextColor = Color(0xFFE5E5E5),
            ),
            shape = RoundedCornerShape(12.dp),
            trailingIcon = {
                if (url.isNotEmpty()) {
                    IconButton(onClick = { onUrlChange("") }, modifier = Modifier.size(20.dp)) {
                        Icon(Icons.Default.Clear, "Clear", tint = Color(0xFF52525B), modifier = Modifier.size(16.dp))
                    }
                }
            }
        )
        Spacer(modifier = Modifier.width(12.dp))
        Button(
            onClick = if (isRunning) onStop else onStart,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRunning) Color(0xFFE8463A) else Color(0xFF6F6FFF),
                contentColor = Color.White,
            ),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.height(52.dp),
        ) {
            Icon(
                if (isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                contentDescription = if (isRunning) "Stop" else "Start",
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(if (isRunning) "Stop" else "Start", fontWeight = FontWeight.Bold)
        }
    }
}

// ================================================================
// Dashboard Tab
// ================================================================

@Composable
fun DashboardTab(uiState: KianaUiState) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }

        // Status card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF141821)),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (uiState.isRunning) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                            contentDescription = "Status",
                            tint = if (uiState.isRunning) Color(0xFF1DC981) else Color(0xFF52525B),
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (uiState.isRunning) "Crawling..." else "Idle",
                            fontSize = 13.sp,
                            color = if (uiState.isRunning) Color(0xFF1DC981) else Color(0xFF52525B),
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        // Stats grid
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatCard("Requests", uiState.stats.totalRequests.toString(), Icons.Default.Http, Color(0xFF6F6FFF), Modifier.weight(1f))
                StatCard("Success", uiState.stats.successful.toString(), Icons.Default.CheckCircle, Color(0xFF1DC981), Modifier.weight(1f))
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatCard("Failed", uiState.stats.failed.toString(), Icons.Default.Error, Color(0xFFE8463A), Modifier.weight(1f))
                StatCard("Files", uiState.files.size.toString(), Icons.Default.AttachFile, Color(0xFFEFAA17), Modifier.weight(1f))
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StatCard("Data", String.format("%.2f MB", uiState.stats.totalMB), Icons.Default.Storage, Color(0xFF27D2BF), Modifier.weight(1f))
                StatCard("Speed", String.format("%.1f r/s", uiState.stats.requestsPerSecond), Icons.Default.Speed, Color(0xFFA9AEFF), Modifier.weight(1f))
            }
        }

        // Elapsed time
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF141821)),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Schedule, "Time", tint = Color(0xFF52525B), modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("Elapsed Time", fontSize = 12.sp, color = Color(0xFF52525B))
                        Text(
                            formatDuration(uiState.stats.elapsedMs),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE5E5E5),
                        )
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Success Rate", fontSize = 12.sp, color = Color(0xFF52525B))
                        Text(
                            String.format("%.1f%%", uiState.stats.successRate),
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1DC981),
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
fun StatCard(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF141821)),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Icon(icon, label, tint = color, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(8.dp))
            Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE5E5E5))
            Text(label, fontSize = 11.sp, color = Color(0xFF52525B))
        }
    }
}

// ================================================================
// Pages Tab
// ================================================================

@Composable
fun PagesTab(uiState: KianaUiState) {
    if (uiState.pages.isEmpty()) {
        EmptyState("No pages crawled yet", Icons.Default.Web)
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }
        items(uiState.pages) { page ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF141821)),
                shape = RoundedCornerShape(12.dp),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (page.success) Icons.Default.CheckCircle else Icons.Default.Error,
                            contentDescription = "Status",
                            tint = if (page.success) Color(0xFF1DC981) else Color(0xFFE8463A),
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            page.title.ifEmpty { page.url },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFE5E5E5),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        page.url,
                        fontSize = 11.sp,
                        color = Color(0xFF52525B),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (page.success) {
                            InfoChip("${page.statusCode}", Color(0xFF6F6FFF))
                            InfoChip("${page.linksCount} links", Color(0xFFA9AEFF))
                            InfoChip("${page.contentLength} bytes", Color(0xFF52525B))
                            InfoChip("${page.fetchTimeMs}ms", Color(0xFF52525B))
                        } else {
                            InfoChip(page.error, Color(0xFFE8463A))
                        }
                    }
                    if (page.summary.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            page.summary,
                            fontSize = 12.sp,
                            color = Color(0xFFA1A1AA),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
fun InfoChip(text: String, color: Color) {
    Text(text, fontSize = 10.sp, color = color, fontFamily = FontFamily.Monospace)
}

// ================================================================
// Files Tab
// ================================================================

@Composable
fun FilesTab(uiState: KianaUiState) {
    if (uiState.files.isEmpty()) {
        EmptyState("No files extracted yet", Icons.Default.Folder)
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }
        items(uiState.files) { file ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF141821)),
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        when (file.type) {
                            "image" -> Icons.Default.Image
                            else -> Icons.Default.Description
                        },
                        contentDescription = file.type,
                        tint = Color(0xFFEFAA17),
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            file.filename,
                            fontSize = 13.sp,
                            color = Color(0xFFE5E5E5),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            file.url,
                            fontSize = 10.sp,
                            color = Color(0xFF52525B),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (file.size > 0) {
                        Text(formatBytes(file.size), fontSize = 11.sp, color = Color(0xFF52525B), fontFamily = FontFamily.Monospace)
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

// ================================================================
// Logs Tab
// ================================================================

@Composable
fun LogsTab(uiState: KianaUiState) {
    if (uiState.logs.isEmpty()) {
        EmptyState("No logs yet", Icons.Default.Terminal)
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }
        items(uiState.logs) { log ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            ) {
                Text(
                    formatTimestamp(log.timestamp),
                    fontSize = 10.sp,
                    color = Color(0xFF52525B),
                    fontFamily = FontFamily.Monospace,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    when (log.level) {
                        LogLevel.DEBUG -> "DBG"
                        LogLevel.INFO -> "INF"
                        LogLevel.WARN -> "WRN"
                        LogLevel.ERROR -> "ERR"
                    },
                    fontSize = 10.sp,
                    color = when (log.level) {
                        LogLevel.DEBUG -> Color(0xFF52525B)
                        LogLevel.INFO -> Color(0xFF6F6FFF)
                        LogLevel.WARN -> Color(0xFFEFAA17)
                        LogLevel.ERROR -> Color(0xFFE8463A)
                    },
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.width(8.dp))
                if (log.module.isNotEmpty()) {
                    Text("[${log.module}]", fontSize = 10.sp, color = Color(0xFF52525B), fontFamily = FontFamily.Monospace)
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Text(
                    log.message,
                    fontSize = 11.sp,
                    color = Color(0xFFA1A1AA),
                    fontFamily = FontFamily.Monospace,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

// ================================================================
// Settings Tab
// ================================================================

@Composable
fun SettingsTab(
    uiState: KianaUiState,
    workersAIClient: WorkersAIClient,
    crawlerManager: CrawlerManager,
) {
    var workerUrl by remember { mutableStateOf(uiState.config.cloudflareWorkerUrl) }
    var apiToken by remember { mutableStateOf(uiState.config.cloudflareApiToken) }
    var maxDepth by remember { mutableStateOf(uiState.config.maxDepth) }
    var maxPages by remember { mutableStateOf(uiState.config.maxPages) }
    var useAI by remember { mutableStateOf(uiState.config.useAIAnalysis) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Cloudflare Configuration", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6F6FFF))
        }
        item {
            OutlinedTextField(
                value = workerUrl,
                onValueChange = { workerUrl = it },
                label = { Text("Worker URL", fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                colors = outTextFieldColors(),
                shape = RoundedCornerShape(12.dp),
            )
        }
        item {
            OutlinedTextField(
                value = apiToken,
                onValueChange = { apiToken = it },
                label = { Text("API Token", fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                colors = outTextFieldColors(),
                shape = RoundedCornerShape(12.dp),
            )
        }
        item {
            Button(
                onClick = {
                    workersAIClient.configure(workerUrl, apiToken)
                    crawlerManager.setCloudflareConfig(workerUrl, apiToken)
                    AppState.setConfig(uiState.config.copy(
                        cloudflareWorkerUrl = workerUrl,
                        cloudflareApiToken = apiToken,
                    ))
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6F6FFF)),
            ) {
                Text("Save Configuration")
            }
        }
        item { Divider(color = Color(0xFF2D3340)) }
        item {
            Text("Crawl Settings", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF6F6FFF))
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Max Depth", fontSize = 13.sp, color = Color(0xFFE5E5E5))
                Text("$maxDepth", fontSize = 13.sp, color = Color(0xFF6F6FFF), fontWeight = FontWeight.Bold)
            }
            Slider(
                value = maxDepth.toFloat(),
                onValueChange = { maxDepth = it.toInt() },
                valueRange = 1f..10f,
                steps = 8,
                onValueChangeFinished = {
                    AppState.setConfig(AppState.uiState.value.config.copy(maxDepth = maxDepth))
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color(0xFF6F6FFF),
                    activeTrackColor = Color(0xFF6F6FFF),
                )
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Max Pages", fontSize = 13.sp, color = Color(0xFFE5E5E5))
                Text("$maxPages", fontSize = 13.sp, color = Color(0xFF6F6FFF), fontWeight = FontWeight.Bold)
            }
            Slider(
                value = maxPages.toFloat(),
                onValueChange = { maxPages = it.toInt() },
                valueRange = 10f..5000f,
                onValueChangeFinished = {
                    AppState.setConfig(AppState.uiState.value.config.copy(maxPages = maxPages))
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color(0xFF6F6FFF),
                    activeTrackColor = Color(0xFF6F6FFF),
                )
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("AI Analysis", fontSize = 13.sp, color = Color(0xFFE5E5E5))
                    Text("Summarize and classify crawled pages", fontSize = 11.sp, color = Color(0xFF52525B))
                }
                Switch(
                    checked = useAI,
                    onCheckedChange = {
                        useAI = it
                        AppState.setConfig(AppState.uiState.value.config.copy(useAIAnalysis = it))
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF6F6FFF),
                        checkedTrackColor = Color(0xFF3C2ECA),
                    )
                )
            }
        }
    }
}

@Composable
private fun outTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Color(0xFF6F6FFF),
    unfocusedBorderColor = Color(0xFF2D3340),
    focusedContainerColor = Color(0xFF141821),
    unfocusedContainerColor = Color(0xFF141821),
    cursorColor = Color(0xFF6F6FFF),
    focusedTextColor = Color(0xFFE5E5E5),
    unfocusedTextColor = Color(0xFFE5E5E5),
    focusedLabelColor = Color(0xFF6F6FFF),
    unfocusedLabelColor = Color(0xFF52525B),
)

// ================================================================
// Helpers
// ================================================================

@Composable
fun EmptyState(message: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, message, tint = Color(0xFF2D3340), modifier = Modifier.size(48.dp))
            Spacer(modifier = Modifier.height(12.dp))
            Text(message, fontSize = 13.sp, color = Color(0xFF52525B))
        }
    }
}

// FIX C-5: Renamed to avoid platform declaration clash (both were formatTime(Long))
fun formatDuration(ms: Long): String {
    val seconds = ms / 1000
    val mins = seconds / 60
    val secs = seconds % 60
    return if (mins > 0) "${mins}m ${secs}s" else "${secs}s"
}

fun formatTimestamp(timestamp: Long): String {
    val date = java.util.Date(timestamp)
    val sdf = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
    return sdf.format(date)
}

fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1024 * 1024 -> String.format("%.1f MB", bytes.toDouble() / (1024 * 1024))
        bytes >= 1024 -> String.format("%.1f KB", bytes.toDouble() / 1024)
        else -> "$bytes B"
    }
}
