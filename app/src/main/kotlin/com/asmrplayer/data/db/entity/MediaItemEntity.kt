package com.asmrplayer.data.db.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MediaType { AUDIO, VIDEO }

@Entity(
    tableName = "media_items",
    indices = [Index("filePath", unique = true), Index("title"), Index("artist"), Index("lastPlayedAt")]
)
data class MediaItemEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val filePath: String,
    val fileUri: String,
    val mediaType: MediaType = MediaType.AUDIO,
    val durationMs: Long = 0L,
    val fileSize: Long = 0L,
    val coverArtUri: String? = null,
    val mimeType: String = "",
    val sampleRate: Int = 0,
    val bitRate: Int = 0,
    val trackNumber: Int = 0,
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    val lastPlayedPosition: Long = 0L,
    val isFavorite: Boolean = false,
    val folderPath: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
