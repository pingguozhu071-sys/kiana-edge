package com.asmrplayer.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.asmrplayer.player.EqualizerManager
import com.asmrplayer.player.EqualizerState

@Composable
fun EqualizerPanel(
    equalizerState: EqualizerState,
    presets: List<EqualizerManager.EqualizerPreset>,
    currentPresetIndex: Int,
    onPresetSelected: (Int) -> Unit,
    onBandLevelChanged: (Int, Int) -> Unit,
    onBassBoostChanged: (Int) -> Unit,
    onVirtualizerChanged: (Int) -> Unit,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(20.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("イコライザー", style = MaterialTheme.typography.titleMedium)
                }
                Switch(
                    checked = equalizerState.isEnabled,
                    onCheckedChange = onToggle
                )
            }

            if (equalizerState.isEnabled) {
                Spacer(modifier = Modifier.height(16.dp))

                // Preset selector
                Text("プリセット", style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(presets.withIndex().toList()) { (index, preset) ->
                        FilterChip(
                            selected = index == currentPresetIndex,
                            onClick = { onPresetSelected(index) },
                            label = { Text(preset.name) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Band sliders
                if (equalizerState.bandFrequencies.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        equalizerState.bandFrequencies.forEachIndexed { index, freq ->
                            val level = equalizerState.bandLevels.getOrElse(index) { 0 }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Text(
                                    text = "${level / 100}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                VerticalSlider(
                                    value = level.toFloat(),
                                    onValueChange = { onBandLevelChanged(index, it.toInt()) },
                                    valueRange = -1500f..1500f,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = freq,
                                    style = MaterialTheme.typography.labelSmall,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(16.dp))

                // Bass boost
                Text("低音ブースト", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = equalizerState.bassBoost.toFloat(),
                    onValueChange = { onBassBoostChanged(it.toInt()) },
                    valueRange = 0f..1000f,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(8.dp))

                // Virtualizer
                Text("バーチャライザー", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = equalizerState.virtualizer.toFloat(),
                    onValueChange = { onVirtualizerChanged(it.toInt()) },
                    valueRange = 0f..1000f,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun VerticalSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.width(40.dp),
        contentAlignment = Alignment.Center
    ) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier
                .fillMaxHeight()
                .rotateVertical()
        )
    }
}

private fun Modifier.rotateVertical(): Modifier = this
    .then(graphicsLayer { rotationZ = -90f })
