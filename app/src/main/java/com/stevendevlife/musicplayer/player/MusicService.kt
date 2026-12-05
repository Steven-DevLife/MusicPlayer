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
import android.content.ContentUris
import android.provider.MediaStore
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.guava.future
import kotlin.time.Duration.Companion.milliseconds
import android.os.SystemClock
import androidx.media3.common.PlaybackException

class MusicService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer

    private val queueStore by lazy { (application as MusicApp).queueStore }

    private val historyRepository by lazy { (application as MusicApp).historyRepository }

    private val sleepTimer by lazy { (application as MusicApp).sleepTimer }
    private val audioEffects by lazy { (application as MusicApp).audioEffects }

    private var sleepJob: Job? = null

    private val songRepository by lazy { (application as MusicApp).songRepository }

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Un seul thread pour les écritures de file : elles s'exécutent dans l'ordre avec lequel elles arrivent
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val ioScope = CoroutineScope(SupervisorJob() + ioExecutor.asCoroutineDispatcher())

    private var progressJob: Job? = null
    private var historyJob: Job? = null
    private var recordedFor: String? = null      // morceau dont l'écoute en cours est déjà comptée

    private val persistListener = @UnstableApi
    object : Player.Listener {

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // Seulement quand la file change vraiment (pas lors des simples mises à jour de source)
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) saveQueue()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            saveProgress()
            recordedFor = null                 // ← nouveau : nouveau morceau, nouvelle écoute
            scheduleHistoryRecord()            // ← nouveau
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            progressJob?.cancel()
            if (isPlaying) {
                // Sauvegarde périodique pour ne pas perdre la position si l'app est tuée
                progressJob = mainScope.launch {
                    while (true) {
                        delay(10_000.milliseconds)
                        saveProgress()
                    }
                }
            } else {
                saveProgress()
            }
            scheduleHistoryRecord()            // <-- nouveau
        }

        // L'égaliseur doit suivre la session audio du lecteur si elle change
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            audioEffects.attach(audioSessionId)
        }

        // « Fin du morceau » : le lecteur s'est mis en pause à la fin du morceau, le minuteur est terminé
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady &&
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                sleepTimer.state.value is SleepTimerState.EndOfTrack
            ) {
                sleepTimer.cancel()
            }
        }

        // Fichier supprimé, corrompu ou illisible : on saute au morceau suivant au lieu de se figer
        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "Erreur de lecture (${error.errorCodeName})", error)
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.prepare()
                player.play()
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

        // Égaliseur attaché à la session audio du lecteur
        audioEffects.attach(player.audioSessionId)

        // Minuteur de sommeil : le service exécute ce que l'interface demande
        mainScope.launch { sleepTimer.state.collect { applySleepTimer(it) } }

        val openAppIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(openAppIntent)
            .setBitmapLoader(ArtworkBitmapLoader(this))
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
        sleepTimer.cancel()
        audioEffects.release()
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

    /** Applique l'état du minuteur : fondu puis pause pour une durée, pause en fin de morceau sinon. */
    @OptIn(UnstableApi::class)
    private fun applySleepTimer(state: SleepTimerState) {
        sleepJob?.cancel()
        player.volume = 1f                                           // annule un éventuel fondu
        player.pauseAtEndOfMediaItems = state is SleepTimerState.EndOfTrack
        if (state !is SleepTimerState.Timed) return

        sleepJob = mainScope.launch {
            val remaining = state.endsAt - SystemClock.elapsedRealtime()
            if (remaining > FADE_MS) delay(remaining - FADE_MS)

            // Fondu progressif sur les dernières secondes
            while (true) {
                val left = state.endsAt - SystemClock.elapsedRealtime()
                if (left <= 0L) break
                player.volume = (left.toFloat() / FADE_MS).coerceIn(0f, 1f)
                delay(200)
            }
            player.pause()
            sleepTimer.cancel()                                      // revient à « Idle » et rétablit le volume
        }
    }

    /**
     * Compte une écoute quand le morceau a joué [HISTORY_AFTER_MS] sans interruption.
     * Une pause annule le décompte, la reprise le relance.
     */
    private fun scheduleHistoryRecord() {
        historyJob?.cancel()
        val mediaId = player.currentMediaItem?.mediaId
        if (mediaId == null || mediaId == recordedFor || !player.isPlaying) return

        historyJob = mainScope.launch {
            delay(HISTORY_AFTER_MS)
            recordedFor = mediaId
            val songId = mediaId.toLongOrNull() ?: return@launch
            launch(Dispatchers.IO) {
                try {
                    historyRepository.record(songId)
                } catch (e: Exception) {
                    Log.w(TAG, "Impossible d'enregistrer l'écoute", e)
                }
            }
        }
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

    /**
     * Les contrôleurs (notre écran, Bluetooth, Assistant...) n'envoient que des identifiants.
     * C'est ici qu'on les transforme en vrais morceaux jouables.
     */
    private inner class LibraryCallback : MediaLibrarySession.Callback {

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> = mainScope.future {

            // Une seule passe sur Room pour toute la file (par paquets de 500)
            val songs = songRepository.getByIds(mediaItems.mapNotNull { it.mediaId.toLongOrNull() })

            // Le résultat doit garder le même ordre et la même taille que la demande
            mediaItems.map { item ->
                val id = item.mediaId.toLongOrNull()
                val resolved = id?.let { songs[it] }?.toMediaItem()
                when {
                    resolved != null -> resolved
                    item.localConfiguration != null -> item          // déjà jouable tel quel
                    id != null -> item.buildUpon()                   // absent de Room : on tente le fichier
                        .setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id))
                        .build()
                    else -> item
                }
            }.toMutableList()
        }
    }

    private companion object {
        const val TAG = "MusicService"
        const val HISTORY_AFTER_MS = 10_000L          // <-- nouveau
        const val FADE_MS = 10_000L
    }
}


