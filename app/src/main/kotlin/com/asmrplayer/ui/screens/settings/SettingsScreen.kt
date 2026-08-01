package com.asmrplayer.ui.screens.settings

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.asmrplayer.BuildConfig
import com.asmrplayer.ui.theme.ThemeMode
import com.asmrplayer.util.FormatUtils

private val THEME_OPTIONS = listOf(
    ThemeMode.DARK to "ダーク",
    ThemeMode.LIGHT to "ライト",
    ThemeMode.SYSTEM to "システム"
)

private val SEEK_OPTIONS = listOf(
    5000 to "5秒",
    10000 to "10秒",
    15000 to "15秒",
    30000 to "30秒"
)

// Indexes mirror EqualizerManager.presets so the persisted Int stays in sync.
private val EQUALIZER_PRESETS = listOf(
    "フラット",
    "低音ブースト",
    "ボーカル",
    "ASMRソフト",
    "ASMRディープ",
    "スリープ"
)

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.error) {
        uiState.error?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearError()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("設定", style = MaterialTheme.typography.titleLarge) })
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // --- Appearance ---
            item { SectionHeader("外観") }

            item {
                ListItem(
                    leadingContent = { Icon(Icons.Filled.Brightness6, contentDescription = null) },
                    headlineContent = { Text("テーマ") },
                    supportingContent = {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            THEME_OPTIONS.forEachIndexed { index, (mode, label) ->
                                SegmentedButton(
                                    selected = uiState.themeMode == mode,
                                    onClick = { viewModel.setThemeMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = THEME_OPTIONS.size
                                    )
                                ) {
                                    Text(label)
                                }
                            }
                        }
                    }
                )
            }

            item {
                val supportsDynamicColor = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                ListItem(
                    leadingContent = { Icon(Icons.Filled.Palette, contentDescription = null) },
                    headlineContent = { Text("ダイナミックカラー") },
                    supportingContent = {
                        Text(
                            if (supportsDynamicColor) "壁紙の色からテーマを生成します"
                            else "Android 12以降でのみ利用できます"
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = uiState.dynamicColor,
                            onCheckedChange = viewModel::setDynamicColor,
                            enabled = supportsDynamicColor
                        )
                    }
                )
            }

            // --- Playback ---
            item { SectionHeader("再生") }

            item {
                ListItem(
                    leadingContent = { Icon(Icons.Filled.PlayCircle, contentDescription = null) },
                    headlineContent = { Text("連続再生") },
                    supportingContent = { Text("アプリ起動時に前回の再生を再開します") },
                    trailingContent = {
                        Switch(
                            checked = uiState.continuePlayback,
                            onCheckedChange = viewModel::setContinuePlayback
                        )
                    }
                )
            }

            item {
                SliderSettingItem(
                    icon = Icons.Filled.Speed,
                    title = "デフォルト再生速度",
                    valueText = FormatUtils.formatSpeed(uiState.defaultSpeed),
                    value = uiState.defaultSpeed,
                    valueRange = 0.25f..2.0f,
                    steps = 6, // 0.25 increments: 0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0
                    onValueChangeFinished = viewModel::setDefaultSpeed
                )
            }

            item {
                ListItem(
                    leadingContent = { Icon(Icons.Filled.FastForward, contentDescription = null) },
                    headlineContent = { Text("シーク間隔") },
                    supportingContent = {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SEEK_OPTIONS.forEachIndexed { index, (ms, label) ->
                                SegmentedButton(
                                    selected = uiState.seekIncrement == ms,
                                    onClick = { viewModel.setSeekIncrement(ms) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = SEEK_OPTIONS.size
                                    )
                                ) {
                                    Text(label)
                                }
                            }
                        }
                    }
                )
            }

            // --- Audio ---
            item { SectionHeader("音声") }

            item {
                EqualizerPresetItem(
                    selectedIndex = uiState.equalizerPreset,
                    onSelect = viewModel::setEqualizerPreset
                )
            }

            item {
                SliderSettingItem(
                    icon = Icons.Filled.GraphicEq,
                    title = "フェード時間",
                    valueText = formatFadeDuration(uiState.fadeDuration),
                    value = uiState.fadeDuration.toFloat(),
                    valueRange = 0f..5000f,
                    steps = 9, // 500ms increments: 0, 500, ..., 5000
                    onValueChangeFinished = { viewModel.setFadeDuration(it.toInt()) }
                )
            }

            // --- Privacy ---
            item { SectionHeader("プライバシー") }

            item {
                ListItem(
                    leadingContent = { Icon(Icons.Filled.Lock, contentDescription = null) },
                    headlineContent = { Text("プライバシーロック") },
                    supportingContent = { Text("ロック画面でジャケット画像を非表示にします") },
                    trailingContent = {
                        Switch(
                            checked = uiState.privacyLock,
                            onCheckedChange = viewModel::setPrivacyLock
                        )
                    }
                )
            }

            // --- About ---
            item { SectionHeader("このアプリについて") }

            item {
                ListItem(
                    leadingContent = { Icon(Icons.Filled.Info, contentDescription = null) },
                    headlineContent = { Text("ASMR Player") },
                    supportingContent = {
                        Text("バージョン ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    }
                )
            }

            item {
                ListItem(
                    leadingContent = { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null) },
                    headlineContent = { Text("概要") },
                    supportingContent = {
                        Text(
                            "ASMR作品を快適に聴くためのプレイヤーアプリです。" +
                                "スリープタイマーやA-Bループ、イコライザーなどに対応しています。"
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 72.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
    )
}

@Composable
private fun SliderSettingItem(
    icon: ImageVector,
    title: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChangeFinished: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    // Local state keeps the thumb responsive without writing to DataStore on every drag tick.
    var sliderValue by remember(value) { mutableFloatStateOf(value) }

    ListItem(
        modifier = modifier,
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = sliderValue,
                    onValueChange = { sliderValue = it },
                    onValueChangeFinished = { onValueChangeFinished(sliderValue) },
                    valueRange = valueRange,
                    steps = steps,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    )
}

@Composable
private fun EqualizerPresetItem(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val safeIndex = selectedIndex.coerceIn(0, EQUALIZER_PRESETS.lastIndex)
    val currentName = EQUALIZER_PRESETS.getOrElse(safeIndex) { EQUALIZER_PRESETS.first() }

    ListItem(
        modifier = modifier,
        leadingContent = { Icon(Icons.Filled.Equalizer, contentDescription = null) },
        headlineContent = { Text("イコライザープリセット") },
        supportingContent = { Text(currentName) },
        trailingContent = {
            // Wrapping in a Box anchor keeps the dropdown aligned to the trailing icon.
            Box(modifier = Modifier.clickable { expanded = true }) {
                Icon(
                    Icons.Filled.ArrowDropDown,
                    contentDescription = "プリセットを選択",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    EQUALIZER_PRESETS.forEachIndexed { index, name ->
                        DropdownMenuItem(
                            text = { Text(name) },
                            onClick = {
                                onSelect(index)
                                expanded = false
                            }
                        )
                    }
                }
            }
        }
    )
}

private fun formatFadeDuration(ms: Int): String =
    if (ms <= 0) "オフ" else String.format(java.util.Locale.getDefault(), "%.1f秒", ms / 1000.0)
