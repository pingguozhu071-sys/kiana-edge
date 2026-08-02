package com.asmrplayer.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.asmrplayer.ui.theme.WaveformGradientEnd
import com.asmrplayer.ui.theme.WaveformGradientStart
import com.asmrplayer.ui.theme.WaveformProgressColor
import com.asmrplayer.ui.theme.WaveformRemainingColor
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun WaveformVisualizer(
    progress: Float,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 60,
    gradientColors: List<Color> = listOf(WaveformGradientStart, WaveformGradientEnd)
) {
    // Pre-generate bar heights for consistency
    val barHeights = remember(barCount) {
        List(barCount) { Random.nextFloat() * 0.7f + 0.3f }
    }

    val animatedProgress = remember { Animatable(0f) }
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            animatedProgress.animateTo(
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(800, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                )
            )
        } else {
            animatedProgress.animateTo(0f, tween(300))
        }
    }

    val progressIndex = (progress * barCount).toInt()

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(80.dp)
    ) {
        val canvasWidth = size.width
        val canvasHeight = size.height
        val barWidth = canvasWidth / barCount * 0.6f
        val spacing = canvasWidth / barCount * 0.4f
        val centerY = canvasHeight / 2

        for (i in 0 until barCount) {
            val x = i * (barWidth + spacing) + spacing / 2
            val isProgressPart = i <= progressIndex
            val wave: Float = if (isPlaying) {
                (sin(i * 0.5 + animatedProgress.value * Math.PI * 2) * 0.3 + 0.7).toFloat()
            } else {
                1f
            }
            val barHeight = barHeights[i] * wave * canvasHeight * 0.8f

            val color = if (isProgressPart) {
                Brush.verticalGradient(
                    colors = gradientColors,
                    startY = centerY - barHeight / 2,
                    endY = centerY + barHeight / 2
                )
            } else {
                Brush.verticalGradient(
                    colors = listOf(WaveformRemainingColor, WaveformRemainingColor),
                    startY = centerY - barHeight / 2,
                    endY = centerY + barHeight / 2
                )
            }

            drawRoundRect(
                brush = color,
                topLeft = Offset(x, centerY - barHeight / 2),
                size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2, barWidth / 2)
            )
        }

        // Progress indicator line
        val progressX = progressIndex * (barWidth + spacing) + spacing / 2 + barWidth / 2
        drawLine(
            color = WaveformProgressColor,
            start = Offset(progressX, 0f),
            end = Offset(progressX, canvasHeight),
            strokeWidth = 2f,
            cap = StrokeCap.Round
        )
    }
}
