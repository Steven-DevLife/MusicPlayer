package com.stevendevlife.musicplayer.ui.theme.library

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.library.AlbumItem
import com.stevendevlife.musicplayer.data.library.ArtistItem
import com.stevendevlife.musicplayer.data.library.FolderItem
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.theme.components.ScreenHeader

private enum class Section(val label: String) {
    Songs("Morceaux"),
    Albums("Albums"),
    Artists("Artistes"),
    Folders("Dossiers")
}

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    hasPermission: Boolean,
    permissionDenied: Boolean,
    onRequestPermission: () -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    onOpenAlbum: (AlbumItem) -> Unit,
    onOpenArtist: (ArtistItem) -> Unit,
    onOpenFolder: (FolderItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    // La section choisie est conservée quand on ouvre un détail puisqu'on revient
    var sectionIndex by rememberSaveable { mutableIntStateOf(0) }
    val section = Section.entries[sectionIndex]

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Bibliothèque",
            subtitle = if (!hasPermission) null else when (section) {
                Section.Songs -> plural(songs.size, "morceau", "morceaux")
                Section.Albums -> plural(albums.size, "album", "albums")
                Section.Artists -> plural(artists.size, "artiste", "artistes")
                Section.Folders -> plural(folders.size, "dossier", "dossiers")
            }
        )

        if (!hasPermission) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Autorise l'accès à tes fichiers audio pour voir ta musique.",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier.padding(top = 16.dp)
                ) {
                    Text(if (permissionDenied) "Ouvrir les réglages" else "Autoriser l'accès")
                }
            }
            return@Column
        }

        // Pastilles de sections (défilantes si l'écran est étroit ou le texte agrandi)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Section.entries.forEachIndexed { index, s ->
                SectionChip(
                    label = s.label,
                    selected = index == sectionIndex,
                    onClick = { sectionIndex = index }
                )
            }
        }

        if (viewModel.isScanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        val contentModifier = Modifier.weight(1f)
        when (section) {
            Section.Songs -> SongList(
                songs = songs,
                currentMediaId = playerState.mediaId,
                favoriteIds = favoriteIds,
                emptyMessage = if (viewModel.isScanning) "Analyse en cours…"
                else "Aucune musique trouvée sur cet appareil",
                onPlay = { viewModel.playFrom(songs, it) },
                onToggleFavorite = viewModel::toggleFavorite,
                onAddToPlaylist = onAddToPlaylist,
                modifier = contentModifier
            )

            Section.Albums -> AlbumsGrid(albums = albums, onOpen = onOpenAlbum, modifier = contentModifier)
            Section.Artists -> ArtistsList(artists = artists, onOpen = onOpenArtist, modifier = contentModifier)
            Section.Folders -> FoldersList(folders = folders, onOpen = onOpenFolder, modifier = contentModifier)
        }
    }
}

@Composable
private fun SectionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHighest
            )
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface
        )
    }
}