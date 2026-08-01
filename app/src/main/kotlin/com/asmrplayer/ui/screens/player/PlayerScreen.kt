package com.asmrplayer.ui.screens.player

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.asmrplayer.data.db.entity.MediaType
import com.asmrplayer.ui.components.EqualizerPanel
import com.asmrplayer.ui.components.SleepTimerDialog
import com.asmrplayer.ui.components.WaveformVisualizer
import com.asmrplayer.util.FormatUtils

@OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen(
    onNavigateBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val dialogState by viewModel.dialogState.collectAsStateWithLifecycle()
    val playerState = uiState.playerState

    var showSpeedControl by remember { mutableStateOf(false) }
    var showBookmarkDialog by remember { mutableStateOf(false) }
    var showClipDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surface,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onNavigateBack) {
                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Back", modifier = Modifier.size(32.dp))
                }
                Text(
                    text = "再生中",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                IconButton(onClick = { viewModel.showQueue() }) {
                    Icon(Icons.Filled.QueueMusic, contentDescription = "Queue")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Cover art
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                playerState.currentMediaItem?.coverArtUri?.let { uri ->
                    AsyncImage(
                        model = uri,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } ?: run {
                    Icon(
                        imageVector = if (playerState.currentMediaItem?.mediaType == MediaType.VIDEO)
                            Icons.Filled.VideoFile else Icons.Filled.AudioFile,
                        contentDescription = null,
                        modifier = Modifier.size(80.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.5f)
                    )
                }

                // Sleep timer overlay
                if (uiState.sleepTimerState.isActive) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.7f))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Bedtime, contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = FormatUtils.formatDuration(uiState.sleepTimerState.remainingMs),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Title and artist
            Text(
                text = playerState.currentMediaItem?.title ?: "No media",
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (playerState.currentMediaItem?.artist?.isNotEmpty() == true) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = playerState.currentMediaItem.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Waveform visualizer
            WaveformVisualizer(
                progress = if (playerState.durationMs > 0)
                    playerState.positionMs.toFloat() / playerState.durationMs else 0f,
                isPlaying = playerState.isPlaying,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Progress bar
            Slider(
                value = if (playerState.durationMs > 0)
                    playerState.positionMs.toFloat() / playerState.durationMs else 0f,
                onValueChange = { fraction ->
                    viewModel.seekTo((fraction * playerState.durationMs).toLong())
                },
                modifier = Modifier.fillMaxWidth(),
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary
                )
            )

            // Time labels
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = FormatUtils.formatDuration(playerState.positionMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = FormatUtils.formatDuration(playerState.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Main controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.cycleRepeatMode() }) {
                    Icon(
                        imageVector = when (playerState.repeatMode) {
                            com.asmrplayer.player.RepeatMode.OFF -> Icons.Filled.Repeat
                            com.asmrplayer.player.RepeatMode.ALL -> Icons.Filled.Repeat
                            com.asmrplayer.player.RepeatMode.ONE -> Icons.Filled.RepeatOne
                        },
                        contentDescription = "Repeat",
                        tint = if (playerState.repeatMode == com.asmrplayer.player.RepeatMode.OFF)
                            MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }

                IconButton(onClick = { viewModel.skipToPrevious() }) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous",
                        modifier = Modifier.size(40.dp))
                }

                FilledIconButton(
                    onClick = { viewModel.togglePlayPause() },
                    modifier = Modifier.size(64.dp),
                    shape = RoundedCornerShape(50)
                ) {
                    Icon(
                        imageVector = if (playerState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = "Play/Pause",
                        modifier = Modifier.size(36.dp)
                    )
                }

                IconButton(onClick = { viewModel.skipToNext() }) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next",
                        modifier = Modifier.size(40.dp))
                }

                IconButton(onClick = { viewModel.toggleShuffle() }) {
                    Icon(
                        Icons.Filled.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (playerState.isShuffleOn)
                            MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // ASMR feature buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                // Sleep timer
                FeatureButton(
                    icon = Icons.Filled.Bedtime,
                    label = "スリープ",
                    isActive = uiState.sleepTimerState.isActive,
                    onClick = { viewModel.showSleepTimerDialog() }
                )

                // Equalizer
                FeatureButton(
                    icon = Icons.Filled.GraphicEq,
                    label = "EQ",
                    isActive = uiState.equalizerState.isEnabled,
                    onClick = { viewModel.showEqualizerPanel() }
                )

                // A-B Loop
                FeatureButton(
                    icon = Icons.Filled.Loop,
                    label = "ABループ",
                    isActive = uiState.abLoopState.isActive,
                    onClick = { viewModel.toggleABLoop() }
                )

                // Bookmark
                FeatureButton(
                    icon = Icons.Filled.Bookmark,
                    label = "ブックマーク",
                    isActive = false,
                    onClick = { showBookmarkDialog = true }
                )

                // Speed
                FeatureButton(
                    icon = Icons.Filled.Speed,
                    label = FormatUtils.formatSpeed(playerState.playbackSpeed),
                    isActive = playerState.playbackSpeed != 1.0f,
                    onClick = { showSpeedControl = !showSpeedControl }
                )
            }

            // A-B Loop controls
            AnimatedVisibility(visible = uiState.abLoopState.isSettingA || uiState.abLoopState.isSettingB) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = if (uiState.abLoopState.isSettingA) "A地点を設定中..."
                                   else "B地点を設定中...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row {
                            TextButton(onClick = { viewModel.setABLoopPointA() }) {
                                Text("A: ${FormatUtils.formatDuration(uiState.abLoopState.pointA)}")
                            }
                            TextButton(onClick = { viewModel.setABLoopPointB() }) {
                                Text("B: ${FormatUtils.formatDuration(uiState.abLoopState.pointB)}")
                            }
                            TextButton(onClick = { viewModel.resetABLoop() }) {
                                Text("リセット")
                            }
                        }
                    }
                }
            }

            // Speed control
            AnimatedVisibility(visible = showSpeedControl) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text("再生速度", style = MaterialTheme.typography.labelMedium)
                        Spacer(modifier = Modifier.height(8.dp))
                        val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            speeds.forEach { speed ->
                                FilterChip(
                                    selected = playerState.playbackSpeed == speed,
                                    onClick = { viewModel.setPlaybackSpeed(speed) },
                                    label = { Text(FormatUtils.formatSpeed(speed)) }
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Clip creation
            OutlinedButton(
                onClick = { showClipDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.ContentCut, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("クリップ作成")
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    // Sleep Timer Dialog
    if (dialogState.showSleepTimerDialog) {
        SleepTimerDialog(
            sleepTimerState = uiState.sleepTimerState,
            onSetTimer = { viewModel.setSleepTimer(it) },
            onCancelTimer = { viewModel.cancelSleepTimer() },
            onDismiss = { viewModel.dismissSleepTimerDialog() }
        )
    }

    // Equalizer Panel (Bottom Sheet)
    if (dialogState.showEqualizerPanel) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.dismissEqualizerPanel() }
        ) {
            EqualizerPanel(
                equalizerState = uiState.equalizerState,
                presets = viewModel.equalizerPresets,
                currentPresetIndex = uiState.equalizerState.presetIndex,
                onPresetSelected = { viewModel.setEqualizerPreset(it) },
                onBandLevelChanged = { band, level -> viewModel.setBandLevel(band, level) },
                onBassBoostChanged = { viewModel.setBassBoost(it) },
                onVirtualizerChanged = { viewModel.setVirtualizer(it) },
                onToggle = { viewModel.toggleEqualizer(it) }
            )
        }
    }

    // Queue Bottom Sheet
    if (dialogState.showQueue) {
        ModalBottomSheet(onDismissRequest = { viewModel.dismissQueue() }) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("再生キュー", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn {
                    items(playerState.queue.withIndex().toList()) { (index, item) ->
                        ListItem(
                            headlineContent = { Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = { Text(item.artist, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingContent = {
                                Text("${index + 1}", style = MaterialTheme.typography.bodySmall)
                            },
                            trailingContent = {
                                IconButton(onClick = { viewModel.removeQueueItem(index) }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove")
                                }
                            },
                            modifier = Modifier.clickable { viewModel.playQueueItem(index) }
                        )
                    }
                }
            }
        }
    }

    // Bookmark Dialog
    if (showBookmarkDialog) {
        var bookmarkLabel by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBookmarkDialog = false },
            title = { Text("ブックマーク") },
            text = {
                Column {
                    if (dialogState.bookmarks.isNotEmpty()) {
                        dialogState.bookmarks.forEach { bookmark ->
                            ListItem(
                                headlineContent = { Text(bookmark.label) },
                                supportingContent = { Text(FormatUtils.formatDuration(bookmark.positionMs)) },
                                modifier = Modifier.clickable { viewModel.seekToBookmark(bookmark.positionMs) },
                                trailingContent = {
                                    IconButton(onClick = { viewModel.deleteBookmark(bookmark.id) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete")
                                    }
                                }
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    }
                    OutlinedTextField(
                        value = bookmarkLabel,
                        onValueChange = { bookmarkLabel = it },
                        label = { Text("ブックマーク名") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (bookmarkLabel.isNotBlank()) {
                        viewModel.addBookmark(bookmarkLabel)
                        bookmarkLabel = ""
                    }
                }) { Text("追加") }
            },
            dismissButton = {
                TextButton(onClick = { showBookmarkDialog = false }) { Text("閉じる") }
            }
        )
    }

    // Clip Dialog
    if (showClipDialog) {
        var clipTitle by remember { mutableStateOf("") }
        var clipStart by remember { mutableStateOf("") }
        var clipEnd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showClipDialog = false },
            title = { Text("クリップ作成") },
            text = {
                Column {
                    OutlinedTextField(
                        value = clipTitle,
                        onValueChange = { clipTitle = it },
                        label = { Text("クリップ名") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row {
                        OutlinedTextField(
                            value = clipStart,
                            onValueChange = { clipStart = it },
                            label = { Text("開始 (mm:ss)") },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedTextField(
                            value = clipEnd,
                            onValueChange = { clipEnd = it },
                            label = { Text("終了 (mm:ss)") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val start = FormatUtils.parseTimeString(clipStart) ?: 0L
                    val end = FormatUtils.parseTimeString(clipEnd) ?: playerState.durationMs
                    if (clipTitle.isNotBlank() && start < end) {
                        viewModel.createClip(clipTitle, start, end)
                        showClipDialog = false
                    }
                }) { Text("作成") }
            },
            dismissButton = {
                TextButton(onClick = { showClipDialog = false }) { Text("キャンセル") }
            }
        )
    }
}

@Composable
private fun FeatureButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isActive) MaterialTheme.colorScheme.primary
                   else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isActive) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
