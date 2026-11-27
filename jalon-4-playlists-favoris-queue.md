 # Jalon 4 : favoris, playlists et file d'attente persistée

Résultat attendu :
- un cœur sur chaque morceau pour l'ajouter aux **favoris** ;
- un onglet **Favoris** et un onglet **Playlists** (créer, ouvrir, supprimer, ajouter ou retirer des morceaux) ;
- la **file d'attente est sauvegardée** : si tu fermes l'app, au prochain lancement le mini-player affiche le dernier morceau, prêt à reprendre là où tu t'étais arrêté.

Principes de conception :
- Favoris et playlists sont dans des **tables séparées** de `songs`. Un re-scan du téléphone ne les efface donc jamais (le `@Upsert` met à jour la ligne sans la supprimer, et les clés étrangères ne se déclenchent pas).
- Si un fichier disparaît du téléphone, ses lignes de favoris, de playlists et de file d'attente sont supprimées automatiquement (`ON DELETE CASCADE`).
- C'est le **service** qui sauvegarde la file : elle est donc enregistrée même quand l'écran est éteint, et restaurée au démarrage du service.
- La position dans le morceau est sauvegardée à part, dans un petit fichier de préférences (deux valeurs), ce qui est plus simple qu'une table.

Fichiers concernés :

| Fichier | Action |
|---|---|
| `data/local/LibraryEntities.kt` | créer |
| `data/local/LibraryDaos.kt` | créer |
| `data/local/MusicDatabase.kt` | remplacer |
| `data/repository/PlaylistRepository.kt` | créer |
| `data/repository/QueueStore.kt` | créer |
| `MusicApp.kt` | remplacer |
| `player/MusicService.kt` | remplacer |
| `ui/library/LibraryViewModel.kt` | remplacer |
| `ui/library/SongList.kt` | créer |
| `ui/library/PlaylistsUi.kt` | créer |
| `ui/library/LibraryScreen.kt` | remplacer |
| `ui/nowplaying/PlayerViewModel.kt` | remplacer |
| `ui/nowplaying/NowPlayingScreen.kt` | 2 petits ajouts |

**Avant de lancer : désinstalle l'app du téléphone.** Le schéma de la base change, et Room refuse d'ouvrir l'ancienne. La version de la base reste à 1 tant que tu es le seul utilisateur. Dès que tu auras des playlists auxquelles tu tiens, on écrira de vraies migrations.

---

## 1. `data/local/LibraryEntities.kt`

```kotlin
package com.stevendevlife.musicplayer.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "favorites",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class FavoriteEntity(
    @PrimaryKey val songId: Long,
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_songs",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    // Un même morceau ne peut être qu'une fois dans une playlist
    indices = [Index(value = ["playlistId", "songId"], unique = true), Index("songId")]
)
data class PlaylistSongEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val songId: Long,
    val position: Int,                 // l'ordre dans la playlist
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "queue_items",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("songId")]
)
data class QueueItemEntity(
    @PrimaryKey val position: Int,     // clé = position, donc un morceau peut apparaître deux fois
    val songId: Long
)

/** Résultat d'une requête (pas une table) : une playlist et son nombre de morceaux. */
data class PlaylistWithCount(
    val id: Long,
    val name: String,
    val songCount: Int
)
```

## 2. `data/local/LibraryDaos.kt`

```kotlin
package com.stevendevlife.musicplayer.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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
```

## 3. `data/local/MusicDatabase.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SongEntity::class,
        FavoriteEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        QueueItemEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun queueDao(): QueueDao
}
```

## 4. `data/repository/PlaylistRepository.kt`

```kotlin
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
```

## 5. `data/repository/QueueStore.kt`

```kotlin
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
```

## 6. `MusicApp.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer

import android.app.Application
import androidx.room.Room
import com.stevendevlife.musicplayer.data.local.MusicDatabase
import com.stevendevlife.musicplayer.data.media.MediaStoreScanner
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.data.repository.QueueStore
import com.stevendevlife.musicplayer.data.repository.SongRepository
import com.stevendevlife.musicplayer.player.PlayerConnection

class MusicApp : Application() {

    private val database by lazy {
        Room.databaseBuilder(this, MusicDatabase::class.java, "music.db").build()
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
```

## 7. `player/MusicService.kt` (remplace le fichier)

Nouveautés : sauvegarde de la file à chaque changement, sauvegarde de la position (à chaque pause, changement de morceau, et toutes les 10 s pendant la lecture), restauration au démarrage du service.

```kotlin
package com.stevendevlife.musicplayer.player

import android.app.PendingIntent
import android.content.Intent
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.stevendevlife.musicplayer.MainActivity
import com.stevendevlife.musicplayer.MusicApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

class MusicService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null
    private lateinit var player: ExoPlayer

    private val queueStore by lazy { (application as MusicApp).queueStore }

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    // Un seul thread pour les écritures de file : elles s'exécutent dans l'ordre où elles arrivent
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val ioScope = CoroutineScope(SupervisorJob() + ioExecutor.asCoroutineDispatcher())

    private var progressJob: Job? = null

    private val persistListener = object : Player.Listener {

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            // Seulement quand la file change vraiment (pas lors des simples mises à jour de source)
            if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) saveQueue()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            saveProgress()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            progressJob?.cancel()
            if (isPlaying) {
                // Sauvegarde périodique pour ne pas perdre la position si l'app est tuée
                progressJob = mainScope.launch {
                    while (true) {
                        delay(10_000)
                        saveProgress()
                    }
                }
            } else {
                saveProgress()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(persistListener)

        val openAppIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaLibrarySession.Builder(
            this, player, object : MediaLibrarySession.Callback {}
        )
            .setSessionActivity(openAppIntent)
            .build()

        restoreQueue()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveProgress()
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        saveProgress()
        progressJob?.cancel()
        mainScope.cancel()
        mediaSession?.release()
        mediaSession = null
        player.release()
        ioExecutor.shutdown()      // laisse finir les écritures déjà demandées
        super.onDestroy()
    }

    // ------------------------------------------------------------------

    private fun saveQueue() {
        val ids = (0 until player.mediaItemCount)
            .mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
        if (ids.isEmpty()) return
        ioScope.launch {
            try {
                queueStore.saveQueue(ids)
            } catch (e: Exception) {
                Log.w(TAG, "Impossible de sauvegarder la file", e)
            }
        }
        saveProgress()
    }

    private fun saveProgress() {
        if (player.mediaItemCount == 0) return
        queueStore.saveProgress(player.currentMediaItemIndex, player.currentPosition)
    }

    /** Recharge la dernière file, en pause, prête à reprendre. */
    private fun restoreQueue() {
        mainScope.launch {
            val saved = try {
                withContext(Dispatchers.IO) { queueStore.load() }
            } catch (e: Exception) {
                Log.w(TAG, "Impossible de restaurer la file", e)
                null
            }
            // Si l'utilisateur a déjà lancé un morceau entre-temps, on ne touche à rien
            if (saved == null || player.mediaItemCount > 0) return@launch

            player.setMediaItems(
                saved.songs.map { it.toMediaItem() },
                saved.index,
                saved.positionMs
            )
            player.prepare()       // charge le morceau mais ne lance pas la lecture
        }
    }

    private companion object {
        const val TAG = "MusicService"
    }
}
```

## 8. `ui/library/LibraryViewModel.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.ui.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.data.repository.SongRepository
import com.stevendevlife.musicplayer.player.PlayerConnection
import com.stevendevlife.musicplayer.player.toMediaItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repository: SongRepository,
    private val playlistRepository: PlaylistRepository,
    private val player: PlayerConnection
) : ViewModel() {

    private fun <T> Flow<T>.asState(initial: T) =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val songs = repository.songs.asState(emptyList())
    val favoriteSongs = playlistRepository.favoriteSongs.asState(emptyList())
    val favoriteIds = playlistRepository.favoriteIds.asState(emptySet())
    val playlists = playlistRepository.playlists.asState(emptyList())
    val playerState = player.state

    var isScanning by mutableStateOf(false)
        private set

    fun refresh() {
        if (isScanning) return
        viewModelScope.launch {
            isScanning = true
            try {
                repository.refresh()
            } finally {
                isScanning = false
            }
        }
    }

    fun observePlaylistSongs(playlistId: Long): Flow<List<SongEntity>> =
        playlistRepository.observePlaylistSongs(playlistId)

    /**
     * Lance la lecture de [list] à partir de [index] (liste complète, favoris ou playlist).
     * Fenêtre de 500 titres max autour du morceau cliqué : limite temporaire, corrigée plus tard.
     */
    fun playFrom(list: List<SongEntity>, index: Int) {
        if (index !in list.indices) return
        val start = maxOf(0, index - 100)
        val end = minOf(list.size, start + 500)
        val window = list.subList(start, end).map { it.toMediaItem() }
        player.playQueue(window, index - start)
    }

    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.skipToNext()
    fun previous() = player.skipToPrevious()

    fun toggleFavorite(songId: Long) {
        viewModelScope.launch { playlistRepository.toggleFavorite(songId) }
    }

    /** Crée une playlist, et y ajoute directement [thenAddSongId] si fourni. */
    fun createPlaylist(name: String, thenAddSongId: Long? = null) {
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(name)
            if (thenAddSongId != null) playlistRepository.addSong(id, thenAddSongId)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch { playlistRepository.deletePlaylist(playlistId) }
    }

    fun addToPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch { playlistRepository.addSong(playlistId, songId) }
    }

    fun removeFromPlaylist(playlistId: Long, songId: Long) {
        viewModelScope.launch { playlistRepository.removeSong(playlistId, songId) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                LibraryViewModel(app.songRepository, app.playlistRepository, app.playerConnection)
            }
        }
    }
}
```

## 9. `ui/library/SongList.kt` (nouveau)

```kotlin
package com.stevendevlife.musicplayer.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stevendevlife.musicplayer.data.local.SongEntity

@Composable
fun SongList(
    songs: List<SongEntity>,
    currentMediaId: String?,
    favoriteIds: Set<Long>,
    emptyMessage: String,
    onPlay: (index: Int) -> Unit,
    onToggleFavorite: (songId: Long) -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier,
    onRemoveFromPlaylist: ((SongEntity) -> Unit)? = null
) {
    if (songs.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(emptyMessage, textAlign = TextAlign.Center)
        }
        return
    }

    LazyColumn(modifier = modifier) {
        itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
            SongRow(
                song = song,
                isCurrent = song.id.toString() == currentMediaId,
                isFavorite = song.id in favoriteIds,
                onClick = { onPlay(index) },
                onToggleFavorite = { onToggleFavorite(song.id) },
                onAddToPlaylist = { onAddToPlaylist(song) },
                onRemoveFromPlaylist = onRemoveFromPlaylist?.let { remove -> { remove(song) } }
            )
        }
    }
}

@Composable
private fun SongRow(
    song: SongEntity,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: (() -> Unit)?
) {
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onClick)
                .padding(vertical = 8.dp)
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${song.artist} · ${formatDuration(song.durationMs)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Symboles texte pour l'instant ; de vraies icônes arriveront avec le design
        IconButton(onClick = onToggleFavorite) {
            Text(
                text = if (isFavorite) "♥" else "♡",
                style = MaterialTheme.typography.titleLarge,
                color = if (isFavorite) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Box {
            IconButton(onClick = { menuOpen = true }) {
                Text("⋮", style = MaterialTheme.typography.titleLarge)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Ajouter à une playlist") },
                    onClick = {
                        menuOpen = false
                        onAddToPlaylist()
                    }
                )
                if (onRemoveFromPlaylist != null) {
                    DropdownMenuItem(
                        text = { Text("Retirer de cette playlist") },
                        onClick = {
                            menuOpen = false
                            onRemoveFromPlaylist()
                        }
                    )
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
```

## 10. `ui/library/PlaylistsUi.kt` (nouveau)

```kotlin
package com.stevendevlife.musicplayer.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stevendevlife.musicplayer.data.local.PlaylistWithCount
import com.stevendevlife.musicplayer.data.local.SongEntity

/** Onglet « Playlists » : bouton de création + liste des playlists. */
@Composable
fun PlaylistsTab(
    playlists: List<PlaylistWithCount>,
    onOpen: (PlaylistWithCount) -> Unit,
    onCreate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        Button(
            onClick = onCreate,
            modifier = Modifier.padding(16.dp)
        ) { Text("Nouvelle playlist") }

        if (playlists.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Aucune playlist pour l'instant.", textAlign = TextAlign.Center)
            }
        } else {
            LazyColumn {
                items(playlists, key = { it.id }) { playlist ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(playlist) }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (playlist.songCount <= 1) "${playlist.songCount} morceau"
                                   else "${playlist.songCount} morceaux",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/** Contenu d'une playlist ouverte : en-tête (retour, nom, supprimer) + ses morceaux. */
@Composable
fun PlaylistDetail(
    playlist: PlaylistWithCount,
    songs: List<SongEntity>,
    currentMediaId: String?,
    favoriteIds: Set<Long>,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onPlay: (index: Int) -> Unit,
    onToggleFavorite: (songId: Long) -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    onRemoveFromPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("Retour") }
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDelete) { Text("Supprimer") }
        }
        SongList(
            songs = songs,
            currentMediaId = currentMediaId,
            favoriteIds = favoriteIds,
            emptyMessage = "Cette playlist est vide. Utilise le menu ⋮ d'un morceau pour l'y ajouter.",
            onPlay = onPlay,
            onToggleFavorite = onToggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            onRemoveFromPlaylist = onRemoveFromPlaylist,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun NewPlaylistDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String) -> Unit
) {
    var name by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nouvelle playlist") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("Nom") }
            )
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = { onCreate(name.trim()) }
            ) { Text("Créer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

@Composable
fun AddToPlaylistDialog(
    playlists: List<PlaylistWithCount>,
    onPick: (playlistId: Long) -> Unit,
    onNewPlaylist: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajouter à une playlist") },
        text = {
            if (playlists.isEmpty()) {
                Text("Aucune playlist. Crées-en une avec le bouton ci-dessous.")
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                    items(playlists, key = { it.id }) { playlist ->
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(playlist.id) }
                                .padding(vertical = 12.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onNewPlaylist) { Text("Nouvelle playlist") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}
```

## 11. `ui/library/LibraryScreen.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.ui.library

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.player.PlayerUiState

private val audioPermission =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

private val tabTitles = listOf("Morceaux", "Favoris", "Playlists")

@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    onOpenNowPlaying: () -> Unit = {},
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory)
) {
    val context = LocalContext.current
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val favoriteSongs by viewModel.favoriteSongs.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    // --- Permissions (inchangé) ---
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }
    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* rien à faire */ }

    LaunchedEffect(Unit) {
        if (!hasPermission) audioLauncher.launch(audioPermission)
    }
    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            viewModel.refresh()
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // --- État de navigation et de dialogues ---
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var openedPlaylistId by rememberSaveable { mutableStateOf<Long?>(null) }

    var songToAdd by remember { mutableStateOf<SongEntity?>(null) }          // dialogue « ajouter à… »
    var showNewPlaylistDialog by remember { mutableStateOf(false) }
    var songForNewPlaylist by remember { mutableStateOf<Long?>(null) }       // à ajouter dès la création
    var confirmDelete by remember { mutableStateOf(false) }

    val openedPlaylist = playlists.firstOrNull { it.id == openedPlaylistId }

    // Retour : referme la playlist ouverte (l'écran de lecture a sa propre gestion, prioritaire)
    BackHandler(enabled = openedPlaylist != null) { openedPlaylistId = null }

    Column(modifier = modifier.fillMaxSize()) {

        Column(modifier = Modifier.weight(1f)) {
            if (!hasPermission) {
                PermissionRequest(onRequest = { audioLauncher.launch(audioPermission) })
            } else {
                if (viewModel.isScanning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (openedPlaylist != null) {
                    val playlistSongs by remember(openedPlaylist.id) {
                        viewModel.observePlaylistSongs(openedPlaylist.id)
                    }.collectAsStateWithLifecycle(initialValue = emptyList())

                    PlaylistDetail(
                        playlist = openedPlaylist,
                        songs = playlistSongs,
                        currentMediaId = playerState.mediaId,
                        favoriteIds = favoriteIds,
                        onBack = { openedPlaylistId = null },
                        onDelete = { confirmDelete = true },
                        onPlay = { viewModel.playFrom(playlistSongs, it) },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onAddToPlaylist = { songToAdd = it },
                        onRemoveFromPlaylist = { song ->
                            viewModel.removeFromPlaylist(openedPlaylist.id, song.id)
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    TabRow(selectedTabIndex = tab) {
                        tabTitles.forEachIndexed { index, title ->
                            Tab(
                                selected = tab == index,
                                onClick = { tab = index },
                                text = { Text(title) }
                            )
                        }
                    }

                    when (tab) {
                        0 -> SongList(
                            songs = songs,
                            currentMediaId = playerState.mediaId,
                            favoriteIds = favoriteIds,
                            emptyMessage = if (viewModel.isScanning) "Analyse en cours…"
                                           else "Aucune musique trouvée sur cet appareil",
                            onPlay = { viewModel.playFrom(songs, it) },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onAddToPlaylist = { songToAdd = it },
                            modifier = Modifier.weight(1f)
                        )

                        1 -> SongList(
                            songs = favoriteSongs,
                            currentMediaId = playerState.mediaId,
                            favoriteIds = favoriteIds,
                            emptyMessage = "Aucun favori. Touche le cœur d'un morceau pour l'ajouter ici.",
                            onPlay = { viewModel.playFrom(favoriteSongs, it) },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onAddToPlaylist = { songToAdd = it },
                            modifier = Modifier.weight(1f)
                        )

                        else -> PlaylistsTab(
                            playlists = playlists,
                            onOpen = { openedPlaylistId = it.id },
                            onCreate = {
                                songForNewPlaylist = null
                                showNewPlaylistDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (playerState.mediaId != null) {
            MiniPlayer(
                state = playerState,
                onOpen = onOpenNowPlaying,
                onPrevious = viewModel::previous,
                onPlayPause = viewModel::togglePlayPause,
                onNext = viewModel::next
            )
        }
    }

    // --- Dialogues ---

    songToAdd?.let { song ->
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = { playlistId ->
                viewModel.addToPlaylist(playlistId, song.id)
                songToAdd = null
            },
            onNewPlaylist = {
                songForNewPlaylist = song.id
                songToAdd = null
                showNewPlaylistDialog = true
            },
            onDismiss = { songToAdd = null }
        )
    }

    if (showNewPlaylistDialog) {
        NewPlaylistDialog(
            onDismiss = { showNewPlaylistDialog = false },
            onCreate = { name ->
                viewModel.createPlaylist(name, songForNewPlaylist)
                showNewPlaylistDialog = false
                songForNewPlaylist = null
            }
        )
    }

    if (confirmDelete && openedPlaylist != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer la playlist ?") },
            text = { Text("« ${openedPlaylist.name} » sera supprimée. Tes morceaux ne sont pas effacés.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deletePlaylist(openedPlaylist.id)
                    confirmDelete = false
                }) { Text("Supprimer") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Annuler") }
            }
        )
    }
}

@Composable
private fun PermissionRequest(onRequest: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "L'application a besoin d'accéder à tes fichiers audio pour afficher ta musique.",
            style = MaterialTheme.typography.bodyLarge
        )
        Button(onClick = onRequest, modifier = Modifier.padding(top = 16.dp)) {
            Text("Autoriser l'accès")
        }
    }
}

@Composable
private fun MiniPlayer(
    state: PlayerUiState,
    onOpen: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit
) {
    Surface(tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpen)
            ) {
                Text(
                    text = state.title ?: "",
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = state.artist ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onPrevious) { Text("Préc.") }
            TextButton(onClick = onPlayPause) { Text(if (state.isPlaying) "Pause" else "Lecture") }
            TextButton(onClick = onNext) { Text("Suiv.") }
        }
    }
}
```

## 12. `ui/nowplaying/PlayerViewModel.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.player.PlayerConnection
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val player: PlayerConnection,
    private val playlistRepository: PlaylistRepository
) : ViewModel() {

    val state = player.state

    val favoriteIds = playlistRepository.favoriteIds.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet()
    )

    fun currentPosition(): Long = player.currentPosition()
    fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.skipToNext()
    fun previous() = player.skipToPrevious()
    fun toggleShuffle() = player.toggleShuffle()
    fun cycleRepeatMode() = player.cycleRepeatMode()

    fun toggleFavorite(songId: Long) {
        viewModelScope.launch { playlistRepository.toggleFavorite(songId) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                PlayerViewModel(app.playerConnection, app.playlistRepository)
            }
        }
    }
}
```

## 13. `ui/nowplaying/NowPlayingScreen.kt` : 2 petits ajouts

**a)** Dans `NowPlayingScreen`, juste après la ligne `val state by viewModel.state.collectAsStateWithLifecycle()`, ajoute :

```kotlin
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
```

**b)** Toujours dans `NowPlayingScreen`, juste après le `Text(...)` qui affiche l'artiste (celui avec `modifier = Modifier.padding(top = 8.dp)`), et avant `Spacer(Modifier.height(32.dp))`, ajoute :

```kotlin
            val songId = state.mediaId?.toLongOrNull()
            if (songId != null) {
                val isFavorite = songId in favoriteIds
                FilterChip(
                    selected = isFavorite,
                    onClick = { viewModel.toggleFavorite(songId) },
                    label = { Text(if (isFavorite) "♥ Favori" else "♡ Favori") },
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
```

`FilterChip` est déjà importé dans ce fichier depuis le jalon 3.

---

## Test

1. **Désinstalle l'app** du téléphone, puis **Run** et accepte les permissions.
2. **Favoris** : touche le cœur de deux ou trois morceaux, il se remplit. Ouvre l'onglet *Favoris* : ils y sont, le plus récent en premier. Retouche le cœur : le morceau disparaît de l'onglet.
3. **Playlists** :
   - onglet *Playlists* → *Nouvelle playlist* → donne un nom ;
   - sur un morceau, menu ⋮ → *Ajouter à une playlist* → choisis-la ;
   - ⋮ → *Ajouter à une playlist* → *Nouvelle playlist* : la playlist est créée et le morceau y est ajouté directement ;
   - ouvre la playlist, touche un morceau : la lecture suit l'ordre de la playlist ;
   - ⋮ → *Retirer de cette playlist*, puis *Supprimer* (avec confirmation).
4. **Écran de lecture** : la puce « Favori » est synchronisée avec le cœur de la liste.
5. **File persistée** :
   - lance un morceau, avance la barre un peu, mets en **pause** ;
   - ferme l'app depuis les applications récentes (le service s'arrête puisque c'est en pause) ;
   - rouvre l'app : le mini-player affiche le même morceau, et l'écran de lecture montre la position où tu t'étais arrêté. Appuie sur *Lecture* : ça reprend.
6. **Re-scan** : ferme et rouvre l'app plusieurs fois, les favoris et les playlists restent intacts.

## Limites connues

- **Pas de renommage ni de réordonnancement** des playlists pour l'instant (le champ `position` est prêt pour le glisser-déposer plus tard).
- **La file sauvegardée est la fenêtre de 500 titres**, comme pendant la lecture. La correction de cette limite est la dernière étape de ton plan.
- Le **mode aléatoire et la répétition** ne sont pas restaurés au redémarrage (seulement la file, le morceau et la position).
- Si tu supprimes un fichier audio du téléphone, il disparaît de tes favoris, playlists et file au prochain scan (voulu).
- La position est sauvegardée toutes les 10 secondes pendant la lecture : si le système tue l'app brutalement, tu peux perdre jusqu'à 10 s.

## Si ça ne marche pas

- **Crash au démarrage avec « Room cannot verify the data integrity »** : tu n'as pas désinstallé l'ancienne version. Désinstalle-la et relance.
- **Erreur de compilation Room sur `PlaylistWithCount`** : les alias `AS id, AS name, AS songCount` de la requête doivent correspondre exactement aux noms des champs de la classe.
- **`Unresolved reference` sur `mutableIntStateOf`** : ta version de Compose est ancienne. Remplace par `mutableStateOf(0)`.
- **Au redémarrage, le mini-player n'apparaît pas** : ouvre Logcat, filtre `tag:MusicService` et regarde s'il y a un avertissement « Impossible de restaurer la file ».
- **Autre erreur** : copie-moi le message complet de l'onglet *Build* ou le bloc `FATAL EXCEPTION` de Logcat.

Ce code n'a pas été compilé de mon côté.
