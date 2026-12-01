# Jalon 11 : Albums, Artistes et Dossiers

Résultat attendu : l'onglet Bibliothèque a maintenant 4 sections, comme dans la maquette, sélectionnables par des pastilles : **Morceaux**, **Albums**, **Artistes**, **Dossiers**.

- **Albums** : grille de pochettes (le nombre de colonnes s'adapte à l'écran).
- **Artistes** : liste avec le nombre d'albums et de morceaux.
- **Dossiers** : liste des dossiers de ton téléphone qui contiennent de la musique.
- Un toucher ouvre une **page de détail** :
  - **Album** : grande pochette, titre, artiste, durée totale, boutons « Lecture » et « Aléatoire », liste des morceaux dans l'ordre des pistes ;
  - **Artiste** : portrait, ses albums en ligne défilante, tous ses morceaux ;
  - **Dossier** : ses morceaux avec les mêmes boutons.

Le bouton Retour revient à la section où tu étais, avec la même position de défilement.

## Comment ça marche

Les albums, artistes et dossiers sont **regroupés à partir de la liste des morceaux** déjà en mémoire, en arrière-plan, et se mettent à jour tout seuls après un scan. Aucune table de base de données n'est ajoutée : **pas de migration, pas de désinstallation**.

Le tri alphabétique utilise les règles de ta langue (« Été » est classé avec les E, pas après le Z).

Fichiers concernés :

| Fichier | Action |
|---|---|
| `data/library/LibraryGroups.kt` | créer (nouveau package `data/library`) |
| `ui/library/LibraryViewModel.kt` | 3 ajouts |
| `ui/library/SongList.kt` | remplacer |
| `ui/library/LibraryLists.kt` | créer |
| `ui/library/LibraryDetailScreens.kt` | créer |
| `ui/library/LibraryScreen.kt` | remplacer |
| `ui/app/Destination.kt` | ajouter des routes |
| `ui/app/MusicPlayerApp.kt` | 3 modifications |

---

## 1. `data/library/LibraryGroups.kt`

```kotlin
package com.stevendevlife.musicplayer.data.library

import com.stevendevlife.musicplayer.data.local.SongEntity
import java.text.Collator

/** Nom affiché pour les morceaux dont le dossier n'est pas connu. */
const val NO_FOLDER = "(sans dossier)"

data class AlbumItem(
    val id: Long,                 // identifiant d'album MediaStore
    val title: String,
    val artist: String,
    val songCount: Int,
    val coverSongId: Long         // un morceau de l'album, pour charger la pochette
)

data class ArtistItem(
    val name: String,
    val songCount: Int,
    val albumCount: Int,
    val coverSongId: Long,
    val coverAlbumId: Long
)

data class FolderItem(
    val path: String,             // ex. "Music/Reggae"
    val songCount: Int
)

object LibraryGroups {

    // Tri selon la langue de l'appareil : accents et majuscules gérés correctement
    private val collator: Collator = Collator.getInstance().apply { strength = Collator.PRIMARY }

    fun albums(songs: List<SongEntity>): List<AlbumItem> =
        songs.groupBy { it.albumId }
            .map { (id, list) ->
                val artists = list.map { it.artist }.distinct()
                AlbumItem(
                    id = id,
                    title = list.first().album,
                    artist = if (artists.size == 1) artists[0] else "Artistes variés",
                    songCount = list.size,
                    coverSongId = list.first().id
                )
            }
            .sortedWith(compareBy(collator) { it.title })

    fun artists(songs: List<SongEntity>): List<ArtistItem> =
        songs.groupBy { it.artist }
            .map { (name, list) ->
                ArtistItem(
                    name = name,
                    songCount = list.size,
                    albumCount = list.map { it.albumId }.distinct().size,
                    coverSongId = list.first().id,
                    coverAlbumId = list.first().albumId
                )
            }
            .sortedWith(compareBy(collator) { it.name })

    fun folders(songs: List<SongEntity>): List<FolderItem> =
        songs.groupBy { it.folder.ifBlank { NO_FOLDER } }
            .map { (path, list) -> FolderItem(path, list.size) }
            .sortedWith(compareBy(collator) { it.path })

    fun folderKey(song: SongEntity): String = song.folder.ifBlank { NO_FOLDER }
}
```

## 2. `ui/library/LibraryViewModel.kt` : 3 ajouts

**a)** Ajoute ces imports :

```kotlin
import com.stevendevlife.musicplayer.data.library.LibraryGroups
```

**b)** Dans la classe, après `val playlists = ...`, ajoute :

```kotlin
    // --- Regroupements (recalculés en arrière-plan quand la bibliothèque change) ---
    val albums = repository.songs.map { LibraryGroups.albums(it) }
        .flowOn(Dispatchers.Default).asState(emptyList())
    val artists = repository.songs.map { LibraryGroups.artists(it) }
        .flowOn(Dispatchers.Default).asState(emptyList())
    val folders = repository.songs.map { LibraryGroups.folders(it) }
        .flowOn(Dispatchers.Default).asState(emptyList())
```

(`map`, `flowOn` et `Dispatchers` sont déjà importés depuis le jalon 7.)

## 3. `ui/library/SongList.kt` (remplace le fichier)

Même rendu qu'avant. Nouveauté : les lignes de morceaux sont aussi disponibles sous forme de fonction `songItems`, pour les pages de détail qui mélangent un en-tête et une liste.

```kotlin
package com.stevendevlife.musicplayer.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.components.Artwork

@Composable
fun SongList(
    songs: List<SongEntity>,
    currentMediaId: String?,
    favoriteIds: Set<Long>,
    emptyMessage: String,
    onPlay: (index: Int) -> Unit,
    onToggleFavorite: (songId: Long) -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier,
    onRemoveFromPlaylist: ((SongEntity) -> Unit)? = null,
    showFolder: Boolean = false
) {
    if (songs.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(emptyMessage, textAlign = TextAlign.Center)
        }
        return
    }

    LazyColumn(modifier = modifier) {
        songItems(
            songs = songs,
            currentMediaId = currentMediaId,
            favoriteIds = favoriteIds,
            onPlay = onPlay,
            onToggleFavorite = onToggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            onRemoveFromPlaylist = onRemoveFromPlaylist,
            showFolder = showFolder
        )
    }
}

/** Les lignes de morceaux, utilisables dans n'importe quelle LazyColumn. */
fun LazyListScope.songItems(
    songs: List<SongEntity>,
    currentMediaId: String?,
    favoriteIds: Set<Long>,
    onPlay: (index: Int) -> Unit,
    onToggleFavorite: (songId: Long) -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    onRemoveFromPlaylist: ((SongEntity) -> Unit)? = null,
    showFolder: Boolean = false
) {
    itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
        SongRow(
            song = song,
            isCurrent = song.id.toString() == currentMediaId,
            isFavorite = song.id in favoriteIds,
            showFolder = showFolder,
            onClick = { onPlay(index) },
            onToggleFavorite = { onToggleFavorite(song.id) },
            onAddToPlaylist = { onAddToPlaylist(song) },
            onRemoveFromPlaylist = onRemoveFromPlaylist?.let { remove -> { remove(song) } }
        )
    }
}

@Composable
private fun SongRow(
    song: SongEntity,
    isCurrent: Boolean,
    isFavorite: Boolean,
    showFolder: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)?
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Artwork(
                songId = song.id,
                albumId = song.albumId,
                sizePx = 128,
                modifier = Modifier.size(48.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${song.artist} · ${formatDuration(song.durationMs)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showFolder && song.folder.isNotBlank()) {
                    Text(
                        text = song.folder,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                tint = if (isFavorite) MaterialTheme.colorScheme.primary
                       else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Plus d'options")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Ajouter à une playlist") },
                    onClick = {
                        menuOpen = false
                        onAddToPlaylist()
                    }
                )
                if (onRemoveFromPlaylist != null) {
                    DropdownMenuItem(
                        text = { Text("Retirer de cette playlist") },
                        onClick = {
                            menuOpen = false
                            onRemoveFromPlaylist()
                        }
                    )
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
```

## 4. `ui/library/LibraryLists.kt` (nouveau)

La grille d'albums, la liste des artistes, la liste des dossiers, et la carte d'album (réutilisée sur la page d'un artiste).

```kotlin
package com.stevendevlife.musicplayer.ui.library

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stevendevlife.musicplayer.data.library.AlbumItem
import com.stevendevlife.musicplayer.data.library.ArtistItem
import com.stevendevlife.musicplayer.data.library.FolderItem
import com.stevendevlife.musicplayer.data.library.NO_FOLDER
import com.stevendevlife.musicplayer.ui.components.Artwork

@Composable
private fun EmptyMessage(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

// ---------------------------------------------------------------------------
// Albums
// ---------------------------------------------------------------------------

@Composable
fun AlbumsGrid(
    albums: List<AlbumItem>,
    onOpen: (AlbumItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (albums.isEmpty()) {
        EmptyMessage("Aucun album pour l'instant.", modifier)
        return
    }
    // Le nombre de colonnes s'adapte à la largeur de l'écran
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = modifier
    ) {
        items(albums, key = { it.id }) { album ->
            AlbumCard(album = album, onClick = { onOpen(album) })
        }
    }
}

@Composable
fun AlbumCard(album: AlbumItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Artwork(
            songId = album.coverSongId,
            albumId = album.id,
            sizePx = 300,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            cornerRadius = 14.dp
        )
        Text(
            text = album.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = album.artist,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ---------------------------------------------------------------------------
// Artistes
// ---------------------------------------------------------------------------

@Composable
fun ArtistsList(
    artists: List<ArtistItem>,
    onOpen: (ArtistItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (artists.isEmpty()) {
        EmptyMessage("Aucun artiste pour l'instant.", modifier)
        return
    }
    LazyColumn(modifier = modifier) {
        items(artists, key = { it.name }) { artist ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(artist) }
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Artwork(
                    songId = artist.coverSongId,
                    albumId = artist.coverAlbumId,
                    sizePx = 128,
                    modifier = Modifier.size(56.dp),
                    cornerRadius = 28.dp          // portrait rond
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = artist.name,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${plural(artist.albumCount, "album", "albums")} · " +
                                plural(artist.songCount, "morceau", "morceaux"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Dossiers
// ---------------------------------------------------------------------------

@Composable
fun FoldersList(
    folders: List<FolderItem>,
    onOpen: (FolderItem) -> Unit,
    modifier: Modifier = Modifier
) {
    if (folders.isEmpty()) {
        EmptyMessage("Aucun dossier pour l'instant.", modifier)
        return
    }
    LazyColumn(modifier = modifier) {
        items(folders, key = { it.path }) { folder ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(folder) }
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folderName(folder.path),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (folder.path == NO_FOLDER) plural(folder.songCount, "morceau", "morceaux")
                               else "${folder.path} · ${plural(folder.songCount, "morceau", "morceaux")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** "Music/Reggae" -> "Reggae" */
fun folderName(path: String): String =
    if (path == NO_FOLDER) path else path.substringAfterLast('/')

fun plural(count: Int, one: String, many: String): String =
    if (count <= 1) "$count $one" else "$count $many"
```

## 5. `ui/library/LibraryDetailScreens.kt` (nouveau)

Les trois pages de détail : album, artiste, dossier.

```kotlin
package com.stevendevlife.musicplayer.ui.library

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
import com.stevendevlife.musicplayer.ui.components.Artwork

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
```

## 6. `ui/library/LibraryScreen.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.ui.library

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
import com.stevendevlife.musicplayer.ui.components.ScreenHeader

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

    // La section choisie est conservée quand on ouvre un détail puis qu'on revient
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
```

## 7. `ui/app/Destination.kt` : ajoute les routes

À la suite des routes existantes :

```kotlin
const val ROUTE_ALBUM = "album/{id}"
const val ROUTE_ARTIST = "artist/{name}"
const val ROUTE_FOLDER = "folder/{path}"

fun albumRoute(id: Long) = "album/$id"
// Les noms peuvent contenir « / » ou d'autres caractères : on les encode pour la navigation
fun artistRoute(name: String) = "artist/${android.net.Uri.encode(name)}"
fun folderRoute(path: String) = "folder/${android.net.Uri.encode(path)}"
```

## 8. `ui/app/MusicPlayerApp.kt` : 3 modifications

**a)** Ajoute ces imports :

```kotlin
import com.stevendevlife.musicplayer.ui.library.AlbumDetailScreen
import com.stevendevlife.musicplayer.ui.library.ArtistDetailScreen
import com.stevendevlife.musicplayer.ui.library.FolderDetailScreen
```

**b)** Dans le calcul de `selectedTab`, les pages de détail de la bibliothèque doivent garder l'onglet Bibliothèque sélectionné :

```kotlin
    val selectedTab: Destination? = when (backStackEntry?.destination?.route) {
        Destination.Home.route -> Destination.Home
        Destination.Library.route, ROUTE_ALBUM, ROUTE_ARTIST, ROUTE_FOLDER -> Destination.Library
        Destination.Playlists.route, ROUTE_PLAYLIST, ROUTE_FAVORITES -> Destination.Playlists
        Destination.Search.route -> Destination.Search
        else -> null
    }
```

**c)** Dans le `NavHost`, remplace l'appel à `LibraryScreen(...)` et ajoute les trois nouvelles pages juste après :

```kotlin
                            composable(Destination.Library.route) {
                                LibraryScreen(
                                    viewModel = libraryVm,
                                    hasPermission = permissions.hasAudio,
                                    permissionDenied = permissions.audioDenied,
                                    onRequestPermission = {
                                        if (permissions.audioDenied) permissions.openAppSettings()
                                        else permissions.requestAudio()
                                    },
                                    onAddToPlaylist = { songToAdd = it },
                                    onOpenAlbum = { navController.navigate(albumRoute(it.id)) },
                                    onOpenArtist = { navController.navigate(artistRoute(it.name)) },
                                    onOpenFolder = { navController.navigate(folderRoute(it.path)) }
                                )
                            }

                            composable(
                                route = ROUTE_ALBUM,
                                arguments = listOf(navArgument("id") { type = NavType.LongType })
                            ) { entry ->
                                AlbumDetailScreen(
                                    viewModel = libraryVm,
                                    albumId = entry.arguments?.getLong("id") ?: 0L,
                                    onBack = { navController.popBackStack() },
                                    onAddToPlaylist = { songToAdd = it }
                                )
                            }

                            composable(
                                route = ROUTE_ARTIST,
                                arguments = listOf(navArgument("name") { type = NavType.StringType })
                            ) { entry ->
                                ArtistDetailScreen(
                                    viewModel = libraryVm,
                                    artistName = entry.arguments?.getString("name") ?: "",
                                    onBack = { navController.popBackStack() },
                                    onOpenAlbum = { navController.navigate(albumRoute(it)) },
                                    onAddToPlaylist = { songToAdd = it }
                                )
                            }

                            composable(
                                route = ROUTE_FOLDER,
                                arguments = listOf(navArgument("path") { type = NavType.StringType })
                            ) { entry ->
                                FolderDetailScreen(
                                    viewModel = libraryVm,
                                    folderPath = entry.arguments?.getString("path") ?: "",
                                    onBack = { navController.popBackStack() },
                                    onAddToPlaylist = { songToAdd = it }
                                )
                            }
```

---

## Test

1. **Run** (sans désinstaller). Ouvre l'onglet **Bibliothèque** : 4 pastilles (Morceaux est sélectionnée). Le sous-titre change selon la section : « 1 248 morceaux », « 96 albums », etc.
2. **Albums** : grille de pochettes (2 colonnes sur téléphone). Ouvre un album : grande pochette, titre, artiste, durée totale, boutons Lecture et Aléatoire, morceaux dans l'ordre des pistes. « Lecture » lance l'album depuis le début ; « Aléatoire » le mélange. Le compteur de l'écran de lecture indique le nombre de pistes.
3. **Artistes** : liste triée avec portraits ronds. Ouvre un artiste : ses albums en ligne défilante (un toucher ouvre l'album), puis tous ses morceaux.
4. **Dossiers** : liste des dossiers de ton téléphone. Ouvre-en un : ses morceaux et les mêmes boutons.
5. **Retour** : revient à la section où tu étais, avec la même position de défilement.
6. **Tri et accents** : un artiste ou un album qui commence par « É » doit être classé avec les E.
7. **Noms spéciaux** : si tu as un artiste dont le nom contient un « / » ou un caractère spécial (par exemple « AC/DC »), ouvre sa page : le nom doit s'afficher correctement.
8. **Favoris, menu ⋮, playlists** depuis les pages de détail : tout fonctionne comme dans la liste des morceaux.
9. **Responsive** : en paysage ou sur tablette, la grille d'albums passe à plus de colonnes. Avec un texte agrandi, les pastilles défilent horizontalement sans être coupées.

## Si ça ne marche pas

- **Le nom de l'artiste ou du dossier apparaît encodé** (par exemple `AC%2FDC`) : ta version de Navigation ne décode pas les arguments. Dans `MusicPlayerApp.kt`, entoure la valeur de `android.net.Uri.decode(...)` pour l'artiste (`artistName = android.net.Uri.decode(entry.arguments?.getString("name") ?: "")`) et pour le dossier.
- **« Album introuvable » en ouvrant un album** : l'identifiant d'album n'est pas transmis. Vérifie `albumRoute(it.id)` et `navArgument("id") { type = NavType.LongType }`.
- **`Conflicting overloads` ou `Redeclaration`** : un ancien fichier définit déjà `plural`, `folderName` ou `AlbumCard`. Cherche le nom dans le projet.
- **`Unresolved reference: Collator`** : ajoute l'import `java.text.Collator`.
- **`Unresolved reference: ...Icons.Rounded.Folder`** : vérifie la dépendance `material-icons-extended` (jalon 5).
- **Erreur sur `compareBy(collator) { ... }`** : mets à jour Kotlin, ou remplace par `.sortedBy { it.title.lowercase() }`.
- **Une erreur dans `SongList.kt` après le remplacement** : vérifie qu'aucune autre fonction `SongRow` ou `songItems` n'existe ailleurs.
- **Autre erreur** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté.

## Après le test

```
git add .
git commit -m "Jalon 11 : albums, artistes, dossiers et pages de détail"
git tag v0.11
git push --tags
git push
```

## Prochain jalon

Le **jalon 12** refait l'**écran de lecture** d'après la maquette (couleurs tirées de la pochette, boutons « Paroles » et « File d'attente »), avec une version **paysage et tablette** (pochette à gauche, commandes à droite) et un **panneau « File d'attente »** qui glisse depuis le bas, avec réorganisation et suppression de morceaux.
