package com.stevendevlife.musicplayer.data.repository

import com.stevendevlife.musicplayer.data.local.HistoryDao
import com.stevendevlife.musicplayer.data.local.PlayHistoryEntity
import com.stevendevlife.musicplayer.data.local.SongEntity
import kotlinx.coroutines.flow.Flow

class HistoryRepository(private val dao: HistoryDao) {

    fun recentlyPlayed(limit: Int): Flow<List<SongEntity>> = dao.observeRecentlyPlayed(limit)

    fun mostPlayed(limit: Int): Flow<List<SongEntity>> = dao.observeMostPlayed(limit)

    suspend fun record(songId: Long) {
        dao.insert(PlayHistoryEntity(songId = songId, playedAt = System.currentTimeMillis()))
    }

    suspend fun clear() = dao.clear()
}