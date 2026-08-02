package com.asmrplayer.ui.background

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 背景渲染器。在所有内容之后方绘制一张全屏背景图片，并应用模糊、偏移、缩放、亮度等效果。
 *
 * - 模糊：API 31+ 使用 [android.graphics.RenderEffect]（硬件加速），低版本使用
 *   [BackgroundManager.applyGaussianBlur] 软件模糊回退。
 * - 亮度：通过 [ColorFilter] 颜色矩阵实现，兼容所有 API。
 * - 偏移 / 缩放：通过 [Modifier.offset] 与 [Modifier.graphicsLayer] 实现。
 *
 * 该组合函数应当放置在界面最底层（例如 `Box` 的第一个子项），使其位于所有内容之后。
 *
 * @param manager 背景管理器
 * @param modifier 修饰符
 */
@Composable
fun BackgroundRenderer(
    manager: BackgroundManager,
    modifier: Modifier = Modifier
) {
    val settings by manager.settings.collectAsState()
    val bitmap by manager.currentBitmap.collectAsState()
    val context = LocalContext.current

    // 当图片 URI 变化时重新加载位图（含首次加载默认资源背景）
    LaunchedEffect(settings.imageUri) {
        val loaded = manager.loadBitmap(settings.imageUri)
        if (loaded != null) {
            manager.setCurrentBitmap(loaded)
        }
    }

    // 亮度颜色滤镜（兼容所有 API）
    val brightnessFilter = remember(settings.brightness) {
        ColorFilter.colorMatrix(ColorMatrix(manager.brightnessColorMatrix(settings.brightness)))
    }

    // API 31+ 的硬件模糊 RenderEffect（转成 Compose 的 RenderEffect）
    val composeBlurEffect = remember(settings.blurRadius) {
        manager.createBlurRenderEffect(settings.blurRadius)?.asComposeRenderEffect()
    }

    // API < 31 时使用软件模糊回退：在后台线程计算模糊位图
    val displayBitmap by produceState<Bitmap?>(initialValue = bitmap, bitmap, settings.blurRadius) {
        val src = bitmap
        value = if (src != null &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            settings.blurRadius > 0f
        ) {
            withContext(Dispatchers.Default) {
                manager.applyGaussianBlur(src, settings.blurRadius)
            }
        } else {
            src
        }
    }

    // 背景未启用或未加载时的回退渐变
    val fallbackBrush = Brush.verticalGradient(
        listOf(Color.Black, MaterialTheme.colorScheme.surfaceVariant)
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()

        // 回退底色，保证缩放/偏移产生的空白区域不会透出底层
        Box(modifier = Modifier.fillMaxSize().background(fallbackBrush))

        if (settings.isBackgroundEnabled && displayBitmap != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(displayBitmap)
                    .crossfade(false)
                    .build(),
                contentDescription = "背景图片",
                contentScale = ContentScale.Crop,
                colorFilter = brightnessFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = settings.scale
                        scaleY = settings.scale
                        renderEffect = composeBlurEffect
                    }
                    .offset {
                        IntOffset(
                            (settings.offsetX * widthPx).roundToInt(),
                            (settings.offsetY * heightPx).roundToInt()
                        )
                    }
            )
        }
    }
}
