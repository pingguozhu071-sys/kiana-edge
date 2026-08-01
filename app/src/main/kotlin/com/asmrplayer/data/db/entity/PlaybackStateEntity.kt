package com.asmrplayer.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playback_state")
data class PlaybackStateEntity(
    @PrimaryKey
    val mediaItemId: String,
    val positionMs: Long,
    val playbackSpeed: Float = 1.0f,
    val savedAt: Long = System.currentTimeMillis()
)
