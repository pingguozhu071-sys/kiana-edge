package com.asmrplayer.ui.background

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.min
import kotlin.math.roundToInt

/** 裁剪宽高比选项 */
enum class CropAspectRatio(val label: String, val w: Int, val h: Int) {
    FREE("自由", 0, 0),
    R9_16("9:16", 9, 16),
    R1_1("1:1", 1, 1),
    R3_4("3:4", 3, 4)
}

/** 裁剪框四角 */
private enum class CropCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

/** 归一化（0-1）裁剪矩形 */
private data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    fun centerX() = (left + right) / 2f
    fun centerY() = (top + bottom) / 2f
}

/** 将裁剪矩形限制在 [0,1] 内，并保证最小尺寸 */
private fun clampRect(r: NormRect, minSize: Float = 0.05f): NormRect {
    var left = r.left.coerceIn(0f, 1f)
    var right = r.right.coerceIn(0f, 1f)
    var top = r.top.coerceIn(0f, 1f)
    var bottom = r.bottom.coerceIn(0f, 1f)
    if (right - left < minSize) {
        if (left + minSize <= 1f) right = left + minSize else left = (right - minSize).coerceAtLeast(0f)
    }
    if (bottom - top < minSize) {
        if (top + minSize <= 1f) bottom = top + minSize else top = (bottom - minSize).coerceAtLeast(0f)
    }
    return NormRect(left, top, right, bottom)
}

/** 按指定宽高比调整裁剪矩形（保持中心，并尽量不超出边界） */
private fun applyAspect(r: NormRect, ratio: CropAspectRatio, bw: Int, bh: Int): NormRect {
    if (ratio == CropAspectRatio.FREE || bw <= 0 || bh <= 0) return clampRect(r)
    val w = ratio.w.toFloat()
    val h = ratio.h.toFloat()
    val cx = r.centerX()
    val cy = r.centerY()
    var normW = r.width.coerceAtLeast(0.05f)
    // normW * bw / (normH * bh) = w / h  =>  normH = normW * bw * h / (w * bh)
    var normH = normW * bw * h / (w * bh)
    if (normH > 1f) {
        normH = 1f
        normW = normH * w * bh / (bw * h)
    }
    if (normW > 1f) {
        normW = 1f
        normH = normW * bw * h / (w * bh)
    }
    var left = cx - normW / 2f
    var right = cx + normW / 2f
    var top = cy - normH / 2f
    var bottom = cy + normH / 2f
    if (left < 0f) { right -= left; left = 0f }
    if (right > 1f) { left -= (right - 1f); right = 1f }
    if (top < 0f) { bottom -= top; top = 0f }
    if (bottom > 1f) { top -= (bottom - 1f); bottom = 1f }
    return NormRect(
        left.coerceIn(0f, 1f),
        top.coerceIn(0f, 1f),
        right.coerceIn(0f, 1f),
        bottom.coerceIn(0f, 1f)
    )
}

/** 拖动某个角时调整裁剪矩形（对角固定；固定宽高比时由水平方向驱动尺寸） */
private fun resizeCorner(
    rect: NormRect,
    corner: CropCorner,
    dxNorm: Float,
    dyNorm: Float,
    ratio: CropAspectRatio,
    bw: Int,
    bh: Int,
    minSize: Float = 0.05f
): NormRect {
    val aspect = ratio != CropAspectRatio.FREE && bw > 0 && bh > 0
    val raw = when (corner) {
        CropCorner.TOP_LEFT -> {
            val newLeft = rect.left + dxNorm
            if (aspect) {
                val wN = (rect.right - newLeft).coerceAtLeast(minSize)
                val hN = wN * bw * ratio.h / (ratio.w * bh)
                NormRect(rect.right - wN, rect.bottom - hN, rect.right, rect.bottom)
            } else {
                NormRect(newLeft, rect.top + dyNorm, rect.right, rect.bottom)
            }
        }
        CropCorner.TOP_RIGHT -> {
            val newRight = rect.right + dxNorm
            if (aspect) {
                val wN = (newRight - rect.left).coerceAtLeast(minSize)
                val hN = wN * bw * ratio.h / (ratio.w * bh)
                NormRect(rect.left, rect.top, rect.left + wN, rect.top + hN)
            } else {
                NormRect(rect.left, rect.top + dyNorm, newRight, rect.bottom)
            }
        }
        CropCorner.BOTTOM_LEFT -> {
            val newLeft = rect.left + dxNorm
            if (aspect) {
                val wN = (rect.right - newLeft).coerceAtLeast(minSize)
                val hN = wN * bw * ratio.h / (ratio.w * bh)
                NormRect(rect.right - wN, rect.top, rect.right, rect.top + hN)
            } else {
                NormRect(newLeft, rect.top, rect.right, rect.bottom + dyNorm)
            }
        }
        CropCorner.BOTTOM_RIGHT -> {
            val newRight = rect.right + dxNorm
            if (aspect) {
                val wN = (newRight - rect.left).coerceAtLeast(minSize)
                val hN = wN * bw * ratio.h / (ratio.w * bh)
                NormRect(rect.left, rect.top, rect.left + wN, rect.top + hN)
            } else {
                NormRect(rect.left, rect.top, newRight, rect.bottom + dyNorm)
            }
        }
    }
    return clampRect(raw, minSize)
}

/**
 * 背景图片裁剪对话框。
 *
 * 显示当前背景图片，叠加一个可拖拽、可缩放的裁剪框，支持自由、9:16、1:1、3:4 宽高比。
 * 确认后通过 [onCrop] 返回裁剪后的 [Bitmap]。
 *
 * @param manager 背景管理器（用于加载图片与保存裁剪区域）
 * @param onCrop 裁剪完成回调，返回裁剪后的位图
 * @param onDismiss 关闭对话框回调
 */
@Composable
fun ImageCropDialog(
    manager: BackgroundManager,
    onCrop: (Bitmap) -> Unit,
    onDismiss: () -> Unit
) {
    val bitmapState by manager.currentBitmap.collectAsState()
    val bitmap = bitmapState

    // 若当前没有位图，则加载
    LaunchedEffect(bitmapState) {
        if (bitmapState == null) {
            manager.loadBitmap()
        }
    }

    var rect by remember { mutableStateOf(NormRect(0.1f, 0.1f, 0.9f, 0.9f)) }
    var selectedRatio by remember { mutableStateOf(CropAspectRatio.FREE) }

    val bw = bitmap?.width ?: 0
    val bh = bitmap?.height ?: 0

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.85f),
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 6.dp,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "裁剪背景图片",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(12.dp))

                // 裁剪区域
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black)
                ) {
                    val density = LocalDensity.current
                    val boxW = constraints.maxWidth.toFloat()
                    val boxH = constraints.maxHeight.toFloat()

                    if (bitmap != null && bw > 0 && bh > 0) {
                        val scaleFit = min(boxW / bw, boxH / bh)
                        val dispW = bw * scaleFit
                        val dispH = bh * scaleFit
                        val imgLeft = (boxW - dispW) / 2f
                        val imgTop = (boxH - dispH) / 2f

                        // 图片
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )

                        // 暗色遮罩 + 裁剪框边框
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val l = imgLeft + rect.left * dispW
                            val t = imgTop + rect.top * dispH
                            val r = imgLeft + rect.right * dispW
                            val b = imgTop + rect.bottom * dispH
                            val dim = Color.Black.copy(alpha = 0.5f)
                            drawRect(dim, topLeft = Offset(0f, 0f), size = Size(size.width, t))
                            drawRect(dim, topLeft = Offset(0f, b), size = Size(size.width, size.height - b))
                            drawRect(dim, topLeft = Offset(0f, t), size = Size(l, b - t))
                            drawRect(dim, topLeft = Offset(r, t), size = Size(size.width - r, b - t))
                            drawRect(
                                color = Color.White,
                                topLeft = Offset(l, t),
                                size = Size(r - l, b - t),
                                style = Stroke(width = 3.dp.toPx())
                            )
                        }

                        val lPx = imgLeft + rect.left * dispW
                        val tPx = imgTop + rect.top * dispH
                        val rPx = imgLeft + rect.right * dispW
                        val bPx = imgTop + rect.bottom * dispH
                        val handleSize = 24.dp
                        val handleSizePx = with(density) { handleSize.toPx() }

                        // 裁剪框主体：拖动移动、双指缩放
                        Box(
                            modifier = Modifier
                                .offset {
                                    IntOffset(lPx.roundToInt(), tPx.roundToInt())
                                }
                                .size(
                                    width = with(density) { (rPx - lPx).toDp() },
                                    height = with(density) { (bPx - tPx).toDp() }
                                )
                                .pointerInput(dispW, dispH, bw, bh) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        if (dispW <= 0f || dispH <= 0f) return@detectTransformGestures
                                        val cx = rect.centerX()
                                        val cy = rect.centerY()
                                        var wN = (rect.width * zoom).coerceIn(0.05f, 1f)
                                        val hN: Float = if (selectedRatio != CropAspectRatio.FREE) {
                                            var hh = wN * bw * selectedRatio.h / (selectedRatio.w * bh)
                                            if (hh > 1f) {
                                                hh = 1f
                                                wN = hh * selectedRatio.w * bh / (bw * selectedRatio.h)
                                            }
                                            hh
                                        } else {
                                            (rect.height * zoom).coerceIn(0.05f, 1f)
                                        }
                                        val left = cx + pan.x / dispW - wN / 2f
                                        val top = cy + pan.y / dispH - hN / 2f
                                        rect = clampRect(NormRect(left, top, left + wN, top + hN))
                                    }
                                }
                        )

                        // 四角拖拽手柄
                        CropHandle(
                            centerX = lPx, centerY = tPx, handleSizePx = handleSizePx, handleSize = handleSize,
                            dispW = dispW, dispH = dispH, bw = bw, bh = bh
                        ) { dx, dy ->
                            rect = resizeCorner(
                                rect, CropCorner.TOP_LEFT, dx / dispW, dy / dispH,
                                selectedRatio, bw, bh
                            )
                        }
                        CropHandle(
                            centerX = rPx, centerY = tPx, handleSizePx = handleSizePx, handleSize = handleSize,
                            dispW = dispW, dispH = dispH, bw = bw, bh = bh
                        ) { dx, dy ->
                            rect = resizeCorner(
                                rect, CropCorner.TOP_RIGHT, dx / dispW, dy / dispH,
                                selectedRatio, bw, bh
                            )
                        }
                        CropHandle(
                            centerX = lPx, centerY = bPx, handleSizePx = handleSizePx, handleSize = handleSize,
                            dispW = dispW, dispH = dispH, bw = bw, bh = bh
                        ) { dx, dy ->
                            rect = resizeCorner(
                                rect, CropCorner.BOTTOM_LEFT, dx / dispW, dy / dispH,
                                selectedRatio, bw, bh
                            )
                        }
                        CropHandle(
                            centerX = rPx, centerY = bPx, handleSizePx = handleSizePx, handleSize = handleSize,
                            dispW = dispW, dispH = dispH, bw = bw, bh = bh
                        ) { dx, dy ->
                            rect = resizeCorner(
                                rect, CropCorner.BOTTOM_RIGHT, dx / dispW, dy / dispH,
                                selectedRatio, bw, bh
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 宽高比选项
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CropAspectRatio.entries.forEach { ratio ->
                        FilterChip(
                            selected = selectedRatio == ratio,
                            onClick = {
                                selectedRatio = ratio
                                if (bw > 0 && bh > 0) {
                                    rect = applyAspect(rect, ratio, bw, bh)
                                }
                            },
                            label = { Text(ratio.label) }
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 操作按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) { Text("取消") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val src = bitmap ?: return@Button
                            // 保存归一化裁剪区域
                            manager.setCropArea(rect.left, rect.top, rect.right, rect.bottom)
                            val left = (rect.left * src.width).toInt().coerceIn(0, src.width - 1)
                            val top = (rect.top * src.height).toInt().coerceIn(0, src.height - 1)
                            val right = (rect.right * src.width).toInt().coerceIn(left + 1, src.width)
                            val bottom = (rect.bottom * src.height).toInt().coerceIn(top + 1, src.height)
                            val cropped = Bitmap.createBitmap(src, left, top, right - left, bottom - top)
                            onCrop(cropped)
                        },
                        enabled = bitmap != null
                    ) { Text("确定") }
                }
            }
        }
    }
}

/** 裁剪框角点手柄 */
@Composable
private fun BoxScope.CropHandle(
    centerX: Float,
    centerY: Float,
    handleSizePx: Float,
    handleSize: androidx.compose.ui.unit.Dp,
    dispW: Float,
    dispH: Float,
    bw: Int,
    bh: Int,
    onDrag: (dxPx: Float, dyPx: Float) -> Unit
) {
    Box(
        modifier = Modifier
            .offset {
                IntOffset(
                    (centerX - handleSizePx / 2f).roundToInt(),
                    (centerY - handleSizePx / 2f).roundToInt()
                )
            }
            .size(handleSize)
            .background(Color.White, CircleShape)
            .border(2.dp, Color.Black, CircleShape)
            .pointerInput(dispW, dispH, bw, bh) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    if (dispW > 0f && dispH > 0f) {
                        onDrag(dragAmount.x, dragAmount.y)
                    }
                }
            }
    )
}
