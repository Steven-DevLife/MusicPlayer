package com.stevendevlife.musicplayer.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "songs", indices = [Index("title")])
data class SongEntity(
    @PrimaryKey val id: Long,          // _ID de MediaStore
    val uri: String,                   // content://media/external/audio/media/<id>
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val trackNumber: Int,
    val year: Int,
    val dateAdded: Long,               // secondes (epoch)
    val mimeType: String?,
    val sizeBytes: Long,
    val folder: String = ""            // Ex. "Music/Rock" (chemin relatif du dossier)
)
