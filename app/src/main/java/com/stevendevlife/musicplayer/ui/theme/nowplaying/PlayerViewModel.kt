package com.stevendevlife.musicplayer.ui.theme.nowplaying

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.data.local.LyricsEntity
import com.stevendevlife.musicplayer.data.repository.DiscoverStatus
import com.stevendevlife.musicplayer.data.repository.LyricsRepository
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.player.PlayerConnection
import com.stevendevlife.musicplayer.player.QueueEntry
import com.stevendevlife.musicplayer.player.SleepTimer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val player: PlayerConnection,
    private val playlistRepository: PlaylistRepository,
    private val lyricsRepository: LyricsRepository,
    private val sleepTimer: SleepTimer
) : ViewModel() {

    val state = player.state
    val queueVersion = player.queueVersion

    val favoriteIds = playlistRepository.favoriteIds.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet()
    )

    fun currentPosition(): Long = player.currentPosition()
    fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.skipToNext()
    fun previous() = player.skipToPrevious()
    fun toggleShuffle() = player.toggleShuffle()
    fun cycleRepeatMode() = player.cycleRepeatMode()

    fun toggleFavorite(songId: Long) {
        viewModelScope.launch { playlistRepository.toggleFavorite(songId) }
    }

    // --- File d'attente ---
    fun readQueue(): List<QueueEntry> = player.readQueue()
    fun moveQueueItem(from: Int, to: Int) = player.moveQueueItem(from, to)
    fun removeQueueItem(index: Int) = player.removeQueueItem(index)
    fun playQueueItem(index: Int) = player.playQueueItem(index)

    // --- Minuteur de sommeil ---
    val sleepState = sleepTimer.state
    fun startSleepTimer(minutes: Int) = sleepTimer.startMinutes(minutes)
    fun startSleepTimerEndOfTrack() = sleepTimer.startEndOfTrack()
    fun cancelSleepTimer() = sleepTimer.cancel()

    // --- Paroles ---

    /** Une recherche de paroles est en cours (locale ou en ligne). */
    var lyricsSearching by mutableStateOf(false)
        private set

    /** La dernière recherche en ligne a échoué faute de connexion. */
    var lyricsOffline by mutableStateOf(false)
        private set

    fun lyricsFlow(songId: Long): Flow<LyricsEntity?> = lyricsRepository.observe(songId)

    /** @param online demande explicite de l'utilisateur (bouton « Chercher en ligne ») */
    fun loadLyrics(songId: Long, force: Boolean = false, online: Boolean = false) {
        viewModelScope.launch {
            lyricsSearching = true
            lyricsOffline = false
            try {
                lyricsOffline = lyricsRepository.discover(songId, force, online) == DiscoverStatus.Offline
            } finally {
                lyricsSearching = false
            }
        }
    }

    fun importLyrics(songId: Long, uri: Uri) {
        viewModelScope.launch { lyricsRepository.importFromUri(songId, uri) }
    }

    fun saveLyrics(songId: Long, text: String) {
        viewModelScope.launch { lyricsRepository.saveManual(songId, text) }
    }

    fun clearLyrics(songId: Long) {
        viewModelScope.launch { lyricsRepository.clear(songId) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                PlayerViewModel(
                    app.playerConnection,
                    app.playlistRepository,
                    app.lyricsRepository,
                    app.sleepTimer
                )
            }
        }
    }
}