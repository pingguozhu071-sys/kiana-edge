package com.asmrplayer.data.repository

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
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaRepository @Inject constructor(
    private val mediaDao: MediaDao,
    private val playlistDao: PlaylistDao,
    private val bookmarkDao: BookmarkDao,
    private val clipDao: ClipDao,
    private val playbackStateDao: PlaybackStateDao
) {
    // Media operations
    fun getAllMedia(): Flow<List<MediaItemEntity>> = mediaDao.getAllMedia()
    fun getMediaByType(type: MediaType): Flow<List<MediaItemEntity>> = mediaDao.getMediaByType(type)
    fun getFavorites(): Flow<List<MediaItemEntity>> = mediaDao.getFavorites()
    fun getRecentlyPlayed(limit: Int = 20): Flow<List<MediaItemEntity>> = mediaDao.getRecentlyPlayed(limit)
    fun getRecentlyAdded(): Flow<List<MediaItemEntity>> = mediaDao.getRecentlyAdded()
    fun getMediaByFolder(folderPath: String): Flow<List<MediaItemEntity>> = mediaDao.getMediaByFolder(folderPath)
    fun getFolders(): Flow<List<String>> = mediaDao.getFolders()
    fun searchMedia(query: String): Flow<List<MediaItemEntity>> = mediaDao.searchMedia(query)
    fun getMediaByIdFlow(id: String): Flow<MediaItemEntity?> = mediaDao.getMediaByIdFlow(id)

    suspend fun getMediaById(id: String): MediaItemEntity? = mediaDao.getMediaById(id)
    suspend fun insertMedia(media: MediaItemEntity) = mediaDao.insertMedia(media)
    suspend fun insertMediaList(media: List<MediaItemEntity>) = mediaDao.insertMediaList(media)
    suspend fun updateMedia(media: MediaItemEntity) = mediaDao.updateMedia(media)
    suspend fun deleteMedia(media: MediaItemEntity) = mediaDao.deleteMedia(media)
    suspend fun deleteMediaById(id: String) = mediaDao.deleteMediaById(id)
    suspend fun incrementPlayCount(id: String) = mediaDao.incrementPlayCount(id, System.currentTimeMillis())
    suspend fun updatePlaybackPosition(id: String, position: Long) = mediaDao.updatePlaybackPosition(id, position)
    suspend fun toggleFavorite(id: String, isFavorite: Boolean) = mediaDao.updateFavorite(id, isFavorite)
    suspend fun getMediaCount(): Int = mediaDao.getMediaCount()

    // Playlist operations
    fun getAllPlaylists(): Flow<List<PlaylistEntity>> = playlistDao.getAllPlaylists()
    fun getPlaylistByIdFlow(id: String): Flow<PlaylistEntity?> = playlistDao.getPlaylistByIdFlow(id)
    fun getPlaylistItems(playlistId: String): Flow<List<PlaylistItemEntity>> = playlistDao.getPlaylistItems(playlistId)

    suspend fun getPlaylistById(id: String): PlaylistEntity? = playlistDao.getPlaylistById(id)
    suspend fun createPlaylist(name: String, description: String = ""): String {
        val playlist = PlaylistEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            description = description
        )
        playlistDao.insertPlaylist(playlist)
        return playlist.id
    }

    suspend fun updatePlaylist(playlist: PlaylistEntity) = playlistDao.updatePlaylist(playlist)
    suspend fun deletePlaylist(id: String) = playlistDao.deletePlaylistById(id)

    suspend fun addToPlaylist(playlistId: String, mediaItemId: String) {
        val maxOrder = playlistDao.getMaxSortOrder(playlistId) ?: -1
        val item = PlaylistItemEntity(
            id = UUID.randomUUID().toString(),
            playlistId = playlistId,
            mediaItemId = mediaItemId,
            sortOrder = maxOrder + 1
        )
        playlistDao.insertPlaylistItem(item)
        playlistDao.updateItemCount(playlistId, System.currentTimeMillis())
    }

    suspend fun removeFromPlaylist(playlistId: String, mediaItemId: String) {
        playlistDao.removeItemFromPlaylist(playlistId, mediaItemId)
        playlistDao.updateItemCount(playlistId, System.currentTimeMillis())
    }

    suspend fun getPlaylistItemsList(playlistId: String): List<PlaylistItemEntity> =
        playlistDao.getPlaylistItemsList(playlistId)

    // Bookmark operations
    fun getBookmarksForMedia(mediaItemId: String): Flow<List<BookmarkEntity>> =
        bookmarkDao.getBookmarksForMedia(mediaItemId)

    suspend fun getBookmarksList(mediaItemId: String): List<BookmarkEntity> =
        bookmarkDao.getBookmarksList(mediaItemId)

    suspend fun addBookmark(mediaItemId: String, positionMs: Long, label: String, color: Int = 0): String {
        val bookmark = BookmarkEntity(
            id = UUID.randomUUID().toString(),
            mediaItemId = mediaItemId,
            positionMs = positionMs,
            label = label,
            color = color
        )
        bookmarkDao.insertBookmark(bookmark)
        return bookmark.id
    }

    suspend fun deleteBookmark(id: String) = bookmarkDao.deleteBookmarkById(id)
    suspend fun deleteBookmarksForMedia(mediaItemId: String) = bookmarkDao.deleteBookmarksForMedia(mediaItemId)

    // Clip operations
    fun getClipsForMedia(mediaItemId: String): Flow<List<ClipEntity>> = clipDao.getClipsForMedia(mediaItemId)
    fun getAllClips(): Flow<List<ClipEntity>> = clipDao.getAllClips()

    suspend fun createClip(mediaItemId: String, title: String, startMs: Long, endMs: Long): String {
        val clip = ClipEntity(
            id = UUID.randomUUID().toString(),
            mediaItemId = mediaItemId,
            title = title,
            startMs = startMs,
            endMs = endMs
        )
        clipDao.insertClip(clip)
        return clip.id
    }

    suspend fun deleteClip(id: String) = clipDao.deleteClipById(id)

    // Playback state
    suspend fun savePlaybackState(mediaItemId: String, positionMs: Long, speed: Float) {
        playbackStateDao.upsertPlaybackState(
            PlaybackStateEntity(
                mediaItemId = mediaItemId,
                positionMs = positionMs,
                playbackSpeed = speed
            )
        )
    }

    suspend fun getPlaybackState(mediaItemId: String): PlaybackStateEntity? =
        playbackStateDao.getPlaybackState(mediaItemId)

    suspend fun deletePlaybackState(mediaItemId: String) =
        playbackStateDao.deletePlaybackState(mediaItemId)

    suspend fun cleanupOldPlaybackStates(beforeTimestamp: Long) =
        playbackStateDao.deleteOldStates(beforeTimestamp)
}
