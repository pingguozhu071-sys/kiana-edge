package com.asmrplayer.util

import com.asmrplayer.data.db.entity.MediaType
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FileScannerTest {

    @Test
    fun `isAudioFile detects mp3`() {
        assertThat(FileScanner.isAudioFile("track.mp3")).isTrue()
    }

    @Test
    fun `isAudioFile detects flac`() {
        assertThat(FileScanner.isAudioFile("audio.flac")).isTrue()
    }

    @Test
    fun `isAudioFile detects m4a`() {
        assertThat(FileScanner.isAudioFile("voice.m4a")).isTrue()
    }

    @Test
    fun `isAudioFile detects wav`() {
        assertThat(FileScanner.isAudioFile("sound.wav")).isTrue()
    }

    @Test
    fun `isAudioFile detects m4b`() {
        assertThat(FileScanner.isAudioFile("audiobook.m4b")).isTrue()
    }

    @Test
    fun `isAudioFile rejects txt`() {
        assertThat(FileScanner.isAudioFile("readme.txt")).isFalse()
    }

    @Test
    fun `isVideoFile detects mp4`() {
        assertThat(FileScanner.isVideoFile("video.mp4")).isTrue()
    }

    @Test
    fun `isVideoFile detects mkv`() {
        assertThat(FileScanner.isVideoFile("movie.mkv")).isTrue()
    }

    @Test
    fun `isVideoFile rejects mp3`() {
        assertThat(FileScanner.isVideoFile("track.mp3")).isFalse()
    }

    @Test
    fun `isSupportedMedia detects audio files`() {
        assertThat(FileScanner.isSupportedMedia("track.mp3")).isTrue()
    }

    @Test
    fun `isSupportedMedia detects video files`() {
        assertThat(FileScanner.isSupportedMedia("video.mp4")).isTrue()
    }

    @Test
    fun `isSupportedMedia rejects unsupported files`() {
        assertThat(FileScanner.isSupportedMedia("document.pdf")).isFalse()
    }

    @Test
    fun `getMediaType returns AUDIO for mp3`() {
        assertThat(FileScanner.getMediaType("track.mp3")).isEqualTo(MediaType.AUDIO)
    }

    @Test
    fun `getMediaType returns VIDEO for mp4`() {
        assertThat(FileScanner.getMediaType("video.mp4")).isEqualTo(MediaType.VIDEO)
    }

    @Test
    fun `getFileExtension extracts extension correctly`() {
        assertThat(FileScanner.getFileExtension("file.mp3")).isEqualTo("mp3")
    }

    @Test
    fun `getFileExtension handles uppercase extension`() {
        assertThat(FileScanner.getFileExtension("file.MP3")).isEqualTo("MP3")
    }

    @Test
    fun `getFileExtension handles no extension`() {
        assertThat(FileScanner.getFileExtension("filename")).isEqualTo("")
    }

    @Test
    fun `getFileExtension handles dot in filename`() {
        assertThat(FileScanner.getFileExtension("my.file.mp3")).isEqualTo("mp3")
    }

    @Test
    fun `getFileNameWithoutExtension removes extension`() {
        assertThat(FileScanner.getFileNameWithoutExtension("track.mp3")).isEqualTo("track")
    }

    @Test
    fun `getFileNameWithoutExtension handles path`() {
        assertThat(FileScanner.getFileNameWithoutExtension("folder/track.mp3")).isEqualTo("track")
    }

    @Test
    fun `getFileNameWithoutExtension handles no extension`() {
        assertThat(FileScanner.getFileNameWithoutExtension("filename")).isEqualTo("filename")
    }

    @Test
    fun `getMimeType returns correct mime for mp3`() {
        assertThat(FileScanner.getMimeType("file.mp3")).isEqualTo("audio/mpeg")
    }

    @Test
    fun `getMimeType returns correct mime for flac`() {
        assertThat(FileScanner.getMimeType("file.flac")).isEqualTo("audio/flac")
    }

    @Test
    fun `getMimeType returns correct mime for mp4`() {
        assertThat(FileScanner.getMimeType("file.mp4")).isEqualTo("video/mp4")
    }

    @Test
    fun `getMimeType returns correct mime for mkv`() {
        assertThat(FileScanner.getMimeType("file.mkv")).isEqualTo("video/x-matroska")
    }

    @Test
    fun `getMimeType returns default for unknown extension`() {
        val mime = FileScanner.getMimeType("file.xyz123")
        assertThat(mime).isEqualTo("application/octet-stream")
    }

    // ERROR SIMULATION TESTS
    @Test
    fun `isAudioFile handles empty filename`() {
        assertThat(FileScanner.isAudioFile("")).isFalse()
    }

    @Test
    fun `isAudioFile handles filename with only extension`() {
        assertThat(FileScanner.isAudioFile(".mp3")).isTrue()
    }

    @Test
    fun `isSupportedMedia handles empty filename`() {
        assertThat(FileScanner.isSupportedMedia("")).isFalse()
    }

    @Test
    fun `getFileExtension handles empty filename`() {
        assertThat(FileScanner.getFileExtension("")).isEqualTo("")
    }

    @Test
    fun `getFileNameWithoutExtension handles empty filename`() {
        assertThat(FileScanner.getFileNameWithoutExtension("")).isEqualTo("")
    }

    @Test
    fun `getMediaType defaults to AUDIO for unknown extension`() {
        assertThat(FileScanner.getMediaType("file.unknown")).isEqualTo(MediaType.AUDIO)
    }

    @Test
    fun `isAudioFile is case insensitive`() {
        assertThat(FileScanner.isAudioFile("FILE.MP3")).isTrue()
        assertThat(FileScanner.isAudioFile("File.Mp3")).isTrue()
        assertThat(FileScanner.isAudioFile("file.MP3")).isTrue()
    }

    @Test
    fun `scannedFileToEntity creates valid entity`() {
        val scannedFile = FileScanner.ScannedFile(
            name = "track.mp3",
            uri = "content://test/track.mp3",
            size = 1024L,
            mimeType = "audio/mpeg",
            mediaType = MediaType.AUDIO,
            folderPath = "music"
        )
        val entity = FileScanner.scannedFileToEntity(scannedFile)
        assertThat(entity.title).isEqualTo("track")
        assertThat(entity.filePath).isEqualTo("track.mp3")
        assertThat(entity.fileUri).isEqualTo("content://test/track.mp3")
        assertThat(entity.mediaType).isEqualTo(MediaType.AUDIO)
        assertThat(entity.fileSize).isEqualTo(1024L)
        assertThat(entity.mimeType).isEqualTo("audio/mpeg")
        assertThat(entity.folderPath).isEqualTo("music")
        assertThat(entity.id).isNotEmpty()
    }
}
