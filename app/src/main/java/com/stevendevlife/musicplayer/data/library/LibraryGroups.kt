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