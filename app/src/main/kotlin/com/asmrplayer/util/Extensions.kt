package com.asmrplayer.util

import android.net.Uri
import androidx.core.net.toUri
import com.asmrplayer.data.db.entity.MediaItemEntity
import androidx.media3.common.MediaItem as Media3MediaItem
import androidx.media3.common.MediaMetadata

object Extensions {

    fun MediaItemEntity.toMedia3Item(): Media3MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .build()
        return Media3MediaItem.Builder()
            .setUri(fileUri.toUri())
            .setMediaId(id)
            .setMediaMetadata(metadata)
            .build()
    }

    fun Long.toTimeString(): String = FormatUtils.formatDuration(this)

    fun Long.toShortTimeString(): String = FormatUtils.formatDurationShort(this)

    fun Float.toSpeedString(): String = FormatUtils.formatSpeed(this)

    fun Int.toPresetName(): String = when (this) {
        0 -> "Flat"
        1 -> "Bass Boost"
        2 -> "Vocal"
        3 -> "ASMR Soft"
        4 -> "ASMR Deep"
        5 -> "Sleep"
        else -> "Custom"
    }

    val EQUALIZER_PRESETS = listOf(
        EqualizerPreset("Flat", listOf(0, 0, 0, 0, 0)),
        EqualizerPreset("Bass Boost", listOf(6, 4, 2, 0, 0)),
        EqualizerPreset("Vocal", listOf(-2, 0, 2, 4, 2)),
        EqualizerPreset("ASMR Soft", listOf(2, 3, 4, 3, 2)),
        EqualizerPreset("ASMR Deep", listOf(5, 4, 2, 1, 0)),
        EqualizerPreset("Sleep", listOf(-3, -2, 0, 1, 2))
    )

    data class EqualizerPreset(
        val name: String,
        val bandLevels: List<Int>
    )
}

fun String.safeUri(): Uri? = try { this.toUri() } catch (e: Exception) { null }
