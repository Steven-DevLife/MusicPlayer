package com.stevendevlife.musicplayer.ui.theme.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.theme.library.LibraryViewModel
import com.stevendevlife.musicplayer.ui.theme.library.SearchField
import com.stevendevlife.musicplayer.ui.theme.library.SongList

@Composable
fun SearchScreen(
    viewModel: LibraryViewModel,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val searchResult by viewModel.searchResult.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val query = viewModel.searchQuery

    Column(modifier = modifier.fillMaxSize()) {
        SearchField(
            value = query,
            onValueChange = viewModel::onSearchQueryChange,
            modifier = Modifier.padding(top = 8.dp)
        )

        if (query.isBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Cherche par titre, artiste, album ou dossier.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            val ready = searchResult.query == query
            if (ready && searchResult.songs.isNotEmpty()) {
                Text(
                    text = "${searchResult.songs.size} résultat(s)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }
            SongList(
                songs = searchResult.songs,
                currentMediaId = playerState.mediaId,
                favoriteIds = favoriteIds,
                showFolder = true,
                emptyMessage = if (ready) "Aucun résultat pour « ${query.trim()} »" else "Recherche…",
                onPlay = {
                    focusManager.clearFocus()
                    viewModel.playFrom(searchResult.songs, it)
                },
                onToggleFavorite = viewModel::toggleFavorite,
                onAddToPlaylist = onAddToPlaylist,
                modifier = Modifier.weight(1f)
            )
        }
    }
}