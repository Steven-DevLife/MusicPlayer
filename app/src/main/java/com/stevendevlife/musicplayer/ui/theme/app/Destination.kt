package com.stevendevlife.musicplayer.ui.theme.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.graphics.vector.ImageVector

/** Les 4 onglets de la barre de navigation. */
enum class Destination(val route: String, val label: String, val icon: ImageVector) {
    Home("home", "Accueil", Icons.Rounded.Home),
    Library("library", "Bibliothèque", Icons.Rounded.LibraryMusic),
    Playlists("playlists", "Playlists", Icons.AutoMirrored.Rounded.QueueMusic),
    Search("search", "Recherche", Icons.Rounded.Search)
}

// Pages de détail (ouvertes par-dessus un onglet)
const val ROUTE_FAVORITES = "favorites"
const val ROUTE_PLAYLIST = "playlist/{id}"
fun playlistRoute(id: Long) = "playlist/$id"