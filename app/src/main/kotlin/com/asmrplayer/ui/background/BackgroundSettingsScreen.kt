package com.asmrplayer.ui.background

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * 背景设置界面。
 *
 * 提供背景开关、模糊半径、X/Y 偏移、缩放、亮度等滑块控件，以及选择自定义背景、
 * 重置默认背景、裁剪图片等按钮。所有控件实时更新 [BackgroundManager]。
 *
 * @param manager 背景管理器
 * @param modifier 修饰符
 * @param onClose 关闭/返回回调
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackgroundSettingsScreen(
    manager: BackgroundManager,
    modifier: Modifier = Modifier,
    onClose: () -> Unit = {}
) {
    val settings by manager.settings.collectAsState()
    var showCropDialog by remember { mutableStateOf(false) }

    // 从图库选择图片
    val pickLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            manager.setImageUri(uri.toString())
        }
    }

    if (showCropDialog) {
        ImageCropDialog(
            manager = manager,
            onCrop = { bitmap ->
                manager.setCurrentBitmap(bitmap)
                showCropDialog = false
            },
            onDismiss = { showCropDialog = false }
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("背景设置") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "返回"
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(paddingValues)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 启用开关
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("启用背景", style = MaterialTheme.typography.bodyLarge)
                Switch(
                    checked = settings.isBackgroundEnabled,
                    onCheckedChange = { manager.setEnabled(it) }
                )
            }

            HorizontalDivider()

            // 模糊半径 0-25
            SettingSlider(
                label = "模糊半径",
                value = settings.blurRadius,
                valueRange = 0f..25f,
                valueText = String.format("%.1f", settings.blurRadius),
                onValueChange = { manager.setBlurRadius(it) }
            )

            // 水平偏移 0-1
            SettingSlider(
                label = "水平偏移",
                value = settings.offsetX,
                valueRange = 0f..1f,
                valueText = String.format("%.2f", settings.offsetX),
                onValueChange = { manager.setOffsetX(it) }
            )

            // 垂直偏移 0-1
            SettingSlider(
                label = "垂直偏移",
                value = settings.offsetY,
                valueRange = 0f..1f,
                valueText = String.format("%.2f", settings.offsetY),
                onValueChange = { manager.setOffsetY(it) }
            )

            // 缩放 0.5-3.0
            SettingSlider(
                label = "缩放",
                value = settings.scale,
                valueRange = 0.5f..3.0f,
                valueText = String.format("%.2fx", settings.scale),
                onValueChange = { manager.setScale(it) }
            )

            // 亮度 0-1
            SettingSlider(
                label = "亮度",
                value = settings.brightness,
                valueRange = 0f..1f,
                valueText = "${(settings.brightness * 100).toInt()}%",
                onValueChange = { manager.setBrightness(it) }
            )

            HorizontalDivider()

            // 选择自定义背景
            Button(
                onClick = {
                    pickLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Image, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("选择背景图片")
            }

            // 裁剪图片
            OutlinedButton(
                onClick = { showCropDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Crop, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("裁剪图片")
            }

            // 重置默认背景
            OutlinedButton(
                onClick = { manager.resetToDefault() },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("重置默认背景")
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * 带标签与当前数值的设置滑块。
 */
@Composable
private fun SettingSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange
        )
    }
}
