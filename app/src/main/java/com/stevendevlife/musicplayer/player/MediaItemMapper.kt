package com.stevendevlife.musicplayer.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.stevendevlife.musicplayer.data.local.SongEntity

const val EXTRA_ALBUM_ID = "albumId"

fun SongEntity.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(Uri.parse(uri))          // lu par ArtworkBitmapLoader pour la notification
                .setExtras(Bundle().apply { putLong(EXTRA_ALBUM_ID, albumId) })
                .build()
        )
        .build()