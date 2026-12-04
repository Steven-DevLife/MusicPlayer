package com.stevendevlife.musicplayer.ui.theme.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.stevendevlife.musicplayer.ui.theme.components.AppLogo
import com.stevendevlife.musicplayer.ui.theme.home.HomeScreen
import com.stevendevlife.musicplayer.ui.theme.library.AddToPlaylistDialog
import com.stevendevlife.musicplayer.ui.theme.library.LibraryScreen
import com.stevendevlife.musicplayer.ui.theme.library.LibraryViewModel
import com.stevendevlife.musicplayer.ui.theme.library.MiniPlayer
import com.stevendevlife.musicplayer.ui.theme.library.NewPlaylistDialog
import com.stevendevlife.musicplayer.ui.theme.nowplaying.NowPlayingScreen
import com.stevendevlife.musicplayer.ui.theme.playlists.FavoritesScreen
import com.stevendevlife.musicplayer.ui.theme.playlists.PlaylistDetailScreen
import com.stevendevlife.musicplayer.ui.theme.playlists.PlaylistsScreen
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.theme.search.SearchScreen
import com.stevendevlife.musicplayer.data.AppPreferences
import com.stevendevlife.musicplayer.ui.theme.onboarding.OnboardingFlow
import com.stevendevlife.musicplayer.ui.theme.onboarding.rememberPermissions
import com.stevendevlife.musicplayer.ui.theme.library.AlbumDetailScreen
import com.stevendevlife.musicplayer.ui.theme.library.ArtistDetailScreen
import com.stevendevlife.musicplayer.ui.theme.library.FolderDetailScreen
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.ui.theme.settings.SettingsScreen
import com.stevendevlife.musicplayer.ui.theme.equalizer.EqualizerScreen


/** Largeur maximale du contenu : au-delà, les listes seraient trop étirées sur tablette. */
private val MaxContentWidth = 840.dp

@Composable
fun MusicPlayerApp() {
    val context = LocalContext.current
    // Un seul ViewModel pour toute l'app (lié à l'activité, pas à un onglet)
    val libraryVm: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory)
    val playerState by libraryVm.playerState.collectAsStateWithLifecycle()
    val playlists by libraryVm.playlists.collectAsStateWithLifecycle()
    val layout = rememberLayoutInfo()

    // --- Permissions et parcours de premier lancement ---
    val permissions = rememberPermissions()
    val prefs = remember { (context.applicationContext as MusicApp).appPreferences }

    // Les utilisateurs qui ont déjà donné l'accès (versions précédentes) sautent le parcours
    var onboardingDone by remember { mutableStateOf(prefs.onboardingDone || permissions.hasAudio) }

    // Scan dès que l'accès est accordé
    LaunchedEffect(permissions.hasAudio) {
        if (permissions.hasAudio) libraryVm.refresh()
    }

    // Notification : une seule demande, hors parcours (le parcours la fait lui-même)
    LaunchedEffect(permissions.hasAudio, onboardingDone) {
        if (permissions.hasAudio && onboardingDone && !prefs.notificationsAsked) {
            prefs.notificationsAsked = true
            permissions.requestNotificationsIfNeeded { }
        }
    }

    if (!onboardingDone) {
        OnboardingFlow(
            permissions = permissions,
            viewModel = libraryVm,
            onNotificationsAsked = { prefs.notificationsAsked = true },
            onFinished = {
                prefs.onboardingDone = true
                onboardingDone = true
            }
        )
        return
    }

    // --- État partagé : écran de lecture et dialogues de playlist ---
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var songToAdd by remember { mutableStateOf<SongEntity?>(null) }
    var showNewPlaylistDialog by remember { mutableStateOf(false) }
    var songForNewPlaylist by remember { mutableStateOf<Long?>(null) }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val selectedTab: Destination? = when (backStackEntry?.destination?.route) {
        Destination.Home.route -> Destination.Home
        Destination.Library.route, ROUTE_ALBUM, ROUTE_ARTIST, ROUTE_FOLDER -> Destination.Library
        Destination.Playlists.route, ROUTE_PLAYLIST, ROUTE_FAVORITES -> Destination.Playlists
        Destination.Search.route -> Destination.Search
        Destination.Home.route, ROUTE_SETTINGS -> Destination.Home
        Destination.Home.route, ROUTE_SETTINGS, ROUTE_EQUALIZER -> Destination.Home
        else -> null
    }

    val hasTrack = playerState.mediaId != null
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    val miniPlayer: @Composable (Modifier) -> Unit = { modifier ->
        MiniPlayer(
            state = playerState,
            onOpen = { showNowPlaying = true },
            onPlayPause = libraryVm::togglePlayPause,
            onNext = libraryVm::next,
            modifier = modifier
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                // Téléphone en portrait : mini-player + barre en bas (masqués quand le clavier est ouvert)
                if (!layout.useRail && !imeVisible) {
                    Column {
                        if (hasTrack) miniPlayer(Modifier)
                        AppNavigationBar(
                            selected = selectedTab,
                            onSelect = { navController.navigateToTab(it.route) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Tablette, pliable, paysage : barre latérale
                if (layout.useRail) {
                    AppNavigationRail(
                        selected = selectedTab,
                        onSelect = { navController.navigateToTab(it.route) }
                    )
                }

                Column(modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = Destination.Home.route,
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(max = MaxContentWidth)
                                .fillMaxWidth()
                        ) {
                            composable(Destination.Home.route) {
                                HomeScreen(
                                    onOpenFavorites = { navController.navigate(ROUTE_FAVORITES) },
                                    onOpenSettings = { navController.navigate(ROUTE_SETTINGS) }
                                )
                            }

                            composable(ROUTE_SETTINGS) {
                                SettingsScreen(
                                    onBack = { navController.popBackStack() },
                                    onOpenEqualizer = { navController.navigate(ROUTE_EQUALIZER) }
                                )
                            }

                            composable(ROUTE_EQUALIZER) {
                                EqualizerScreen(onBack = { navController.popBackStack() })
                            }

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

                            composable(Destination.Playlists.route) {
                                PlaylistsScreen(
                                    viewModel = libraryVm,
                                    onOpenPlaylist = { navController.navigate(playlistRoute(it)) },
                                    onOpenFavorites = { navController.navigate(ROUTE_FAVORITES) },
                                    onCreatePlaylist = {
                                        songForNewPlaylist = null
                                        showNewPlaylistDialog = true
                                    }
                                )
                            }

                            composable(
                                route = ROUTE_PLAYLIST,
                                arguments = listOf(navArgument("id") { type = NavType.LongType })
                            ) { entry ->
                                PlaylistDetailScreen(
                                    viewModel = libraryVm,
                                    playlistId = entry.arguments?.getLong("id") ?: 0L,
                                    onBack = { navController.popBackStack() },
                                    onAddToPlaylist = { songToAdd = it }
                                )
                            }

                            composable(ROUTE_FAVORITES) {
                                FavoritesScreen(
                                    viewModel = libraryVm,
                                    onBack = { navController.popBackStack() },
                                    onAddToPlaylist = { songToAdd = it }
                                )
                            }

                            composable(Destination.Search.route) {
                                SearchScreen(
                                    viewModel = libraryVm,
                                    onAddToPlaylist = { songToAdd = it }
                                )
                            }
                        }
                    }

                    // Avec la barre latérale, le mini-player se place en bas du contenu
                    if (layout.useRail && hasTrack && !imeVisible) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            miniPlayer(Modifier.widthIn(max = MaxContentWidth))
                        }
                    }
                }
            }
        }

        // Écran de lecture par-dessus tout (design refait au jalon 12)
        if (showNowPlaying && hasTrack) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                NowPlayingScreen(
                    onClose = { showNowPlaying = false },
                    onAddToPlaylist = { id ->
                        libraryVm.songs.value.firstOrNull { it.id == id }?.let { songToAdd = it }
                    },
                    onOpenAlbum = { albumId ->
                        showNowPlaying = false
                        navController.navigate(albumRoute(albumId))
                    },
                    onOpenEqualizer = {
                        showNowPlaying = false
                        navController.navigate(ROUTE_EQUALIZER)
                    },
                    onOpenArtist = { name ->
                        showNowPlaying = false
                        navController.navigate(artistRoute(name))
                    },
                    modifier = Modifier.safeDrawingPadding()

                )
            }
        }
    }

    // --- Dialogues de playlist (partagés par tous les écrans) ---
    songToAdd?.let { song ->
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = { playlistId ->
                libraryVm.addToPlaylist(playlistId, song.id)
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
                libraryVm.createPlaylist(name, songForNewPlaylist)
                showNewPlaylistDialog = false
                songForNewPlaylist = null
            }
        )
    }
}

// ---------------------------------------------------------------------------
// Navigation
// ---------------------------------------------------------------------------

/** Change d'onglet en gardant l'état de chaque onglet (position de défilement, etc.). */
private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun AppNavigationBar(selected: Destination?, onSelect: (Destination) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Destination.entries.forEach { destination ->
            NavigationBarItem(
                selected = destination == selected,
                onClick = { onSelect(destination) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = {
                    Text(destination.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                alwaysShowLabel = true,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = Color.Transparent,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

@Composable
private fun AppNavigationRail(selected: Destination?, onSelect: (Destination) -> Unit) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        windowInsets = WindowInsets(0, 0, 0, 0),      // déjà gérés par le Scaffold
        header = { AppLogo(modifier = Modifier.padding(vertical = 12.dp)) }
    ) {
        Destination.entries.forEach { destination ->
            NavigationRailItem(
                selected = destination == selected,
                onClick = { onSelect(destination) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = { Text(destination.label, maxLines = 1) },
                alwaysShowLabel = true,
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = Color.Transparent,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

