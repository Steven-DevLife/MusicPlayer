package com.stevendevlife.musicplayer.ui.theme.nowplaying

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
import com.stevendevlife.musicplayer.ui.theme.components.ArtworkImage
import com.stevendevlife.musicplayer.ui.theme.components.rememberAccentColor
import com.stevendevlife.musicplayer.ui.theme.components.rememberArtwork
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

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
            val screenWidth = maxWidth
            val screenHeight = maxHeight
            val landscape = screenWidth > screenHeight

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
                            modifier = Modifier.size(minOf(screenHeight - 16.dp, screenWidth * 0.42f, 400.dp))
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
            delay(250.milliseconds)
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