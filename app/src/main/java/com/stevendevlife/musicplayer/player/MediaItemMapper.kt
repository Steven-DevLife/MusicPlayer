package com.stevendevlife.musicplayer.player

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.stevendevlife.musicplayer.data.local.SongEntity

fun SongEntity.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .build()
        )
        .build()