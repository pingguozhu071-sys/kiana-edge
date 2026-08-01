package com.asmrplayer.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.asmrplayer.data.db.entity.BookmarkEntity
import com.asmrplayer.data.db.entity.ClipEntity
import com.asmrplayer.data.db.entity.PlaybackStateEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {

    @Query("SELECT * FROM bookmarks WHERE mediaItemId = :mediaItemId ORDER BY positionMs ASC")
    fun getBookmarksForMedia(mediaItemId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE mediaItemId = :mediaItemId ORDER BY positionMs ASC")
    suspend fun getBookmarksList(mediaItemId: String): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity): Long

    @Delete
    suspend fun deleteBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmarkById(id: String)

    @Query("DELETE FROM bookmarks WHERE mediaItemId = :mediaItemId")
    suspend fun deleteBookmarksForMedia(mediaItemId: String)
}

@Dao
interface ClipDao {

    @Query("SELECT * FROM clips WHERE mediaItemId = :mediaItemId ORDER BY startMs ASC")
    fun getClipsForMedia(mediaItemId: String): Flow<List<ClipEntity>>

    @Query("SELECT * FROM clips ORDER BY createdAt DESC")
    fun getAllClips(): Flow<List<ClipEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClip(clip: ClipEntity): Long

    @Delete
    suspend fun deleteClip(clip: ClipEntity)

    @Query("DELETE FROM clips WHERE id = :id")
    suspend fun deleteClipById(id: String)

    @Query("DELETE FROM clips WHERE mediaItemId = :mediaItemId")
    suspend fun deleteClipsForMedia(mediaItemId: String)
}

@Dao
interface PlaybackStateDao {

    @Query("SELECT * FROM playback_state WHERE mediaItemId = :mediaItemId")
    suspend fun getPlaybackState(mediaItemId: String): PlaybackStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaybackState(state: PlaybackStateEntity)

    @Query("DELETE FROM playback_state WHERE mediaItemId = :mediaItemId")
    suspend fun deletePlaybackState(mediaItemId: String)

    @Query("DELETE FROM playback_state WHERE savedAt < :before")
    suspend fun deleteOldStates(before: Long)
}
