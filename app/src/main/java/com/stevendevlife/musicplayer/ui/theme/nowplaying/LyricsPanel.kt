package com.stevendevlife.musicplayer.ui.theme.nowplaying

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.lyrics.LrcParser
import com.stevendevlife.musicplayer.data.lyrics.LyricLine
import com.stevendevlife.musicplayer.data.repository.LyricsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf

/** Panneau de paroles : prend la place de la pochette dans l'écran de lecture. */
@Composable
fun LyricsPanel(
    songId: Long?,
    isPlaying: Boolean,
    accent: Color,
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier
) {
    val entity by remember(songId) {
        if (songId != null) viewModel.lyricsFlow(songId) else flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = null)
    val current = entity

    // À l'ouverture et à chaque changement de morceau : recherche (selon les réglages)
    LaunchedEffect(songId) {
        if (songId != null) viewModel.loadLyrics(songId)
    }

    val parsed = remember(current?.text) {
        current?.text
            ?.takeIf { it.isNotBlank() }
            ?.let { LrcParser.parse(it) }
            ?.takeIf { it.lines.isNotEmpty() }
    }

    val searching = viewModel.lyricsSearching
    var menuOpen by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && songId != null) viewModel.importLyrics(songId, uri)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
    ) {
        when {
            songId == null || current == null ->
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = accent)

            parsed == null && searching -> SearchingMessage(
                accent = accent,
                modifier = Modifier.align(Alignment.Center)
            )

            parsed == null && current.source == LyricsRepository.SOURCE_INSTRUMENTAL -> InstrumentalMessage(
                modifier = Modifier.align(Alignment.Center)
            )

            parsed == null -> EmptyLyrics(
                offline = viewModel.lyricsOffline,
                onSearchOnline = { viewModel.loadLyrics(songId, force = true, online = true) },
                onImport = { importLauncher.launch(arrayOf("*/*")) },
                onPaste = { showEditor = true },
                modifier = Modifier.align(Alignment.Center)
            )

            parsed.synced -> SyncedLyrics(
                lines = parsed.lines,
                isPlaying = isPlaying,
                accent = accent,
                currentPosition = viewModel::currentPosition,
                onSeek = viewModel::seekTo
            )

            else -> PlainLyrics(lines = parsed.lines)
        }

        if (songId != null && current != null) {
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Options des paroles")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Source : " + sourceLabel(current.source)) },
                        onClick = {},
                        enabled = false
                    )
                    DropdownMenuItem(
                        text = { Text("Chercher en ligne") },
                        onClick = {
                            menuOpen = false
                            viewModel.loadLyrics(songId, force = true, online = true)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Importer un fichier .lrc") },
                        onClick = {
                            menuOpen = false
                            importLauncher.launch(arrayOf("*/*"))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Coller ou modifier les paroles") },
                        onClick = {
                            menuOpen = false
                            showEditor = true
                        }
                    )
                    if (parsed != null) {
                        DropdownMenuItem(
                            text = { Text("Supprimer les paroles") },
                            onClick = {
                                menuOpen = false
                                viewModel.clearLyrics(songId)
                            }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text("Rechercher à nouveau") },
                            onClick = {
                                menuOpen = false
                                viewModel.loadLyrics(songId, force = true)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showEditor && songId != null) {
        LyricsEditDialog(
            initial = current?.text.orEmpty(),
            onSave = { text ->
                viewModel.saveLyrics(songId, text)
                showEditor = false
            },
            onDismiss = { showEditor = false }
        )
    }
}

// ---------------------------------------------------------------------------
// Paroles synchronisées
// ---------------------------------------------------------------------------

@Composable
private fun SyncedLyrics(
    lines: List<LyricLine>,
    isPlaying: Boolean,
    accent: Color,
    currentPosition: () -> Long,
    onSeek: (Long) -> Unit
) {
    val listState = rememberLazyListState()
    var position by remember { mutableLongStateOf(currentPosition()) }

    LaunchedEffect(isPlaying, lines) {
        position = currentPosition()
        while (isPlaying) {
            delay(150)
            position = currentPosition()
        }
    }

    val activeIndex by remember(lines) {
        derivedStateOf { LrcParser.activeLineIndex(lines, position) }
    }

    // La ligne en cours reste au premier tiers de la zone, sauf pendant un défilement à la main
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && !listState.isScrollInProgress) {
            listState.animateScrollToItem(activeIndex, -listState.layoutInfo.viewportSize.height / 3)
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 96.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(lines) { index, line ->
            val active = index == activeIndex
            Text(
                text = line.text.ifBlank { "♪" },
                style = if (active) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSeek(line.timeMs) }
                    .padding(vertical = 8.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Paroles non synchronisées
// ---------------------------------------------------------------------------

@Composable
private fun PlainLyrics(lines: List<LyricLine>) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 56.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(lines) { _, line ->
            if (line.text.isBlank()) {
                Spacer(Modifier.height(16.dp))
            } else {
                Text(
                    text = line.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// États sans paroles
// ---------------------------------------------------------------------------

@Composable
private fun SearchingMessage(accent: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = accent)
        Text(
            text = "Recherche des paroles…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}

@Composable
private fun InstrumentalMessage(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("♪", style = MaterialTheme.typography.displaySmall)
        Text(
            text = "Morceau instrumental",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun EmptyLyrics(
    offline: Boolean,
    onSearchOnline: () -> Unit,
    onImport: () -> Unit,
    onPaste: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.Lyrics,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(36.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Pas de paroles pour ce morceau.",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            text = if (offline) "Pas de connexion : la recherche en ligne est impossible."
            else "Cherche-les en ligne, importe un fichier .lrc ou colle-les.",
            style = MaterialTheme.typography.bodyMedium,
            color = if (offline) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )
        FilledTonalButton(onClick = onSearchOnline) { Text("Chercher en ligne") }
        TextButton(onClick = onImport) { Text("Importer un .lrc") }
        TextButton(onClick = onPaste) { Text("Coller les paroles") }
    }
}

@Composable
private fun LyricsEditDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paroles") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                minLines = 6,
                maxLines = 12,
                placeholder = { Text("Colle les paroles, ou du texte au format .lrc") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onSave(text) }) { Text("Enregistrer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

private fun sourceLabel(source: String?): String = when (source) {
    LyricsRepository.SOURCE_FILE -> "fichier .lrc"
    LyricsRepository.SOURCE_TAG -> "tags du fichier"
    LyricsRepository.SOURCE_ONLINE -> "LRCLIB (en ligne)"
    LyricsRepository.SOURCE_IMPORT -> "fichier importé"
    LyricsRepository.SOURCE_MANUAL -> "saisie manuelle"
    LyricsRepository.SOURCE_INSTRUMENTAL -> "LRCLIB (instrumental)"
    else -> "aucune"
}