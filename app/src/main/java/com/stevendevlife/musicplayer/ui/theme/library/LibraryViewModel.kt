package com.stevendevlife.musicplayer.ui.theme.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.data.repository.SongRepository
import com.stevendevlife.musicplayer.player.PlayerConnection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repository: SongRepository,
    private val playlistRepository: PlaylistRepository,
    private val player: PlayerConnection
) : ViewModel() {

    private fun <T> Flow<T>.asState(initial: T) =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val songs = repository.songs.asState(emptyList())
    val favoriteSongs = playlistRepository.favoriteSongs.asState(emptyList())
    val favoriteIds = playlistRepository.favoriteIds.asState(emptySet())
    val playlists = playlistRepository.playlists.asState(emptyList())
    val playerState = player.state

    var isScanning by mutableStateOf(false)
        private set

    fun refresh() {
        if (isScanning) return
        viewModelScope.launch {
            isScanning = true
            try {
                repository.refresh()
            } finally {
                isScanning = false
            }
        }
    }

    fun observePlaylistSongs(playlistId: Long): Flow<List<SongEntity>> =
        playlistRepository.observePlaylistSongs(playlistId)

    /** Lance la lecture de [list] à partir de [index] : toute la liste devient la file d'attente. */
    fun playFrom(list: List<SongEntity>, index: Int) {
        if (index !in list.indices) return
        player.playQueue(list.map { it.id }, index)
    }

    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.skipToNext()
    fun previous() = player.skipToPrevious()

    fun toggleFavorite(songId: Long) {
        viewModelScope.launch { playlistRepository.toggleFavorite(songId) }
    }

    /** Crée une playlist, et y ajoute directement [thenAddSongId] si fourni. */
    fun createPlaylist(name: String, thenAddSongId: Long? = null) {
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(name)
            if (thenAddSongId != null) playlistRepository.addSong(id, thenAddSongId)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch { playlistRepository.deletePlaylist(playlistId) }
    }

    fun addToPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch { playlistRepository.addSong(playlistId, songId) }
    }

    fun removeFromPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch { playlistRepository.removeSong(playlistId, songId) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                LibraryViewModel(app.songRepository, app.playlistRepository, app.playerConnection)
            }
        }
    }
}