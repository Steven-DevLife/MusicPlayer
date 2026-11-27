# Lecteur de musique Android : modules, Room et MediaLibraryService

Trois parties prêtes à copier : (1) arborescence des modules, (2) schéma Room, (3) service de lecture Media3.
Les versions des bibliothèques ne sont pas figées ici : prends la dernière version stable de chacune dans la doc officielle.

---

## 1. Arborescence des modules

```
MusicPlayer/
├── build-logic/                     # convention plugins (évite de répéter les build.gradle)
│   └── convention/
├── gradle/libs.versions.toml        # catalogue de versions unique
├── settings.gradle.kts
│
├── app/                             # point d'entrée
│   └── src/main/java/com/stifer/music/
│       ├── MusicApp.kt              # @HiltAndroidApp
│       ├── MainActivity.kt
│       └── navigation/AppNavHost.kt
│
├── core/
│   ├── model/                       # Kotlin pur, aucune dépendance Android
│   │   └── Song.kt, Album.kt, Artist.kt, Playlist.kt, LyricLine.kt
│   ├── common/                      # Result, dispatchers, extensions
│   ├── database/                    # Room : entités, DAO, migrations
│   ├── datastore/                   # préférences (thème, égaliseur, tri)
│   ├── data/                        # repositories (source de vérité = Room)
│   ├── media/                       # scan MediaStore + lecture des tags
│   ├── player/                      # MusicService, PlayerConnection, queue
│   ├── network/                     # Retrofit, DTO (v2)
│   ├── designsystem/                # thème Material 3, composants communs
│   └── ui/                          # composants réutilisables (SongItem, MiniPlayer)
│
└── feature/
    ├── library/                     # onglets Morceaux / Albums / Artistes / Dossiers
    ├── nowplaying/                  # écran lecture + mini-player
    ├── playlists/
    ├── lyrics/
    ├── search/
    └── settings/
```

Règles de dépendances :
- `feature/*` dépend de `core/data`, `core/ui`, `core/player`, `core/model`. Jamais d'une autre feature.
- `core/data` dépend de `core/database`, `core/network`, `core/media`, `core/model`.
- `core/model` ne dépend de rien.
- `app` assemble tout.

Extrait de `settings.gradle.kts` :

```kotlin
rootProject.name = "MusicPlayer"
include(":app")
include(":core:model", ":core:common", ":core:database", ":core:datastore")
include(":core:data", ":core:media", ":core:player", ":core:network")
include(":core:designsystem", ":core:ui")
include(":feature:library", ":feature:nowplaying", ":feature:playlists")
include(":feature:lyrics", ":feature:search", ":feature:settings")
```

Extrait de `gradle/libs.versions.toml` (à compléter avec les versions) :

```toml
[versions]
kotlin = "..."
compose-bom = "..."
media3 = "..."
room = "..."
hilt = "..."
coil = "..."

[libraries]
media3-exoplayer = { module = "androidx.media3:media3-exoplayer", version.ref = "media3" }
media3-session   = { module = "androidx.media3:media3-session",   version.ref = "media3" }
media3-ui        = { module = "androidx.media3:media3-ui",        version.ref = "media3" }
room-runtime     = { module = "androidx.room:room-runtime",       version.ref = "room" }
room-ktx         = { module = "androidx.room:room-ktx",           version.ref = "room" }
room-compiler    = { module = "androidx.room:room-compiler",      version.ref = "room" }
hilt-android     = { module = "com.google.dagger:hilt-android",   version.ref = "hilt" }
coil-compose     = { module = "io.coil-kt.coil3:coil-compose",    version.ref = "coil" }
guava-coroutines = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-guava", version = "..." }
```

---

## 2. Schéma Room (module `core/database`)

### Vue d'ensemble

```
artists 1───* albums 1───* songs *───* playlists   (via playlist_songs)
                            │
                            ├──* play_history      (une ligne par écoute)
                            ├──1 lyrics            (cache des paroles)
                            └──* queue_items       (file d'attente persistée)
```

### Entités

```kotlin
@Entity(
    tableName = "songs",
    indices = [
        Index("mediaStoreId", unique = true),
        Index("albumId"), Index("artistId"), Index("title")
    ]
)
data class SongEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mediaStoreId: Long,          // _ID dans MediaStore (clé de synchro avec le scan)
    val uri: String,                 // content://media/external/audio/media/123
    val filePath: String?,           // utile pour trouver un .lrc voisin
    val title: String,
    val artistId: Long?,
    val artistName: String,
    val albumId: Long?,
    val albumTitle: String?,
    val genre: String?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val year: Int?,
    val durationMs: Long,
    val bitrate: Int?,
    val mimeType: String?,
    val sizeBytes: Long?,
    val dateAdded: Long,             // secondes epoch
    val dateModified: Long,
    val isFavorite: Boolean = false,
    val playCount: Int = 0,
    val lastPlayedAt: Long? = null,
    val isHidden: Boolean = false
)

@Entity(tableName = "albums")
data class AlbumEntity(
    @PrimaryKey val id: Long,        // album id MediaStore
    val title: String,
    val artistName: String,
    val artistId: Long?,
    val year: Int?,
    val artworkUri: String?,
    val trackCount: Int
)

@Entity(tableName = "artists")
data class ArtistEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val albumCount: Int,
    val trackCount: Int,
    val imageUri: String? = null
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String? = null,
    val coverUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val remoteId: String? = null,    // pour la sync future (v2)
    val syncState: Int = 0           // 0 = local, 1 = à envoyer, 2 = synchronisé
)

@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songId", "position"],
    foreignKeys = [
        ForeignKey(PlaylistEntity::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(SongEntity::class, ["id"], ["songId"], onDelete = ForeignKey.CASCADE)
    ],
    indices = [Index("songId")]
)
data class PlaylistSongEntity(
    val playlistId: Long,
    val songId: Long,
    val position: Int,               // l'ordre manuel compte
    val addedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "play_history",
    foreignKeys = [ForeignKey(SongEntity::class, ["id"], ["songId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("songId"), Index("playedAt")]
)
data class PlayHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val playedAt: Long = System.currentTimeMillis(),
    val listenedMs: Long,            // durée réellement écoutée
    val completed: Boolean           // écoutée jusqu'au bout ?
)

@Entity(
    tableName = "queue_items",
    foreignKeys = [ForeignKey(SongEntity::class, ["id"], ["songId"], onDelete = ForeignKey.CASCADE)]
)
data class QueueItemEntity(
    @PrimaryKey val position: Int,
    val songId: Long,
    val originalPosition: Int        // pour annuler le mode aléatoire
)

@Entity(
    tableName = "lyrics",
    foreignKeys = [ForeignKey(SongEntity::class, ["id"], ["songId"], onDelete = ForeignKey.CASCADE)]
)
data class LyricsEntity(
    @PrimaryKey val songId: Long,
    val plainText: String?,
    val syncedLrc: String?,          // contenu LRC brut, parsé à l'affichage
    val source: String,              // "local_lrc", "id3", "lrclib", "manual"
    val fetchedAt: Long = System.currentTimeMillis()
)
```

### Recherche instantanée (FTS4)

```kotlin
@Fts4(contentEntity = SongEntity::class)
@Entity(tableName = "songs_fts")
data class SongFtsEntity(
    val title: String,
    val artistName: String,
    val albumTitle: String?
)
```

### DAO essentiels

```kotlin
@Dao
interface SongDao {
    @Query("SELECT * FROM songs WHERE isHidden = 0 ORDER BY title COLLATE NOCASE")
    fun observeAll(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE albumId = :albumId ORDER BY discNumber, trackNumber")
    fun observeByAlbum(albumId: Long): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE isFavorite = 1 ORDER BY title COLLATE NOCASE")
    fun observeFavorites(): Flow<List<SongEntity>>

    @Query("""
        SELECT songs.* FROM songs
        JOIN songs_fts ON songs.id = songs_fts.rowid
        WHERE songs_fts MATCH :query
    """)
    fun search(query: String): Flow<List<SongEntity>>   // passer "abc*" pour le préfixe

    // Mix intelligents : de simples requêtes SQL sur l'historique
    @Query("SELECT * FROM songs ORDER BY playCount DESC LIMIT :limit")
    fun mostPlayed(limit: Int = 50): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE playCount = 0 ORDER BY RANDOM() LIMIT :limit")
    fun neverPlayed(limit: Int = 50): Flow<List<SongEntity>>

    @Upsert suspend fun upsertAll(songs: List<SongEntity>)

    @Query("DELETE FROM songs WHERE mediaStoreId NOT IN (:existingIds)")
    suspend fun deleteMissing(existingIds: List<Long>)

    @Query("UPDATE songs SET isFavorite = :fav WHERE id = :id")
    suspend fun setFavorite(id: Long, fav: Boolean)

    @Query("UPDATE songs SET playCount = playCount + 1, lastPlayedAt = :now WHERE id = :id")
    suspend fun markPlayed(id: Long, now: Long)
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Query("""
        SELECT songs.* FROM songs
        JOIN playlist_songs ps ON songs.id = ps.songId
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position
    """)
    fun observeSongs(playlistId: Long): Flow<List<SongEntity>>

    @Insert suspend fun insert(playlist: PlaylistEntity): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addSong(ref: PlaylistSongEntity)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :pid AND songId = :sid")
    suspend fun removeSong(pid: Long, sid: Long)

    @Delete suspend fun delete(playlist: PlaylistEntity)
}

@Dao
interface HistoryDao {
    @Insert suspend fun insert(entry: PlayHistoryEntity)

    @Query("""
        SELECT songs.* FROM songs
        JOIN play_history h ON songs.id = h.songId
        GROUP BY songs.id ORDER BY MAX(h.playedAt) DESC LIMIT :limit
    """)
    fun recentlyPlayed(limit: Int = 50): Flow<List<SongEntity>>
}
```

### Base de données

```kotlin
@Database(
    entities = [
        SongEntity::class, AlbumEntity::class, ArtistEntity::class,
        PlaylistEntity::class, PlaylistSongEntity::class,
        PlayHistoryEntity::class, QueueItemEntity::class,
        LyricsEntity::class, SongFtsEntity::class
    ],
    version = 1,
    exportSchema = true              // garde les schémas JSON pour écrire les migrations
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun historyDao(): HistoryDao
    // + AlbumDao, ArtistDao, LyricsDao, QueueDao
}
```

### Synchro avec MediaStore (WorkManager)

Principe du scan :
1. Interroger `MediaStore.Audio.Media.EXTERNAL_CONTENT_URI` (filtre `IS_MUSIC = 1`, durée > 30 s pour ignorer les sonneries).
2. Transformer chaque ligne en `SongEntity` et faire `upsertAll`.
3. Appeler `deleteMissing(idsTrouvés)` pour supprimer les fichiers effacés.
4. Déclencher ce scan au premier lancement, puis via un `ContentObserver` sur MediaStore et un `PeriodicWorkRequest` de secours.

Important : `upsertAll` ne doit pas écraser `isFavorite`, `playCount`, `lastPlayedAt`. Utilise soit une requête `UPDATE` ciblée sur les colonnes de métadonnées, soit un `@Upsert` qui relit d'abord ces champs avant d'écrire.

---

## 3. MediaLibraryService (module `core/player`)

### Manifeste

```xml
<uses-permission android:name="android.permission.READ_MEDIA_AUDIO" />
<uses-permission android:name="android.permission.READ_EXTERNAL_STORAGE"
    android:maxSdkVersion="32" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

<application ...>
    <service
        android:name=".player.MusicService"
        android:exported="true"
        android:foregroundServiceType="mediaPlayback">
        <intent-filter>
            <action android:name="androidx.media3.session.MediaLibraryService" />
            <action android:name="android.media.browse.MediaBrowserService" />
        </intent-filter>
    </service>
</application>
```

Les permissions de lecture de médias sont à demander à l'exécution (`READ_MEDIA_AUDIO` à partir d'Android 13, `READ_EXTERNAL_STORAGE` avant).

### Fourniture du lecteur (Hilt)

```kotlin
@Module
@InstallIn(SingletonComponent::class)
object PlayerModule {

    @Provides @Singleton
    fun provideAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()

    @Provides @Singleton
    fun providePlayer(@ApplicationContext context: Context, attrs: AudioAttributes): ExoPlayer =
        ExoPlayer.Builder(context)
            .setAudioAttributes(attrs, /* handleAudioFocus = */ true)  // pause lors d'un appel
            .setHandleAudioBecomingNoisy(true)                         // pause si on débranche le casque
            .setWakeMode(C.WAKE_MODE_LOCAL)                            // garde le CPU éveillé en lecture
            .build()
}
```

### Le service

```kotlin
@AndroidEntryPoint
class MusicService : MediaLibraryService() {

    @Inject lateinit var player: ExoPlayer
    @Inject lateinit var songRepository: SongRepository
    @Inject lateinit var queueStore: QueueStore       // lit/écrit queue_items dans Room

    private var mediaSession: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()

        val activityIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(activityIntent)
            .build()

        // Historique et compteur de lectures
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                item?.mediaId?.toLongOrNull()?.let { id ->
                    scope.launch { songRepository.markPlayed(id) }
                }
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_IDLE || state == Player.STATE_ENDED) persistQueue()
            }
        })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    // L'utilisateur balaie l'app dans les récents : on arrête si rien ne joue
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = mediaSession?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        persistQueue()
        scope.cancel()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    private fun persistQueue() {
        val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        scope.launch(Dispatchers.IO) { queueStore.save(items, player.currentMediaItemIndex) }
    }

    // ---------------------------------------------------------------
    private inner class LibraryCallback : MediaLibrarySession.Callback {

        // Point d'entrée de l'arbre de navigation (Android Auto, Bluetooth, Assistant)
        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false).build()
                ).build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo,
            parentId: String, page: Int, pageSize: Int, params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            scope.future {
                val children = when (parentId) {
                    ROOT_ID       -> rootCategories()               // Morceaux, Albums, Artistes, Playlists
                    ID_SONGS      -> songRepository.getAll().map { it.toMediaItem() }
                    ID_PLAYLISTS  -> songRepository.getPlaylists().map { it.toBrowsableItem() }
                    else          -> songRepository.getChildren(parentId).map { it.toMediaItem() }
                }
                LibraryResult.ofItemList(ImmutableList.copyOf(children), params)
            }

        // Un contrôleur envoie des MediaItem "légers" (juste un mediaId) :
        // on les complète avec l'URI réelle avant de les passer au player.
        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> =
            scope.future {
                mediaItems.map { item ->
                    songRepository.getById(item.mediaId.toLong())?.toMediaItem() ?: item
                }.toMutableList()
            }

        // Appui sur le bouton Play d'un casque alors que l'app est fermée : reprendre la file
        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
            scope.future {
                val saved = queueStore.load()      // items + index + position
                MediaSession.MediaItemsWithStartPosition(
                    saved.items.mapNotNull { songRepository.getById(it)?.toMediaItem() },
                    saved.index, saved.positionMs
                )
            }
    }

    companion object {
        const val ROOT_ID = "root"
        const val ID_SONGS = "songs"
        const val ID_PLAYLISTS = "playlists"
    }
}
```

`scope.future { }` vient de `kotlinx-coroutines-guava`, qui relie les coroutines et les `ListenableFuture` de Media3.

### Conversion Song vers MediaItem

```kotlin
fun SongEntity.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artistName)
                .setAlbumTitle(albumTitle)
                .setTrackNumber(trackNumber)
                .setArtworkUri(Uri.parse("content://media/external/audio/albumart/$albumId"))
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .build()
        ).build()
```

### Côté UI : se connecter au service

```kotlin
@Singleton
class PlayerConnection @Inject constructor(@ApplicationContext private val context: Context) {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val _controller = MutableStateFlow<MediaController?>(null)
    val controller: StateFlow<MediaController?> = _controller

    fun connect() {
        val token = SessionToken(context, ComponentName(context, MusicService::class.java))
        controllerFuture = MediaController.Builder(context, token).buildAsync().also { future ->
            future.addListener(
                { _controller.value = future.get() },
                MoreExecutors.directExecutor()
            )
        }
    }

    fun disconnect() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        _controller.value = null
    }
}
```

Dans les ViewModels, expose l'état du lecteur (titre courant, position, lecture ou pause) en `StateFlow` construit depuis un `Player.Listener` sur ce `MediaController`. L'UI ne parle jamais à `ExoPlayer` directement, seulement au `MediaController` : c'est ce qui garde la lecture indépendante de l'écran.

### Fonctions à brancher ensuite

| Fonction | Où |
|---|---|
| Crossfade / gapless | Gapless natif dans ExoPlayer. Crossfade : deux players alternés ou un `AudioProcessor` personnalisé |
| ReplayGain | Lire les tags, appliquer `player.volume` ou un `LoudnessEnhancer` |
| Égaliseur | `Equalizer(0, player.audioSessionId)` (`audioSessionId` via `Player.Listener.onAudioSessionIdChanged`) |
| Minuteur de sommeil | Coroutine dans le service qui appelle `player.pause()` |
| Boutons perso (favori, shuffle) | `setCustomLayout` / `CommandButton` sur la `MediaSession` |
| Lyrics synchronisés | Parser le LRC, comparer avec `player.currentPosition` toutes les ~100 ms dans le ViewModel |

---

## Ordre de construction conseillé

1. Créer les modules vides + `libs.versions.toml`.
2. `core/model` et `core/database` (schéma ci-dessus) avec un scan MediaStore qui remplit `songs`.
3. Liste de morceaux en Compose, branchée sur `observeAll()`.
4. `MusicService` minimal (player + session + `onAddMediaItems`), puis `PlayerConnection`.
5. Mini-player et écran de lecture.
6. Playlists, file persistée, historique, recherche FTS.
7. Ensuite seulement : lyrics, égaliseur, thème dynamique, puis backend.
