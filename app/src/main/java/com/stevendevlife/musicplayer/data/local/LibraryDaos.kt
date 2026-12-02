package com.stevendevlife.musicplayer.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteDao {

    @Query("SELECT songId FROM favorites")
    fun observeIds(): Flow<List<Long>>

    @Query(
        """
        SELECT songs.* FROM songs
        JOIN favorites f ON songs.id = f.songId
        ORDER BY f.addedAt DESC
        """
    )
    fun observeSongs(): Flow<List<SongEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE songId = :songId")
    suspend fun remove(songId: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE songId = :songId)")
    suspend fun isFavorite(songId: Long): Boolean
}

// Classe abstraite (et non interface) car elle contient une méthode @Transaction avec du code.
@Dao
abstract class PlaylistDao {

    @Query(
        """
        SELECT p.id AS id, p.name AS name, COUNT(ps.id) AS songCount
        FROM playlists p
        LEFT JOIN playlist_songs ps ON ps.playlistId = p.id
        GROUP BY p.id
        ORDER BY p.updatedAt DESC
        """
    )
    abstract fun observePlaylists(): Flow<List<PlaylistWithCount>>

    @Query(
        """
        SELECT songs.* FROM songs
        JOIN playlist_songs ps ON songs.id = ps.songId
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position
        """
    )
    abstract fun observeSongs(playlistId: Long): Flow<List<SongEntity>>

    @Insert
    abstract suspend fun insert(playlist: PlaylistEntity): Long

    @Query("DELETE FROM playlists WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertSong(ref: PlaylistSongEntity)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_songs WHERE playlistId = :playlistId")
    abstract suspend fun nextPosition(playlistId: Long): Int

    @Query("UPDATE playlists SET updatedAt = :now WHERE id = :id")
    abstract suspend fun touch(id: Long, now: Long)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    abstract suspend fun removeSong(playlistId: Long, songId: Long)

    /** Ajoute le morceau en fin de playlist (ignoré s'il y est déjà). */
    @Transaction
    open suspend fun addSong(playlistId: Long, songId: Long) {
        val position = nextPosition(playlistId)
        insertSong(PlaylistSongEntity(playlistId = playlistId, songId = songId, position = position))
        touch(playlistId, System.currentTimeMillis())
    }
}

@Dao
abstract class QueueDao {

    @Query(
        """
        SELECT songs.* FROM songs
        JOIN queue_items q ON songs.id = q.songId
        ORDER BY q.position
        """
    )
    abstract suspend fun getQueueSongs(): List<SongEntity>

    @Query("DELETE FROM queue_items")
    abstract suspend fun clear()

    @Insert
    abstract suspend fun insertAll(items: List<QueueItemEntity>)

    /** Remplace toute la file d'un coup (atomique : tout ou rien). */
    @Transaction
    open suspend fun replace(songIds: List<Long>) {
        clear()
        insertAll(songIds.mapIndexed { index, id -> QueueItemEntity(index, id) })
    }
}

@Dao
interface HistoryDao {

    @Insert
    suspend fun insert(entry: PlayHistoryEntity)

    /** Chaque morceau une seule fois, du plus récemment écouté au plus ancien. */
    @Query(
        """
        SELECT songs.* FROM songs
        JOIN play_history h ON songs.id = h.songId
        GROUP BY songs.id
        ORDER BY MAX(h.playedAt) DESC
        LIMIT :limit
        """
    )
    fun observeRecentlyPlayed(limit: Int): Flow<List<SongEntity>>

    /** Les plus écoutés (à égalité : le plus récent d'abord). */
    @Query(
        """
        SELECT songs.* FROM songs
        JOIN play_history h ON songs.id = h.songId
        GROUP BY songs.id
        ORDER BY COUNT(*) DESC, MAX(h.playedAt) DESC
        LIMIT :limit
        """
    )
    fun observeMostPlayed(limit: Int): Flow<List<SongEntity>>

    @Query("DELETE FROM play_history")
    suspend fun clear()
}

@Dao
interface LyricsDao {

    @Query("SELECT * FROM lyrics WHERE songId = :songId")
    fun observe(songId: Long): Flow<LyricsEntity?>

    @Query("SELECT * FROM lyrics WHERE songId = :songId")
    suspend fun get(songId: Long): LyricsEntity?

    @Upsert
    suspend fun upsert(entity: LyricsEntity)

    @Query("DELETE FROM lyrics")
    suspend fun clearAll()
}