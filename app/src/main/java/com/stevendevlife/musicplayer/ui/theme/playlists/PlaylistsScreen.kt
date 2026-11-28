package com.stevendevlife.musicplayer.ui.theme.playlists

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.local.PlaylistWithCount
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.theme.components.ScreenHeader
import com.stevendevlife.musicplayer.ui.theme.library.LibraryViewModel
import com.stevendevlife.musicplayer.ui.theme.library.SongList
import com.stevendevlife.musicplayer.ui.theme.PastelPalette

// ---------------------------------------------------------------------------
// Onglet Playlists
// ---------------------------------------------------------------------------

@Composable
fun PlaylistsScreen(
    viewModel: LibraryViewModel,
    onOpenPlaylist: (Long) -> Unit,
    onOpenFavorites: () -> Unit,
    onCreatePlaylist: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val favorites by viewModel.favoriteSongs.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Playlists",
            trailing = {
                FilledTonalButton(onClick = onCreatePlaylist) { Text("Nouvelle") }
            }
        )

        // Le nombre de colonnes s'adapte à la largeur : 2 sur téléphone, plus sur tablette
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.weight(1f)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                FavoritesRow(count = favorites.size, onClick = onOpenFavorites)
            }

            if (playlists.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "Aucune playlist pour l'instant. Crée-en une avec le bouton « Nouvelle ».",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
            }

            items(playlists, key = { it.id }) { playlist ->
                PlaylistTile(
                    playlist = playlist,
                    color = PastelPalette[(playlist.id % PastelPalette.size).toInt()],
                    onClick = { onOpenPlaylist(playlist.id) }
                )
            }
        }
    }
}

@Composable
private fun FavoritesRow(count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(Color(0xFFF9B8CE), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Favorite, contentDescription = null, tint = Color(0xFF5A1A35))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text("Favoris", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Liste automatique · " + if (count <= 1) "$count morceau" else "$count morceaux",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlaylistTile(playlist: PlaylistWithCount, color: Color, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(color)
        ) {
            // Motif « disque » de la maquette
            drawCircle(Color.White.copy(alpha = 0.35f), radius = size.minDimension * 0.28f)
            drawCircle(Color.White, radius = size.minDimension * 0.05f)
        }
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = if (playlist.songCount <= 1) "${playlist.songCount} morceau"
            else "${playlist.songCount} morceaux",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ---------------------------------------------------------------------------
// Détail : favoris
// ---------------------------------------------------------------------------

@Composable
fun FavoritesScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val songs by viewModel.favoriteSongs.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        DetailHeader(
            title = "Favoris",
            subtitle = if (songs.size <= 1) "${songs.size} morceau" else "${songs.size} morceaux",
            onBack = onBack
        )
        SongList(
            songs = songs,
            currentMediaId = playerState.mediaId,
            favoriteIds = favoriteIds,
            emptyMessage = "Aucun favori. Touche le cœur d'un morceau pour l'ajouter ici.",
            onPlay = { viewModel.playFrom(songs, it) },
            onToggleFavorite = viewModel::toggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            modifier = Modifier.weight(1f)
        )
    }
}

// ---------------------------------------------------------------------------
// Détail : une playlist
// ---------------------------------------------------------------------------

@Composable
fun PlaylistDetailScreen(
    viewModel: LibraryViewModel,
    playlistId: Long,
    onBack: () -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val songs by remember(playlistId) { viewModel.observePlaylistSongs(playlistId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val playlist = playlists.firstOrNull { it.id == playlistId }
    var confirmDelete by remember { mutableStateOf(false) }

    // Si la playlist disparaît (suppression), on revient en arrière.
    // « Seen » évite de repartir à l'ouverture, avant que la liste soit chargée.
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(playlist) {
        if (playlist != null) seen = true else if (seen) onBack()
    }

    Column(modifier = modifier.fillMaxSize()) {
        DetailHeader(
            title = playlist?.name ?: "",
            subtitle = if (songs.size <= 1) "${songs.size} morceau" else "${songs.size} morceaux",
            onBack = onBack,
            trailing = {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Supprimer la playlist")
                }
            }
        )
        SongList(
            songs = songs,
            currentMediaId = playerState.mediaId,
            favoriteIds = favoriteIds,
            emptyMessage = "Cette playlist est vide. Utilise le menu ⋮ d'un morceau pour l'y ajouter.",
            onPlay = { viewModel.playFrom(songs, it) },
            onToggleFavorite = viewModel::toggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            onRemoveFromPlaylist = { viewModel.removeFromPlaylist(playlistId, it.id) },
            modifier = Modifier.weight(1f)
        )
    }

    if (confirmDelete && playlist != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer la playlist ?") },
            text = { Text("« ${playlist.name} » sera supprimée. Tes morceaux ne sont pas effacés.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deletePlaylist(playlistId)
                    confirmDelete = false
                }) { Text("Supprimer") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Annuler") }
            }
        )
    }
}

@Composable
private fun DetailHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        trailing()
    }
}