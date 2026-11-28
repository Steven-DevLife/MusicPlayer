package com.stevendevlife.musicplayer.ui.theme.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.theme.components.ScreenHeader

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Bibliothèque",
            subtitle = if (songs.size <= 1) "${songs.size} morceau" else "${songs.size} morceaux"
        )
        if (viewModel.isScanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        SongList(
            songs = songs,
            currentMediaId = playerState.mediaId,
            favoriteIds = favoriteIds,
            emptyMessage = if (viewModel.isScanning) "Analyse en cours…"
            else "Aucune musique trouvée sur cet appareil",
            onPlay = { viewModel.playFrom(songs, it) },
            onToggleFavorite = viewModel::toggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            modifier = Modifier.weight(1f)
        )
    }
}