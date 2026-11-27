package com.stevendevlife.musicplayer.data.repository

import com.stevendevlife.musicplayer.data.local.FavoriteDao
import com.stevendevlife.musicplayer.data.local.FavoriteEntity
import com.stevendevlife.musicplayer.data.local.PlaylistDao
import com.stevendevlife.musicplayer.data.local.PlaylistEntity
import com.stevendevlife.musicplayer.data.local.PlaylistWithCount
import com.stevendevlife.musicplayer.data.local.SongEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class PlaylistRepository(
    private val playlistDao: PlaylistDao,
    private val favoriteDao: FavoriteDao
) {
    val playlists: Flow<List<PlaylistWithCount>> = playlistDao.observePlaylists()
    val favoriteSongs: Flow<List<SongEntity>> = favoriteDao.observeSongs()
    val favoriteIds: Flow<Set<Long>> = favoriteDao.observeIds().map { it.toSet() }

    fun observePlaylistSongs(playlistId: Long): Flow<List<SongEntity>> =
        playlistDao.observeSongs(playlistId)

    suspend fun toggleFavorite(songId: Long) {
        if (favoriteDao.isFavorite(songId)) favoriteDao.remove(songId)
        else favoriteDao.add(FavoriteEntity(songId))
    }

    suspend fun createPlaylist(name: String): Long =
        playlistDao.insert(PlaylistEntity(name = name.trim()))

    suspend fun deletePlaylist(playlistId: Long) = playlistDao.delete(playlistId)

    suspend fun addSong(playlistId: Long, songId: Long) = playlistDao.addSong(playlistId, songId)

    suspend fun removeSong(playlistId: Long, songId: Long) =
        playlistDao.removeSong(playlistId, songId)
}