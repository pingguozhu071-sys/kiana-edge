package com.asmrplayer.util

import android.media.MediaMetadataRetriever
import android.net.Uri
import android.content.Context
import com.asmrplayer.data.db.entity.MediaItemEntity
import com.asmrplayer.data.db.entity.MediaType

object MetadataExtractor {

    data class MediaMetadata(
        val title: String,
        val artist: String = "",
        val album: String = "",
        val durationMs: Long = 0L,
        val sampleRate: Int = 0,
        val bitRate: Int = 0,
        val trackNumber: Int = 0,
        val coverArtUri: String? = null
    )

    fun extract(context: Context, uri: Uri, fileName: String): MediaMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)

            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?: FileScanner.getFileNameWithoutExtension(fileName)
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                ?: ""
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: ""
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val sampleRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull() ?: 0
            val bitRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            val trackNumber = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)
                ?.split("/")?.firstOrNull()?.toIntOrNull() ?: 0

            MediaMetadata(
                title = title,
                artist = artist,
                album = album,
                durationMs = duration,
                sampleRate = sampleRate,
                bitRate = bitRate,
                trackNumber = trackNumber
            )
        } catch (e: Exception) {
            MediaMetadata(title = FileScanner.getFileNameWithoutExtension(fileName))
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) { }
        }
    }

    fun extractCoverArtBytes(context: Context, uri: Uri): ByteArray? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture
        } catch (e: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) { }
        }
    }

    fun enrichMediaItem(context: Context, item: MediaItemEntity): MediaItemEntity {
        val uri = Uri.parse(item.fileUri)
        val metadata = extract(context, uri, item.filePath)
        return item.copy(
            title = metadata.title.ifEmpty { item.title },
            artist = metadata.artist,
            album = metadata.album,
            durationMs = metadata.durationMs,
            sampleRate = metadata.sampleRate,
            bitRate = metadata.bitRate,
            trackNumber = metadata.trackNumber
        )
    }

    fun getDuration(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) { }
        }
    }
}
