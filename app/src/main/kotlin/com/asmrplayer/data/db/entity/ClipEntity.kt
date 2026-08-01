package com.asmrplayer.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "clips",
    foreignKeys = [
        ForeignKey(
            entity = MediaItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaItemId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("mediaItemId")]
)
data class ClipEntity(
    @PrimaryKey
    val id: String,
    val mediaItemId: String,
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val repeatMode: ClipRepeatMode = ClipRepeatMode.LOOP,
    val createdAt: Long = System.currentTimeMillis()
)

enum class ClipRepeatMode { LOOP, PLAY_ONCE, FADE_OUT }
