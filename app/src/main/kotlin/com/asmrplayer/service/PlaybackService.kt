package com.asmrplayer.service

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.asmrplayer.MainActivity
import com.asmrplayer.data.repository.MediaRepository
import com.asmrplayer.data.repository.SettingsRepository
import com.asmrplayer.player.ABLoopManager
import com.asmrplayer.player.EqualizerManager
import com.asmrplayer.player.PlayerManager
import com.asmrplayer.player.SleepTimerManager
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@UnstableApi
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject lateinit var exoPlayer: ExoPlayer
    @Inject lateinit var mediaRepository: MediaRepository
    @Inject lateinit var settingsRepository: SettingsRepository
    @Inject lateinit var playerManager: PlayerManager
    @Inject lateinit var equalizerManager: EqualizerManager
    @Inject lateinit var sleepTimerManager: SleepTimerManager
    @Inject lateinit var abLoopManager: ABLoopManager
    @Inject lateinit var appScope: CoroutineScope

    private val serviceScope = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        equalizerManager.init()

        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivityPendingIntent)
            .build()

        // Apply saved equalizer preset
        serviceScope.launch {
            settingsRepository.equalizerPreset.collect { preset ->
                equalizerManager.applyPreset(preset)
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        playerManager.saveState()
        playerManager.release()
        abLoopManager.reset()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        equalizerManager.release()
        sleepTimerManager.cancel()
        serviceScope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession
}
