package com.stevendevlife.musicplayer.data.repository

import android.content.Context
import com.stevendevlife.musicplayer.data.local.QueueDao
import com.stevendevlife.musicplayer.data.local.SongEntity

data class SavedQueue(
    val songs: List<SongEntity>,
    val index: Int,
    val positionMs: Long
)

class QueueStore(private val dao: QueueDao, context: Context) {

    private val prefs = context.getSharedPreferences("playback_state", Context.MODE_PRIVATE)

    suspend fun saveQueue(songIds: List<Long>) = dao.replace(songIds)

    /** Écriture légère et rapide (apply = asynchrone), appelable depuis le thread principal. */
    fun saveProgress(index: Int, positionMs: Long) {
        prefs.edit()
            .putInt(KEY_INDEX, index)
            .putLong(KEY_POSITION, positionMs)
            .apply()
    }

    suspend fun load(): SavedQueue? {
        val songs = dao.getQueueSongs()
        if (songs.isEmpty()) return null
        val index = prefs.getInt(KEY_INDEX, 0).coerceIn(0, songs.lastIndex)
        return SavedQueue(songs, index, prefs.getLong(KEY_POSITION, 0L))
    }

    private companion object {
        const val KEY_INDEX = "index"
        const val KEY_POSITION = "position_ms"
    }
}