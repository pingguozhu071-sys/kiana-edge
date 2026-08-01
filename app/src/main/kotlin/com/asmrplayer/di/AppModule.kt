package com.asmrplayer.di

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.room.Room
import com.asmrplayer.data.db.AppDatabase
import com.asmrplayer.data.db.dao.BookmarkDao
import com.asmrplayer.data.db.dao.ClipDao
import com.asmrplayer.data.db.dao.MediaDao
import com.asmrplayer.data.db.dao.PlaybackStateDao
import com.asmrplayer.data.db.dao.PlaylistDao
import com.asmrplayer.data.repository.MediaRepository
import com.asmrplayer.data.repository.SettingsRepository
import com.asmrplayer.player.ABLoopManager
import com.asmrplayer.player.EqualizerManager
import com.asmrplayer.player.PlayerManager
import com.asmrplayer.player.SleepTimerManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAppDatabase(@ApplicationContext context: Context): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            AppDatabase.DATABASE_NAME
        )
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    fun provideMediaDao(db: AppDatabase): MediaDao = db.mediaDao()

    @Provides
    fun providePlaylistDao(db: AppDatabase): PlaylistDao = db.playlistDao()

    @Provides
    fun provideBookmarkDao(db: AppDatabase): BookmarkDao = db.bookmarkDao()

    @Provides
    fun provideClipDao(db: AppDatabase): ClipDao = db.clipDao()

    @Provides
    fun providePlaybackStateDao(db: AppDatabase): PlaybackStateDao = db.playbackStateDao()

    @Provides
    @Singleton
    fun provideMediaRepository(
        mediaDao: MediaDao,
        playlistDao: PlaylistDao,
        bookmarkDao: BookmarkDao,
        clipDao: ClipDao,
        playbackStateDao: PlaybackStateDao
    ): MediaRepository = MediaRepository(mediaDao, playlistDao, bookmarkDao, clipDao, playbackStateDao)

    @Provides
    @Singleton
    fun provideSettingsRepository(@ApplicationContext context: Context): SettingsRepository =
        SettingsRepository(context)

    @Provides
    @Singleton
    fun provideAppCoroutineScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Provides
    @Singleton
    fun provideExoPlayer(@ApplicationContext context: Context): ExoPlayer {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        return ExoPlayer.Builder(context)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10000L)
            .setSeekForwardIncrementMs(30000L)
            .build()
    }

    @Provides
    @Singleton
    fun providePlayerManager(
        player: ExoPlayer,
        repository: MediaRepository,
        settingsRepository: SettingsRepository,
        scope: CoroutineScope
    ): PlayerManager = PlayerManager(player, repository, settingsRepository, scope)

    @Provides
    @Singleton
    fun provideEqualizerManager(player: ExoPlayer): EqualizerManager = EqualizerManager(player)

    @Provides
    @Singleton
    fun provideSleepTimerManager(
        player: ExoPlayer,
        scope: CoroutineScope
    ): SleepTimerManager = SleepTimerManager(player, scope)

    @Provides
    @Singleton
    fun provideABLoopManager(
        player: ExoPlayer,
        scope: CoroutineScope
    ): ABLoopManager = ABLoopManager(player, scope)
}
