package com.asmrplayer.util

import android.net.Uri
import android.provider.DocumentsContract
import android.content.Context
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.asmrplayer.data.db.entity.MediaItemEntity
import com.asmrplayer.data.db.entity.MediaType
import java.util.UUID

object FileScanner {

    private val AUDIO_EXTENSIONS = setOf("mp3", "aac", "m4a", "flac", "wav", "ogg", "opus", "wma", "m4b")
    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "webm", "mov", "3gp", "ts", "m4v")

    fun isSupportedMedia(fileName: String): Boolean {
        val ext = getFileExtension(fileName).lowercase()
        return ext in AUDIO_EXTENSIONS || ext in VIDEO_EXTENSIONS
    }

    fun isAudioFile(fileName: String): Boolean {
        return getFileExtension(fileName).lowercase() in AUDIO_EXTENSIONS
    }

    fun isVideoFile(fileName: String): Boolean {
        return getFileExtension(fileName).lowercase() in VIDEO_EXTENSIONS
    }

    fun getMediaType(fileName: String): MediaType {
        return if (isVideoFile(fileName)) MediaType.VIDEO else MediaType.AUDIO
    }

    fun getFileExtension(fileName: String): String {
        val lastDot = fileName.lastIndexOf('.')
        return if (lastDot >= 0 && lastDot < fileName.length - 1) {
            fileName.substring(lastDot + 1)
        } else ""
    }

    fun getFileNameWithoutExtension(fileName: String): String {
        val lastDot = fileName.lastIndexOf('.')
        val lastSep = fileName.lastIndexOf('/')
        val start = if (lastSep >= 0) lastSep + 1 else 0
        return if (lastDot > start) fileName.substring(start, lastDot) else fileName.substring(start)
    }

    fun getMimeType(fileName: String): String {
        val ext = getFileExtension(fileName).lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "flac" -> "audio/flac"
            "m4b" -> "audio/mp4"
            "opus" -> "audio/ogg"
            "m4v" -> "video/x-m4v"
            "mkv" -> "video/x-matroska"
            "ts" -> "video/mp2t"
            else -> "application/octet-stream"
        } ?: "application/octet-stream"
    }

    data class ScannedFile(
        val name: String,
        val uri: String,
        val size: Long,
        val mimeType: String,
        val mediaType: MediaType,
        val folderPath: String
    )

    fun scanDirectory(
        context: Context,
        treeUri: Uri,
        onProgress: ((current: Int, total: Int) -> Unit)? = null
    ): List<ScannedFile> {
        val results = mutableListOf<ScannedFile>()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri)
        )

        scanDirectoryRecursive(context, childrenUri, treeUri, "", results, onProgress)
        return results
    }

    private fun scanDirectoryRecursive(
        context: Context,
        childrenUri: Uri,
        treeUri: Uri,
        currentPath: String,
        results: MutableList<ScannedFile>,
        onProgress: ((current: Int, total: Int) -> Unit)?
    ) {
        try {
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE
                ),
                null, null, null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0)
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: ""
                    val size = cursor.getLong(3)

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        val subDirPath = if (currentPath.isEmpty()) name else "$currentPath/$name"
                        val subChildrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                        scanDirectoryRecursive(context, subChildrenUri, treeUri, subDirPath, results, onProgress)
                    } else if (isSupportedMedia(name)) {
                        val fileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        results.add(
                            ScannedFile(
                                name = name,
                                uri = fileUri.toString(),
                                size = size,
                                mimeType = getMimeType(name),
                                mediaType = getMediaType(name),
                                folderPath = currentPath
                            )
                        )
                        onProgress?.invoke(results.size, results.size)
                    }
                }
            }
        } catch (e: Exception) {
            // Continue scanning other directories on error
        }
    }

    fun scannedFileToEntity(file: ScannedFile): MediaItemEntity {
        return MediaItemEntity(
            id = UUID.randomUUID().toString(),
            title = getFileNameWithoutExtension(file.name),
            filePath = file.name,
            fileUri = file.uri,
            mediaType = file.mediaType,
            fileSize = file.size,
            mimeType = file.mimeType,
            folderPath = file.folderPath
        )
    }

    fun getFileNameFromUri(context: Context, uri: Uri): String? {
        var result: String? = null
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        result = cursor.getString(0)
                    }
                }
            } catch (_: Exception) { }
        }
        if (result == null) {
            result = uri.lastPathSegment
        }
        return result
    }
}
