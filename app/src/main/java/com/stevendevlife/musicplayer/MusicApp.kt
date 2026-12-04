package com.stevendevlife.musicplayer

import android.app.Application
import androidx.room.Room
import com.stevendevlife.musicplayer.data.AppPreferences
import com.stevendevlife.musicplayer.data.local.MIGRATION_1_2
import com.stevendevlife.musicplayer.data.local.MIGRATION_2_3
import com.stevendevlife.musicplayer.data.local.MIGRATION_3_4
import com.stevendevlife.musicplayer.data.local.MusicDatabase
import com.stevendevlife.musicplayer.data.media.MediaStoreScanner
import com.stevendevlife.musicplayer.data.repository.HistoryRepository
import com.stevendevlife.musicplayer.data.repository.LyricsRepository
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.data.repository.QueueStore
import com.stevendevlife.musicplayer.data.repository.SongRepository
import com.stevendevlife.musicplayer.player.AudioEffectsManager
import com.stevendevlife.musicplayer.player.PlayerConnection
import com.stevendevlife.musicplayer.player.SleepTimer

class MusicApp : Application() {

    private val database by lazy {
        Room.databaseBuilder(this, MusicDatabase::class.java, "music.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
    }

    val appPreferences by lazy { AppPreferences(this) }

    val songRepository by lazy {
        SongRepository(database.songDao(), MediaStoreScanner(this))
    }

    val playlistRepository by lazy {
        PlaylistRepository(database.playlistDao(), database.favoriteDao())
    }

    val historyRepository by lazy { HistoryRepository(database.historyDao()) }

    val lyricsRepository by lazy {
        LyricsRepository(database.lyricsDao(), database.songDao(), appPreferences, this)
    }

    val queueStore by lazy { QueueStore(database.queueDao(), this) }

    val playerConnection by lazy { PlayerConnection(this) }

    // Partagés entre l'interface et le service de lecture (même processus)
    val sleepTimer by lazy { SleepTimer() }
    val audioEffects by lazy { AudioEffectsManager(this) }
}