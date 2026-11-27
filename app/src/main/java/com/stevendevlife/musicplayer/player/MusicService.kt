package com.stevendevlife.musicplayer.player

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.stevendevlife.musicplayer.MainActivity
import com.stevendevlife.musicplayer.MusicApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

class MusicService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer

    private val queueStore by lazy { (application as MusicApp).queueStore }

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Un seul thread pour les écritures de file : elles s'exécutent dans l'ordre où elles arrivent
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val ioScope = CoroutineScope(SupervisorJob() + ioExecutor.asCoroutineDispatcher())

    private var progressJob: Job? = null

    private val persistListener = object : Player.Listener {

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // Seulement quand la file change vraiment (pas lors des simples mises à jour de source)
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) saveQueue()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            saveProgress()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            progressJob?.cancel()
            if (isPlaying) {
                // Sauvegarde périodique pour ne pas perdre la position si l'app est tuée
                progressJob = mainScope.launch {
                    while (true) {
                        delay(10_000)
                        saveProgress()
                    }
                }
            } else {
                saveProgress()
            }
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(persistListener)

        val openAppIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaLibrarySession.Builder(
            this, player, object : MediaLibrarySession.Callback {}
        )
            .setSessionActivity(openAppIntent)
            .setBitmapLoader(ArtworkBitmapLoader(this))      // <-- nouveau
            .build()

        restoreQueue()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveProgress()
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        saveProgress()
        progressJob?.cancel()
        mainScope.cancel()
        mediaSession?.release()
        mediaSession = null
        player.release()
        ioExecutor.shutdown()      // laisse finir les écritures déjà demandées
        super.onDestroy()
    }

    // ------------------------------------------------------------------

    private fun saveQueue() {
        val ids = (0 until player.mediaItemCount)
            .mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
        if (ids.isEmpty()) return
        ioScope.launch {
            try {
                queueStore.saveQueue(ids)
            } catch (e: Exception) {
                Log.w(TAG, "Impossible de sauvegarder la file", e)
            }
        }
        saveProgress()
    }

    private fun saveProgress() {
        if (player.mediaItemCount == 0) return
        queueStore.saveProgress(player.currentMediaItemIndex, player.currentPosition)
    }

    /** Recharge la dernière file, en pause, prête à reprendre. */
    private fun restoreQueue() {
        mainScope.launch {
            val saved = try {
                withContext(Dispatchers.IO) { queueStore.load() }
            } catch (e: Exception) {
                Log.w(TAG, "Impossible de restaurer la file", e)
                null
            }
            // Si l'utilisateur a déjà lancé un morceau entre-temps, on ne touche à rien
            if (saved == null || player.mediaItemCount > 0) return@launch

            player.setMediaItems(
                saved.songs.map { it.toMediaItem() },
                saved.index,
                saved.positionMs
            )
            player.prepare()       // charge le morceau, mais ne lance pas la lecture
        }
    }

    private companion object {
        const val TAG = "MusicService"
    }
}