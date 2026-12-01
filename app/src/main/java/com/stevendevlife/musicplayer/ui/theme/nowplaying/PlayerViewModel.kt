package com.stevendevlife.musicplayer.ui.theme.nowplaying

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.player.PlayerConnection
import com.stevendevlife.musicplayer.player.QueueEntry
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val player: PlayerConnection,
    private val playlistRepository: PlaylistRepository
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

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                PlayerViewModel(app.playerConnection, app.playlistRepository)
            }
        }
    }
}