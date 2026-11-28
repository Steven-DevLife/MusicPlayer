package com.stevendevlife.musicplayer.data.media

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.stevendevlife.musicplayer.data.local.SongEntity
import android.os.Build

class MediaStoreScanner(private val context: Context) {

    fun scan(): List<SongEntity> {
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

        // Dossier : colonne différente selon la version d'Android
        val folderColumn =
            if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH
            else MediaStore.Audio.Media.DATA

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE,
            folderColumn                                   // <-- nouveau
        )

        // Seulement de la musique, et pas les sonneries ou notifications (< 30 s)
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND " +
                "${MediaStore.Audio.Media.DURATION} >= 30000"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val songs = mutableListOf<SongEntity>()

        context.contentResolver.query(collection, projection, selection, null, sortOrder)
            ?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val trackCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val yearCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val folderCol = c.getColumnIndexOrThrow(folderColumn)       // <-- nouveau

                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    songs += SongEntity(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        title = c.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Titre inconnu",
                        artist = c.getString(artistCol).cleanUnknown("Artiste inconnu"),
                        album = c.getString(albumCol).cleanUnknown("Album inconnu"),
                        albumId = c.getLong(albumIdCol),
                        durationMs = c.getLong(durationCol),
                        trackNumber = c.getInt(trackCol),
                        year = c.getInt(yearCol),
                        dateAdded = c.getLong(dateCol),
                        mimeType = c.getString(mimeCol),
                        sizeBytes = c.getLong(sizeCol),
                        folder = folderFrom(c.getString(folderCol))      // <-- nouveau
                    )
                }
            }
        return songs
    }

    // "Music/Rock/" (Android 10+) ou "/storage/emulated/0/Music/Rock/titre.mp3" (Android 8-9)  ->  "Music/Rock"
    private fun folderFrom(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return if (Build.VERSION.SDK_INT >= 29) {
            raw.trim('/')
        } else {
            raw.substringBeforeLast('/').removePrefix("/storage/emulated/0/").trim('/')
        }
    }

    // MediaStore renvoie "<unknown>" quand le tag est absent
    private fun String?.cleanUnknown(fallback: String): String =
        if (this.isNullOrBlank() || this == MediaStore.UNKNOWN_STRING) fallback else this
}