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
import androidx.compose.runtime.snapshotFlow
import com.stevendevlife.musicplayer.data.search.SearchIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlin.time.Duration.Companion.milliseconds
import com.stevendevlife.musicplayer.data.library.LibraryGroups

/** Résultats d'une recherche, avec le texte pour lequel ils ont été calculés. */
data class SearchResult(val query: String, val songs: List<SongEntity>)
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
    // --- Regroupements (recalculés en arrière-plan quand la bibliothèque change) ---
    val albums = repository.songs.map { LibraryGroups.albums(it) }
        .flowOn(Dispatchers.Default).asState(emptyList())
    val artists = repository.songs.map { LibraryGroups.artists(it) }
        .flowOn(Dispatchers.Default).asState(emptyList())
    val folders = repository.songs.map { LibraryGroups.folders(it) }
        .flowOn(Dispatchers.Default).asState(emptyList())
    // --- Recherche ---

    var searchQuery by mutableStateOf("")
        private set

    fun onSearchQueryChange(query: String) {
        searchQuery = query
    }

    // L'index est reconstruit (en arrière-plan) à chaque mise à jour de la bibliothèque
    private val searchIndex = repository.songs
        .map { SearchIndex.build(it) }
        .flowOn(Dispatchers.Default)

    // La recherche attend 120 ms après la dernière frappe pour ne pas se relancer à chaque lettre
    @OptIn(FlowPreview::class)
    val searchResult = combine(
        searchIndex,
        snapshotFlow { searchQuery }.debounce(120.milliseconds)
    ) { index, query -> SearchResult(query, index.search(query)) }
        .flowOn(Dispatchers.Default)
        .asState(SearchResult("", emptyList()))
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