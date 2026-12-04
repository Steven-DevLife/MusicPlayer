package com.stevendevlife.musicplayer.ui.theme.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.graphics.vector.ImageVector

/** Les QUATRE onglets de la barre de navigation. */
enum class Destination(val route: String, val label: String, val icon: ImageVector) {
    Home("home", "Accueil", Icons.Rounded.Home),
    Library("library", "Bibliothèque", Icons.Rounded.LibraryMusic),
    Playlists("playlists", "Playlists", Icons.AutoMirrored.Rounded.QueueMusic),
    Search("search", "Recherche", Icons.Rounded.Search)
}

// Pages de détail (ouvertes par-dessus un onglet)
const val ROUTE_FAVORITES = "favorites"
const val ROUTE_PLAYLIST = "playlist/{id}"
const val ROUTE_ALBUM = "album/{id}"
const val ROUTE_ARTIST = "artist/{name}"
const val ROUTE_FOLDER = "folder/{path}"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_EQUALIZER = "equalizer"
fun playlistRoute(id: Long) = "playlist/$id"
fun albumRoute(id: Long) = "album/$id"
// Les noms peuvent contenir « / » ou d'autres caractères : on les encode pour la navigation
fun artistRoute(name: String) = "artist/${android.net.Uri.encode(name)}"
fun folderRoute(path: String) = "folder/${android.net.Uri.encode(path)}"