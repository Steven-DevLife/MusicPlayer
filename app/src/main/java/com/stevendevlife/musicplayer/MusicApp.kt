package com.stevendevlife.musicplayer

import android.app.Application
import androidx.room.Room
import com.stevendevlife.musicplayer.data.local.MIGRATION_1_2
import com.stevendevlife.musicplayer.data.local.MusicDatabase
import com.stevendevlife.musicplayer.data.media.MediaStoreScanner
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.data.repository.QueueStore
import com.stevendevlife.musicplayer.data.repository.SongRepository
import com.stevendevlife.musicplayer.player.PlayerConnection

class MusicApp : Application() {

    private val database by lazy {
        Room.databaseBuilder(this, MusicDatabase::class.java, "music.db")
            .addMigrations(MIGRATION_1_2)          // <-- nouveau
            .build()
    }

    val songRepository by lazy {
        SongRepository(database.songDao(), MediaStoreScanner(this))
    }

    val playlistRepository by lazy {
        PlaylistRepository(database.playlistDao(), database.favoriteDao())
    }

    val queueStore by lazy { QueueStore(database.queueDao(), this) }

    val playerConnection by lazy { PlayerConnection(this) }
}