# Jalon 12 : l'écran de lecture

Résultat attendu : l'écran de lecture de la maquette, adapté à toutes les tailles d'écran, avec un panneau « File d'attente » modifiable.

**L'écran**
- Fond en dégradé tiré de la couleur de la pochette, avec une transition douce d'un morceau à l'autre.
- Barre du haut : flèche pour réduire, « EN LECTURE », menu ⋮ (ajouter à une playlist, voir l'album, voir l'artiste).
- Grande pochette, titre, artiste, cœur des favoris.
- Barre de progression, boutons aléatoire / précédent / lecture-pause / suivant / répéter, tous colorés avec l'accent de la pochette.
- Pastille **File d'attente**.

**Responsive**
- **Portrait** : pochette au-dessus, commandes en dessous. La pochette s'adapte à la hauteur disponible (jusqu'à 420 dp sur tablette), et la page défile si le texte est très agrandi.
- **Paysage et tablette en paysage** : deux colonnes, pochette à gauche, commandes à droite.

**Panneau File d'attente** (feuille qui glisse depuis le bas)
- liste de tous les morceaux de la file, le morceau en cours en couleur, ouverte directement à sa position ;
- un toucher saute à ce morceau ;
- **réorganiser** : maintiens et fais glisser la poignée à gauche ;
- **retirer** : la croix à droite.

Les modifications sont appliquées au vrai lecteur : « Suivant » et « Précédent » suivent le nouvel ordre, et la file modifiée est sauvegardée pour le prochain lancement.

## Ce qui n'est pas dans ce jalon

- **Paroles** : la pastille « Paroles » de la maquette arrivera avec le jalon des paroles, pour ne pas afficher un bouton qui ne fait rien.
- Pas de défilement automatique pendant un glisser dans la file : pour déplacer un morceau très loin, fais-le en plusieurs étapes.
- Avec la lecture aléatoire active, la liste montre l'ordre de la file, pas l'ordre de lecture (un message le précise dans le panneau).

Pas de migration, pas de nouvelle dépendance, **pas besoin de désinstaller**.

Fichiers concernés :

| Fichier | Action |
|---|---|
| `player/PlayerConnection.kt` | 4 modifications |
| `ui/nowplaying/PlayerViewModel.kt` | remplacer |
| `ui/nowplaying/QueueSheet.kt` | créer |
| `ui/nowplaying/NowPlayingScreen.kt` | remplacer |
| `ui/app/MusicPlayerApp.kt` | 1 modification |

---

## 1. `player/PlayerConnection.kt` : 4 modifications

**a)** Ajoute cette classe (hors de `PlayerConnection`, à côté de `PlayerUiState`) :

```kotlin
/** Un morceau de la file d'attente, tel que l'affiche le panneau. */
data class QueueEntry(
    val mediaId: String,
    val title: String,
    val artist: String,
    val albumId: Long
)
```

**b)** Dans la classe `PlayerConnection`, à côté de `_state`, ajoute :

```kotlin
    // Incrémenté à chaque changement de la file : le panneau se recharge quand il bouge
    private val _queueVersion = MutableStateFlow(0)
    val queueVersion: StateFlow<Int> = _queueVersion.asStateFlow()
```

**c)** Remplace l'objet `listener` et ajoute une ligne dans `connect()` après `publish(c)` :

```kotlin
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(player)
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) _queueVersion.value++
        }
    }
```

```kotlin
            c.addListener(listener)
            publish(c)
            _queueVersion.value++          // <-- nouveau
```

**d)** Ajoute ces fonctions dans la classe :

```kotlin
    /** Lit la file actuelle (à appeler sur le thread principal). */
    fun readQueue(): List<QueueEntry> {
        val c = controller ?: return emptyList()
        return List(c.mediaItemCount) { index ->
            val item = c.getMediaItemAt(index)
            QueueEntry(
                mediaId = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                albumId = item.mediaMetadata.extras?.getLong(EXTRA_ALBUM_ID) ?: 0L
            )
        }
    }

    fun moveQueueItem(from: Int, to: Int) { controller?.moveMediaItem(from, to) }

    fun removeQueueItem(index: Int) { controller?.removeMediaItem(index) }

    fun playQueueItem(index: Int) {
        val c = controller ?: return
        c.seekToDefaultPosition(index)
        c.play()
    }
```

## 2. `ui/nowplaying/PlayerViewModel.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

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
```

## 3. `ui/nowplaying/QueueSheet.kt` (nouveau)

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.player.QueueEntry
import com.stevendevlife.musicplayer.ui.components.Artwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    viewModel: PlayerViewModel,
    currentMediaId: String?,
    shuffleEnabled: Boolean,
    onDismiss: () -> Unit
) {
    val queueVersion by viewModel.queueVersion.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    // Copie locale de la file : le glisser-déposer la modifie tout de suite,
    // et le vrai lecteur est mis à jour une seule fois, au moment où on lâche.
    val items = remember { mutableStateListOf<QueueEntry>() }
    val dragState = remember {
        DragDropState(listState, items) { from, to -> viewModel.moveQueueItem(from, to) }
    }

    // Recharge depuis le lecteur à chaque changement de la file (sauf pendant un glissement)
    LaunchedEffect(queueVersion) {
        if (dragState.draggedKey == null) {
            items.clear()
            items.addAll(viewModel.readQueue())
        }
    }

    // À l'ouverture, on se place sur le morceau en cours
    var scrolled by remember { mutableStateOf(false) }
    LaunchedEffect(items.size) {
        if (!scrolled && items.isNotEmpty()) {
            scrolled = true
            val current = items.indexOfFirst { it.mediaId == currentMediaId }
            if (current > 2) listState.scrollToItem(current - 2)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("File d'attente", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = if (items.size <= 1) "${items.size} morceau" else "${items.size} morceaux",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (shuffleEnabled) {
                Text(
                    text = "Lecture aléatoire : l'ordre de lecture diffère de cet affichage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                itemsIndexed(items, key = { _, entry -> entry.mediaId }) { index, entry ->
                    QueueRow(
                        entry = entry,
                        index = index,
                        isCurrent = entry.mediaId == currentMediaId,
                        dragState = dragState,
                        onClick = { viewModel.playQueueItem(index) },
                        onRemove = {
                            val position = items.indexOfFirst { it.mediaId == entry.mediaId }
                            if (position >= 0) {
                                items.removeAt(position)
                                viewModel.removeQueueItem(position)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LazyItemScope.QueueRow(
    entry: QueueEntry,
    index: Int,
    isCurrent: Boolean,
    dragState: DragDropState,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val dragging = dragState.draggedKey == entry.mediaId
    val currentIndex by rememberUpdatedState(index)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (dragging) Modifier
                    .zIndex(1f)
                    .graphicsLayer { translationY = dragState.offsetY }
                else Modifier.animateItem()
            )
            .background(
                if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Poignée de déplacement
        Box(
            modifier = Modifier
                .size(48.dp)
                .pointerInput(entry.mediaId) {
                    detectDragGestures(
                        onDragStart = { dragState.start(currentIndex) },
                        onDrag = { change, amount ->
                            change.consume()
                            dragState.drag(amount.y)
                        },
                        onDragEnd = { dragState.end() },
                        onDragCancel = { dragState.end() }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = "Déplacer",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Artwork(
            songId = entry.mediaId.toLongOrNull(),
            albumId = entry.albumId,
            sizePx = 128,
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Retirer de la file",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Gère le glisser-déposer : l'élément suit le doigt, et quand son centre passe sur un voisin
 * ils s'échangent (dans la copie locale). Le lecteur n'est prévenu qu'au relâchement.
 */
private class DragDropState(
    private val listState: LazyListState,
    private val items: SnapshotStateList<QueueEntry>,
    private val onCommit: (from: Int, to: Int) -> Unit
) {
    var draggedKey by mutableStateOf<String?>(null)
        private set
    var offsetY by mutableFloatStateOf(0f)
        private set

    private var startIndex = -1

    fun start(index: Int) {
        if (index !in items.indices) return
        startIndex = index
        draggedKey = items[index].mediaId
        offsetY = 0f
    }

    fun drag(deltaY: Float) {
        val key = draggedKey ?: return
        offsetY += deltaY

        val visible = listState.layoutInfo.visibleItemsInfo
        val current = visible.firstOrNull { it.key == key } ?: return
        // La mise en page n'a pas encore pris en compte le dernier échange : on attend
        if (current.index != items.indexOfFirst { it.mediaId == key }) return

        val center = current.offset + current.size / 2f + offsetY
        val target = visible.firstOrNull {
            it.index != current.index && center >= it.offset && center <= it.offset + it.size
        } ?: return

        // Échange local, puis recalage pour que l'élément ne « saute » pas sous le doigt
        items.add(target.index, items.removeAt(current.index))
        offsetY += (current.offset - target.offset)
    }

    fun end() {
        val key = draggedKey ?: return
        val finalIndex = items.indexOfFirst { it.mediaId == key }
        draggedKey = null
        offsetY = 0f
        if (finalIndex >= 0 && finalIndex != startIndex) onCommit(startIndex, finalIndex)
    }
}
```

## 4. `ui/nowplaying/NowPlayingScreen.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import com.stevendevlife.musicplayer.player.PlayerUiState
import com.stevendevlife.musicplayer.ui.components.ArtworkImage
import com.stevendevlife.musicplayer.ui.components.rememberAccentColor
import com.stevendevlife.musicplayer.ui.components.rememberArtwork
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun NowPlayingScreen(
    onClose: () -> Unit,
    onAddToPlaylist: (songId: Long) -> Unit,
    onOpenAlbum: (albumId: Long) -> Unit,
    onOpenArtist: (artistName: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = viewModel(factory = PlayerViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    var showQueue by rememberSaveable { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    // --- Couleurs dérivées de la pochette ---
    val songId = state.mediaId?.toLongOrNull()
    val artwork = rememberArtwork(songId, state.albumId, sizePx = 600)

    val surface = MaterialTheme.colorScheme.surface
    val fallback = MaterialTheme.colorScheme.primary
    val extracted = rememberAccentColor(artwork, fallback)
    val target = if (abs(extracted.luminance() - surface.luminance()) > 0.15f) extracted else fallback
    val accent by animateColorAsState(target, tween(600), label = "accent")
    val gradientTop = accent.copy(alpha = 0.45f).compositeOver(surface)
    val onAccent = if (accent.luminance() > 0.5f) Color.Black else Color.White

    val body = PlayerBody(
        state = state,
        accent = accent,
        onAccent = onAccent,
        isFavorite = songId != null && songId in favoriteIds,
        onToggleFavorite = { songId?.let(viewModel::toggleFavorite) },
        onPrevious = viewModel::previous,
        onPlayPause = viewModel::togglePlayPause,
        onNext = viewModel::next,
        onShuffle = viewModel::toggleShuffle,
        onRepeat = viewModel::cycleRepeatMode,
        onSeek = viewModel::seekTo,
        currentPosition = viewModel::currentPosition,
        onOpenQueue = { showQueue = true }
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(gradientTop, surface)))
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val landscape = maxWidth > maxHeight

            if (landscape) {
                // Paysage / tablette en paysage : pochette à gauche, commandes à droite
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = 24.dp, top = 8.dp, bottom = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ArtworkImage(
                            bitmap = artwork,
                            cornerRadius = 20.dp,
                            modifier = Modifier.size(minOf(maxHeight - 16.dp, maxWidth * 0.42f, 400.dp))
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        PlayerTopBar(
                            state = state,
                            onClose = onClose,
                            onAddToPlaylist = onAddToPlaylist,
                            onOpenAlbum = onOpenAlbum,
                            onOpenArtist = onOpenArtist
                        )
                        BodyScroller(modifier = Modifier.weight(1f)) { PlayerBodyContent(body) }
                    }
                }
            } else {
                // Portrait
                Column(modifier = Modifier.fillMaxSize()) {
                    PlayerTopBar(
                        state = state,
                        onClose = onClose,
                        onAddToPlaylist = onAddToPlaylist,
                        onOpenAlbum = onOpenAlbum,
                        onOpenArtist = onOpenArtist
                    )
                    BoxWithConstraints(modifier = Modifier.weight(1f)) {
                        // La pochette s'adapte à la place disponible
                        val artSize = minOf(maxWidth - 48.dp, maxHeight * 0.42f, 420.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .heightIn(min = maxHeight),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            ArtworkImage(
                                bitmap = artwork,
                                cornerRadius = 20.dp,
                                modifier = Modifier.size(artSize)
                            )
                            Spacer(Modifier.height(24.dp))
                            PlayerBodyContent(body)
                        }
                    }
                }
            }
        }
    }

    if (showQueue) {
        QueueSheet(
            viewModel = viewModel,
            currentMediaId = state.mediaId,
            shuffleEnabled = state.shuffleEnabled,
            onDismiss = { showQueue = false }
        )
    }
}

/** Zone défilante centrée verticalement (le contenu défile si l'écran est trop petit). */
@Composable
private fun BodyScroller(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight),
            verticalArrangement = Arrangement.Center
        ) {
            content()
        }
    }
}

// ---------------------------------------------------------------------------
// Barre du haut
// ---------------------------------------------------------------------------

@Composable
private fun PlayerTopBar(
    state: PlayerUiState,
    onClose: () -> Unit,
    onAddToPlaylist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (String) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val songId = state.mediaId?.toLongOrNull()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Réduire")
        }
        Text(
            text = "EN LECTURE",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Plus d'options")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (songId != null) {
                    DropdownMenuItem(
                        text = { Text("Ajouter à une playlist") },
                        onClick = {
                            menuOpen = false
                            onAddToPlaylist(songId)
                        }
                    )
                }
                if (state.albumId > 0) {
                    DropdownMenuItem(
                        text = { Text("Voir l'album") },
                        onClick = {
                            menuOpen = false
                            onOpenAlbum(state.albumId)
                        }
                    )
                }
                if (!state.artist.isNullOrBlank()) {
                    DropdownMenuItem(
                        text = { Text("Voir l'artiste") },
                        onClick = {
                            menuOpen = false
                            onOpenArtist(state.artist)
                        }
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Titre, progression, commandes
// ---------------------------------------------------------------------------

private class PlayerBody(
    val state: PlayerUiState,
    val accent: Color,
    val onAccent: Color,
    val isFavorite: Boolean,
    val onToggleFavorite: () -> Unit,
    val onPrevious: () -> Unit,
    val onPlayPause: () -> Unit,
    val onNext: () -> Unit,
    val onShuffle: () -> Unit,
    val onRepeat: () -> Unit,
    val onSeek: (Long) -> Unit,
    val currentPosition: () -> Long,
    val onOpenQueue: () -> Unit
)

@Composable
private fun PlayerBodyContent(body: PlayerBody) {
    val state = body.state

    Column(modifier = Modifier.padding(horizontal = 24.dp)) {
        // Titre, artiste, favori
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.title ?: "",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = state.artist ?: "",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = body.onToggleFavorite) {
                Icon(
                    imageVector = if (body.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (body.isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                    tint = if (body.isFavorite) body.accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        SeekBar(
            mediaId = state.mediaId,
            durationMs = state.durationMs,
            isPlaying = state.isPlaying,
            accent = body.accent,
            currentPosition = body.currentPosition,
            onSeek = body.onSeek
        )

        Spacer(Modifier.height(8.dp))

        // Commandes
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = body.onShuffle) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Lecture aléatoire",
                    tint = if (state.shuffleEnabled) body.accent
                           else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = body.onPrevious, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Précédent", modifier = Modifier.size(36.dp))
            }
            FilledIconButton(
                onClick = body.onPlayPause,
                modifier = Modifier.size(72.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = body.accent,
                    contentColor = body.onAccent
                )
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Lecture",
                    modifier = Modifier.size(40.dp)
                )
            }
            IconButton(onClick = body.onNext, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Suivant", modifier = Modifier.size(36.dp))
            }
            IconButton(onClick = body.onRepeat) {
                Icon(
                    imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne
                                  else Icons.Rounded.Repeat,
                    contentDescription = "Répéter",
                    tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) body.accent
                           else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // Pastille « File d'attente » (la pastille « Paroles » viendra avec les paroles)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            PillButton(
                label = if (state.queueSize > 0) "File d'attente · ${state.queueIndex + 1}/${state.queueSize}"
                        else "File d'attente",
                onClick = body.onOpenQueue
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PillButton(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SeekBar(
    mediaId: String?,
    durationMs: Long,
    isPlaying: Boolean,
    accent: Color,
    currentPosition: () -> Long,
    onSeek: (Long) -> Unit
) {
    var position by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, mediaId) {
        position = currentPosition()
        while (isPlaying) {
            if (!dragging) position = currentPosition()
            delay(250)
        }
    }

    val shown = if (dragging) dragValue.toLong() else position

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = shown.coerceIn(0L, maxOf(durationMs, 1L)).toFloat(),
            onValueChange = {
                dragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                val target = dragValue.toLong()
                onSeek(target)
                position = target
                dragging = false
            },
            valueRange = 0f..maxOf(durationMs, 1L).toFloat(),
            enabled = durationMs > 0,
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(shown), style = MaterialTheme.typography.bodySmall)
            Text(formatTime(durationMs), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
```

## 5. `ui/app/MusicPlayerApp.kt` : 1 modification

Dans la partie « Écran de lecture par-dessus tout », remplace l'appel à `NowPlayingScreen(...)` par :

```kotlin
                NowPlayingScreen(
                    onClose = { showNowPlaying = false },
                    onAddToPlaylist = { id ->
                        libraryVm.songs.value.firstOrNull { it.id == id }?.let { songToAdd = it }
                    },
                    onOpenAlbum = { albumId ->
                        showNowPlaying = false
                        navController.navigate(albumRoute(albumId))
                    },
                    onOpenArtist = { name ->
                        showNowPlaying = false
                        navController.navigate(artistRoute(name))
                    },
                    modifier = Modifier.safeDrawingPadding()
                )
```

---

## Test

1. **Run** (sans désinstaller). Lance un morceau et touche le mini-player.
2. **Écran** : dégradé de la couleur de la pochette, grande pochette, titre, artiste, cœur, barre de progression, boutons colorés, pastille « File d'attente · 3/1248 ». Passe au morceau suivant : les couleurs se fondent doucement vers celles du nouvel album.
3. **Menu ⋮** : « Ajouter à une playlist » ouvre le dialogue habituel, « Voir l'album » et « Voir l'artiste » ferment l'écran de lecture et ouvrent les pages de détail du jalon 11.
4. **File d'attente** : touche la pastille. Le panneau s'ouvre sur le morceau en cours (en couleur et en gras).
   - Touche un autre morceau : la lecture saute dessus.
   - **Glisse la poignée** à gauche d'une ligne : la ligne suit ton doigt, les autres s'écartent. Relâche, puis appuie sur Suivant et Précédent : l'ordre suit ta modification.
   - **Croix à droite** : le morceau disparaît de la file.
5. **Persistance** : réorganise la file, mets en pause, ferme l'app depuis les récents, rouvre-la : la file modifiée est là.
6. **Lecture aléatoire** activée : le panneau affiche la phrase d'avertissement.
7. **Paysage** : tourne le téléphone. Pochette à gauche, commandes à droite, la partie droite défile si l'écran est bas.
8. **Texte agrandi** (paramètres du téléphone) : en portrait, la page défile au lieu de couper les boutons.
9. **Tablette ou émulateur « Resizable »** : la pochette grandit jusqu'à 420 dp, le contenu reste centré.
10. **Mode clair et sombre** : les deux restent lisibles.

## Si ça ne marche pas

- **`Unresolved reference: animateItem`** : ta version de Compose est plus ancienne. Remplace `Modifier.animateItem()` par `Modifier.animateItemPlacement()`, ou supprime-la (les lignes s'échangeront sans animation).
- **Erreur sur `ModalBottomSheet`** : mets à jour la version du BOM Compose. L'annotation `@OptIn(ExperimentalMaterial3Api::class)` est déjà là.
- **`Unresolved reference: graphicsLayer` / `zIndex`** : les imports exacts sont `androidx.compose.ui.graphics.graphicsLayer` et `androidx.compose.ui.zIndex`. Corrige-les si Android Studio les signale (`Alt+Entrée`).
- **Le glisser-déposer saute ou rate des positions** : dis-moi si c'est au début du glissement ou au milieu, sur quel téléphone, et décris ce que tu vois.
- **Le panneau est vide** : la file n'est pas lue. Vérifie les 4 modifications de `PlayerConnection.kt`, surtout `_queueVersion.value++` dans le `listener` et dans `connect()`.
- **Le morceau ne change pas en touchant une ligne** : vérifie `playQueueItem` dans `PlayerConnection.kt` et `QueueRow` dans `QueueSheet.kt`.
- **Après un déplacement, l'ordre revient en arrière** : la commande n'est pas passée au lecteur : vérifie `moveQueueItem` et la lambda de `DragDropState`.
- **`NowPlayingScreen` ne compile pas dans `MusicPlayerApp.kt`** : tu n'as pas remplacé l'appel (étape 5), il lui manque 3 paramètres.
- **Autre erreur** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté.

## Après le test

```
git add .
git commit -m "Jalon 12 : écran de lecture refait, paysage/tablette, file d'attente modifiable"
git tag v0.12
git push --tags
git push
```

## Prochain jalon

Le **jalon 13** apporte ta fonctionnalité de départ : les **paroles**. Lecture des fichiers `.lrc` placés à côté des morceaux et des paroles intégrées aux tags, affichage **synchronisé ligne par ligne** dans l'écran de lecture avec la pastille « Paroles » de la maquette, et mise en cache. La récupération en ligne viendra juste après, dans un jalon à part.
