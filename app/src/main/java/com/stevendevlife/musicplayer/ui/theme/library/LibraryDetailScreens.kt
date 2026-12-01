package com.stevendevlife.musicplayer.ui.theme.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.library.LibraryGroups
import com.stevendevlife.musicplayer.data.library.NO_FOLDER
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.theme.components.Artwork

// Ordre des pistes d'un album (le numéro MediaStore inclut le disque : 2005 = disque 2, piste 5)
private val trackOrder = compareBy<SongEntity>(
    { if (it.trackNumber <= 0) Int.MAX_VALUE else it.trackNumber },
    { it.title.lowercase() }
)

// ---------------------------------------------------------------------------
// Album
// ---------------------------------------------------------------------------

@Composable
fun AlbumDetailScreen(
    viewModel: LibraryViewModel,
    albumId: Long,
    onBack: () -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val allSongs by viewModel.songs.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    val songs = remember(allSongs, albumId) {
        allSongs.filter { it.albumId == albumId }.sortedWith(trackOrder)
    }
    val first = songs.firstOrNull()

    LazyColumn(modifier = modifier.fillMaxSize()) {
        item { DetailTopBar(onBack = onBack) }

        if (first == null) {
            item { NotFoundMessage("Album introuvable.") }
            return@LazyColumn
        }

        item {
            val artists = songs.map { it.artist }.distinct()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Artwork(
                    songId = first.id,
                    albumId = albumId,
                    sizePx = 600,
                    modifier = Modifier
                        .widthIn(max = 280.dp)
                        .fillMaxWidth(0.75f)
                        .aspectRatio(1f),
                    cornerRadius = 18.dp
                )
                Spacer(Modifier.size(18.dp))
                Text(
                    text = first.album,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = (if (artists.size == 1) artists[0] else "Artistes variés") +
                            " · " + plural(songs.size, "morceau", "morceaux") +
                            " · " + totalDuration(songs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        item {
            PlayButtons(
                onPlay = { viewModel.playFrom(songs, 0) },
                onShuffle = { viewModel.playFrom(songs.shuffled(), 0) }
            )
        }

        songItems(
            songs = songs,
            currentMediaId = playerState.mediaId,
            favoriteIds = favoriteIds,
            onPlay = { viewModel.playFrom(songs, it) },
            onToggleFavorite = viewModel::toggleFavorite,
            onAddToPlaylist = onAddToPlaylist
        )
    }
}

// ---------------------------------------------------------------------------
// Artiste
// ---------------------------------------------------------------------------

@Composable
fun ArtistDetailScreen(
    viewModel: LibraryViewModel,
    artistName: String,
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val allSongs by viewModel.songs.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    val songs = remember(allSongs, artistName) { allSongs.filter { it.artist == artistName } }
    val albums = remember(songs) { LibraryGroups.albums(songs) }
    val first = songs.firstOrNull()

    LazyColumn(modifier = modifier.fillMaxSize()) {
        item { DetailTopBar(onBack = onBack) }

        if (first == null) {
            item { NotFoundMessage("Artiste introuvable.") }
            return@LazyColumn
        }

        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Artwork(
                    songId = first.id,
                    albumId = first.albumId,
                    sizePx = 400,
                    modifier = Modifier.size(140.dp),
                    cornerRadius = 70.dp          // portrait rond
                )
                Spacer(Modifier.size(16.dp))
                Text(
                    text = artistName,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = plural(albums.size, "album", "albums") + " · " +
                            plural(songs.size, "morceau", "morceaux"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        item {
            PlayButtons(
                onPlay = { viewModel.playFrom(songs, 0) },
                onShuffle = { viewModel.playFrom(songs.shuffled(), 0) }
            )
        }

        item { SectionTitle("Albums") }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(albums, key = { it.id }) { album ->
                    AlbumCard(
                        album = album,
                        onClick = { onOpenAlbum(album.id) },
                        modifier = Modifier.width(140.dp)
                    )
                }
            }
        }

        item { SectionTitle("Morceaux") }
        songItems(
            songs = songs,
            currentMediaId = playerState.mediaId,
            favoriteIds = favoriteIds,
            onPlay = { viewModel.playFrom(songs, it) },
            onToggleFavorite = viewModel::toggleFavorite,
            onAddToPlaylist = onAddToPlaylist
        )
    }
}

// ---------------------------------------------------------------------------
// Dossier
// ---------------------------------------------------------------------------

@Composable
fun FolderDetailScreen(
    viewModel: LibraryViewModel,
    folderPath: String,
    onBack: () -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val allSongs by viewModel.songs.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    val songs = remember(allSongs, folderPath) {
        allSongs.filter { LibraryGroups.folderKey(it) == folderPath }
    }

    LazyColumn(modifier = modifier.fillMaxSize()) {
        item { DetailTopBar(onBack = onBack) }

        if (songs.isEmpty()) {
            item { NotFoundMessage("Dossier introuvable.") }
            return@LazyColumn
        }

        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = folderName(folderPath),
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = (if (folderPath == NO_FOLDER) "" else "$folderPath · ") +
                            plural(songs.size, "morceau", "morceaux") + " · " + totalDuration(songs),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }

        item {
            PlayButtons(
                onPlay = { viewModel.playFrom(songs, 0) },
                onShuffle = { viewModel.playFrom(songs.shuffled(), 0) }
            )
        }

        songItems(
            songs = songs,
            currentMediaId = playerState.mediaId,
            favoriteIds = favoriteIds,
            onPlay = { viewModel.playFrom(songs, it) },
            onToggleFavorite = viewModel::toggleFavorite,
            onAddToPlaylist = onAddToPlaylist
        )
    }
}

// ---------------------------------------------------------------------------
// Éléments communs
// ---------------------------------------------------------------------------

@Composable
private fun DetailTopBar(onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp)
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
        }
    }
}

@Composable
private fun PlayButtons(onPlay: () -> Unit, onShuffle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Button(
            onClick = onPlay,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Lecture")
        }
        FilledTonalButton(
            onClick = onShuffle,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
        ) {
            Icon(Icons.Rounded.Shuffle, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Aléatoire")
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)
    )
}

@Composable
private fun NotFoundMessage(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(48.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun totalDuration(songs: List<SongEntity>): String {
    val minutes = songs.sumOf { it.durationMs } / 60_000
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}