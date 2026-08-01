package com.asmrplayer.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "bookmarks",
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
data class BookmarkEntity(
    @PrimaryKey
    val id: String,
    val mediaItemId: String,
    val positionMs: Long,
    val label: String,
    val color: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)
