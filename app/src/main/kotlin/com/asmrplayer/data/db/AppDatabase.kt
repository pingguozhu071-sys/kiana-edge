package com.asmrplayer.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.asmrplayer.data.db.dao.BookmarkDao
import com.asmrplayer.data.db.dao.ClipDao
import com.asmrplayer.data.db.dao.MediaDao
import com.asmrplayer.data.db.dao.PlaybackStateDao
import com.asmrplayer.data.db.dao.PlaylistDao
import com.asmrplayer.data.db.entity.BookmarkEntity
import com.asmrplayer.data.db.entity.ClipEntity
import com.asmrplayer.data.db.entity.MediaItemEntity
import com.asmrplayer.data.db.entity.MediaType
import com.asmrplayer.data.db.entity.PlaybackStateEntity
import com.asmrplayer.data.db.entity.PlaylistEntity
import com.asmrplayer.data.db.entity.PlaylistItemEntity

class MediaTypeConverter {
    @TypeConverter
    fun fromMediaType(type: MediaType): String = type.name

    @TypeConverter
    fun toMediaType(value: String): MediaType = MediaType.valueOf(value)
}

@Database(
    entities = [
        MediaItemEntity::class,
        PlaylistEntity::class,
        PlaylistItemEntity::class,
        BookmarkEntity::class,
        ClipEntity::class,
        PlaybackStateEntity::class,
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(MediaTypeConverter::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun clipDao(): ClipDao
    abstract fun playbackStateDao(): PlaybackStateDao

    companion object {
        const val DATABASE_NAME = "asmr_player.db"
    }
}
