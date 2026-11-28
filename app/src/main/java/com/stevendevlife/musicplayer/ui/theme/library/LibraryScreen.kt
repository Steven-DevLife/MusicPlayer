package com.stevendevlife.musicplayer.ui.theme.library

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stevendevlife.musicplayer.data.local.SongEntity
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.LocalFocusManager

private val audioPermission =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

private val tabTitles = listOf("Morceaux", "Favoris", "Playlists")

@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    onOpenNowPlaying: () -> Unit = {},
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory)
) {
    val context = LocalContext.current
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val favoriteSongs by viewModel.favoriteSongs.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val searchResult by viewModel.searchResult.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    // --- Permissions (inchangé) ---
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }
    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* rien à faire */ }

    LaunchedEffect(Unit) {
        if (!hasPermission) audioLauncher.launch(audioPermission)
    }
    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            viewModel.refresh()
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // --- État de navigation et de dialogues ---
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openedPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }

    var songToAdd by remember { mutableStateOf<SongEntity?>(null) }          // dialogue « ajouter à… »
    var showNewPlaylistDialog by remember { mutableStateOf(false) }
    var songForNewPlaylist by remember { mutableStateOf<Long?>(null) }       // à ajouter dès la création
    var confirmDelete by remember { mutableStateOf(false) }

    val openedPlaylist = playlists.firstOrNull { it.id == openedPlaylistId }

    // Retour : referme la playlist ouverte (l'écran de lecture à sa propre gestion, prioritaire)
    BackHandler(enabled = openedPlaylist != null) { openedPlaylistId = null }

    BackHandler(enabled = openedPlaylist == null && viewModel.searchQuery.isNotEmpty()) {
        focusManager.clearFocus()
        viewModel.onSearchQueryChange("")
    }

    Column(modifier = modifier.fillMaxSize().imePadding()) {

        Column(modifier = Modifier.weight(1f)) {
            if (!hasPermission) {
                PermissionRequest(onRequest = { audioLauncher.launch(audioPermission) })
            } else {
                if (viewModel.isScanning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (openedPlaylist != null) {
                    val playlistSongs by remember(openedPlaylist.id) {
                        viewModel.observePlaylistSongs(openedPlaylist.id)
                    }.collectAsStateWithLifecycle(initialValue = emptyList())

                    PlaylistDetail(
                        playlist = openedPlaylist,
                        songs = playlistSongs,
                        currentMediaId = playerState.mediaId,
                        favoriteIds = favoriteIds,
                        onBack = { openedPlaylistId = null },
                        onDelete = { confirmDelete = true },
                        onPlay = { viewModel.playFrom(playlistSongs, it) },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onAddToPlaylist = { songToAdd = it },
                        onRemoveFromPlaylist = { song ->
                            viewModel.removeFromPlaylist(openedPlaylist.id, song.id)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                else {
                    SearchField(
                        value = viewModel.searchQuery,
                        onValueChange = viewModel::onSearchQueryChange
                    )

                    if (viewModel.searchQuery.isNotBlank()) {

                        // --- Résultats de recherche ---
                        val ready = searchResult.query == viewModel.searchQuery
                        if (ready && searchResult.songs.isNotEmpty()) {
                            Text(
                                text = "${searchResult.songs.size} résultat(s)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }
                        SongList(
                            songs = searchResult.songs,
                            currentMediaId = playerState.mediaId,
                            favoriteIds = favoriteIds,
                            showFolder = true,
                            emptyMessage = if (ready) "Aucun résultat pour « ${viewModel.searchQuery.trim()} »"
                            else "Recherche…",
                            onPlay = {
                                focusManager.clearFocus()
                                viewModel.playFrom(searchResult.songs, it)
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onAddToPlaylist = { songToAdd = it },
                            modifier = Modifier.weight(1f)
                        )

                    } else {

                        // --- Onglets habituels (inchangés) ---
                        TabRow(selectedTabIndex = tab) {
                            tabTitles.forEachIndexed { index, title ->
                                Tab(
                                    selected = tab == index,
                                    onClick = { tab = index },
                                    text = { Text(title) }
                                )
                            }
                        }

                        when (tab) {
                            0 -> SongList(
                                songs = songs,
                                currentMediaId = playerState.mediaId,
                                favoriteIds = favoriteIds,
                                emptyMessage = if (viewModel.isScanning) "Analyse en cours…"
                                else "Aucune musique trouvée sur cet appareil",
                                onPlay = { viewModel.playFrom(songs, it) },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onAddToPlaylist = { songToAdd = it },
                                modifier = Modifier.weight(1f)
                            )

                            1 -> SongList(
                                songs = favoriteSongs,
                                currentMediaId = playerState.mediaId,
                                favoriteIds = favoriteIds,
                                emptyMessage = "Aucun favori. Touche le cœur d'un morceau pour l'ajouter ici.",
                                onPlay = { viewModel.playFrom(favoriteSongs, it) },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onAddToPlaylist = { songToAdd = it },
                                modifier = Modifier.weight(1f)
                            )

                            else -> PlaylistsTab(
                                playlists = playlists,
                                onOpen = { openedPlaylistId = it.id },
                                onCreate = {
                                    songForNewPlaylist = null
                                    showNewPlaylistDialog = true
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        if (playerState.mediaId != null) {
            MiniPlayer(
                state = playerState,
                onOpen = onOpenNowPlaying,
                onPrevious = viewModel::previous,
                onPlayPause = viewModel::togglePlayPause,
                onNext = viewModel::next
            )
        }
    }

    // --- Dialogues ---

    songToAdd?.let { song ->
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = { playlistId ->
                viewModel.addToPlaylist(playlistId, song.id)
                songToAdd = null
            },
            onNewPlaylist = {
                songForNewPlaylist = song.id
                songToAdd = null
                showNewPlaylistDialog = true
            },
            onDismiss = { songToAdd = null }
        )
    }

    if (showNewPlaylistDialog) {
        NewPlaylistDialog(
            onDismiss = { showNewPlaylistDialog = false },
            onCreate = { name ->
                viewModel.createPlaylist(name, songForNewPlaylist)
                showNewPlaylistDialog = false
                songForNewPlaylist = null
            }
        )
    }

    if (confirmDelete && openedPlaylist != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer la playlist ?") },
            text = { Text("« ${openedPlaylist.name} » sera supprimée. Tes morceaux ne sont pas effacés.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deletePlaylist(openedPlaylist.id)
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
private fun PermissionRequest(onRequest: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "L'application a besoin d'accéder à tes fichiers audio pour afficher ta musique.",
            style = MaterialTheme.typography.bodyLarge
        )
        Button(onClick = onRequest, modifier = Modifier.padding(top = 16.dp)) {
            Text("Autoriser l'accès")
        }
    }
}

