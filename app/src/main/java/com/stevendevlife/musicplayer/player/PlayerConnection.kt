package com.stevendevlife.musicplayer.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlayerUiState(
    val mediaId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val albumId: Long =0L,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val queueSize: Int = 0,
    val queueIndex: Int = 0,
    val repeatMode: Int = Player.REPEAT_MODE_OFF

)

/** Un morceau de la file d'attente, tel que l'affiche le panneau. */
data class QueueEntry(
    val mediaId: String,
    val title: String,
    val artist: String,
    val albumId: Long
)

class PlayerConnection(private val context: Context) {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    // Incrémenté à chaque changement de la file : le panneau se recharge quand il bouge
    private val _queueVersion = MutableStateFlow(0)
    val queueVersion: StateFlow<Int> = _queueVersion.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(player)
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) _queueVersion.value++
        }
    }

    /** À appeler depuis MainActivity.onStart() */
    fun connect() {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, MusicService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val c = try {
                future.get()
            } catch (e: Exception) {
                controllerFuture = null
                return@addListener
            }
            controller = c
            c.addListener(listener)
            publish(c)
            _queueVersion.value++          // <-- nouveau
        }, ContextCompat.getMainExecutor(context))
    }

    /** À appeler depuis MainActivity.onStop(). Le service, lui, continue de jouer. */
    fun disconnect() {
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
    }

    /** Lance la lecture de la file [songIds] à partir de [startIndex]. Le service retrouve les morceaux. */
    fun playQueue(songIds: List<Long>, startIndex: Int) {
        val c = controller ?: return
        val items = songIds.map { id ->
            MediaItem.Builder().setMediaId(id.toString()).build()
        }
        c.setMediaItems(items, startIndex, C.TIME_UNSET)
        c.prepare()
        c.play()
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun skipToNext() { controller?.seekToNextMediaItem() }

    fun skipToPrevious() { controller?.seekToPreviousMediaItem() }

    // --- Nouveautés du jalon 3 ---

    /** Position actuelle dans le morceau, en millisecondes (l'UI l'interroge régulièrement). */
    fun currentPosition(): Long = controller?.currentPosition ?: 0L

    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs) }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
    }

    /** Off → toute la file → un seul morceau → off */
    fun cycleRepeatMode() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    private fun publish(player: Player) {
        val item = player.currentMediaItem
        _state.value = PlayerUiState(
            mediaId = item?.mediaId,
            title = item?.mediaMetadata?.title?.toString(),
            artist = item?.mediaMetadata?.artist?.toString(),
            albumId = item?.mediaMetadata?.extras?.getLong(EXTRA_ALBUM_ID) ?: 0L,
            isPlaying = player.isPlaying,
            durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L,
            shuffleEnabled = player.shuffleModeEnabled,
            queueSize = player.mediaItemCount,
            queueIndex = player.currentMediaItemIndex,
            repeatMode = player.repeatMode
        )
    }

    /** Lit la file actuelle (à appeler sur le thread principal). */
    fun readQueue(): List<QueueEntry> {
        val c = controller ?: return emptyList()
        return List(c.mediaItemCount) { index ->
            val item = c.getMediaItemAt(index)
            QueueEntry(
                mediaId = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                albumId = item.mediaMetadata.extras?.getLong(EXTRA_ALBUM_ID) ?: 0L
            )
        }
    }

    fun moveQueueItem(from: Int, to: Int) { controller?.moveMediaItem(from, to) }

    fun removeQueueItem(index: Int) { controller?.removeMediaItem(index) }

    fun playQueueItem(index: Int) {
        val c = controller ?: return
        c.seekToDefaultPosition(index)
        c.play()
    }
}