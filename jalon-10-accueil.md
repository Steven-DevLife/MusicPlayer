# Jalon 10 : l'Accueil

Résultat attendu : l'onglet Accueil de la maquette, avec de vraies données.

- **Cassette « Mix du jour »** : une sélection de 30 morceaux, calculée localement, qui change chaque jour. Un toucher la lance.
- **Récemment joués** : les morceaux écoutés en dernier, une ligne défilante de pochettes.
- **Les plus écoutés** : les morceaux que tu écoutes le plus souvent.
- **Carte « Tes favoris »** : raccourci vers ta liste de favoris.

Tout repose sur un **historique d'écoute** que l'app enregistre désormais en arrière-plan.

## Comment ça marche

**Historique** : une écoute est enregistrée quand un morceau a joué **10 secondes d'affilée**. Cela évite de compter les titres qu'on saute tout de suite. La répétition d'un seul titre (mode « un titre ») compte une écoute à chaque tour. L'enregistrement est fait par le **service de lecture**, donc il marche aussi écran éteint.

**Mix du jour**, composé à partir de ta bibliothèque :
- environ 40 % de tes **favoris** ;
- environ 30 % de tes **plus écoutés** ;
- le reste en **découverte** : des morceaux que tu n'as pas écoutés récemment ;
- le tout mélangé avec une graine liée à la date du jour : il est **identique toute la journée**, puis change à minuit. Il est mémorisé, donc il ne se mélange pas à chaque écoute.

Si tu n'as encore ni favoris ni historique (installation neuve), le mix est une sélection au hasard de ta bibliothèque.

**Base de données** : une nouvelle table `play_history`, ajoutée par une **vraie migration** (version 2 vers 3). Tes favoris et playlists sont conservés, **sans désinstaller**.

Fichiers concernés :

| Fichier | Action |
|---|---|
| `data/local/LibraryEntities.kt` | ajouter une entité |
| `data/local/LibraryDaos.kt` | ajouter un DAO |
| `data/local/Migrations.kt` | ajouter la migration |
| `data/local/MusicDatabase.kt` | remplacer |
| `data/repository/HistoryRepository.kt` | créer |
| `data/mix/DailyMix.kt` | créer (nouveau package `mix`) |
| `data/AppPreferences.kt` | 2 propriétés |
| `MusicApp.kt` | remplacer |
| `player/MusicService.kt` | 3 modifications |
| `ui/home/HomeViewModel.kt` | créer |
| `ui/components/CassetteMix.kt` | créer |
| `ui/home/HomeScreen.kt` | remplacer |
| `ui/app/MusicPlayerApp.kt` | 1 ligne |

---

## 1. `data/local/LibraryEntities.kt` : ajoute l'entité

À la suite des autres entités :

```kotlin
@Entity(
    tableName = "play_history",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("songId"), Index("playedAt")]
)
data class PlayHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val playedAt: Long                 // millisecondes (epoch)
)
```

## 2. `data/local/LibraryDaos.kt` : ajoute le DAO

```kotlin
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
}
```

## 3. `data/local/Migrations.kt` : ajoute la migration

```kotlin
/** Version 2 -> 3 : historique d'écoute. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `play_history` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`songId` INTEGER NOT NULL, " +
                    "`playedAt` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`songId`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_play_history_songId` ON `play_history` (`songId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_play_history_playedAt` ON `play_history` (`playedAt`)")
    }
}
```

Le texte SQL doit correspondre exactement à ce que Room attend (noms de colonnes, clé étrangère, noms des index). Si tu modifies l'entité, adapte-le.

## 4. `data/local/MusicDatabase.kt` (remplace le fichier)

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
        QueueItemEntity::class,
        PlayHistoryEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun queueDao(): QueueDao
    abstract fun historyDao(): HistoryDao
}
```

## 5. `data/repository/HistoryRepository.kt`

```kotlin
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
}
```

## 6. `data/mix/DailyMix.kt` (nouveau package `mix`)

```kotlin
package com.stevendevlife.musicplayer.data.mix

import com.stevendevlife.musicplayer.data.local.SongEntity
import kotlin.random.Random

object DailyMix {

    /**
     * Compose le mix : ~40 % de favoris, ~30 % de plus écoutés, le reste en découverte
     * (morceaux pas écoutés récemment). Le résultat dépend de [seed] : même graine, même mix.
     */
    fun build(
        all: List<SongEntity>,
        favorites: List<SongEntity>,
        mostPlayed: List<SongEntity>,
        recent: List<SongEntity>,
        seed: Long,
        size: Int = 30
    ): List<SongEntity> {
        val random = Random(seed)
        val picked = LinkedHashMap<Long, SongEntity>()

        fun take(source: List<SongEntity>, max: Int) {
            if (max <= 0) return
            source.shuffled(random).asSequence()
                .filter { it.id !in picked }
                .take(max)
                .forEach { picked[it.id] = it }
        }

        take(favorites, size * 4 / 10)
        take(mostPlayed, size * 3 / 10)

        val recentIds = recent.mapTo(HashSet()) { it.id }
        take(all.filter { it.id !in recentIds }, size - picked.size)     // découverte

        // Petite bibliothèque : on complète avec n'importe quel morceau
        if (picked.size < size) take(all, size - picked.size)

        return picked.values.toList().shuffled(random)
    }
}
```

## 7. `data/AppPreferences.kt` : 2 propriétés

Ajoute dans la classe (à côté des autres propriétés) :

```kotlin
    /** Jour (numéro de jour depuis 1970) pour lequel le mix mémorisé a été composé. */
    var dailyMixDay: Long
        get() = prefs.getLong(KEY_MIX_DAY, -1L)
        set(value) = prefs.edit().putLong(KEY_MIX_DAY, value).apply()

    /** Identifiants des morceaux du mix du jour, séparés par des virgules. */
    var dailyMixIds: String
        get() = prefs.getString(KEY_MIX_IDS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MIX_IDS, value).apply()
```

et dans le `companion object` :

```kotlin
        const val KEY_MIX_DAY = "daily_mix_day"
        const val KEY_MIX_IDS = "daily_mix_ids"
```

## 8. `MusicApp.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer

import android.app.Application
import androidx.room.Room
import com.stevendevlife.musicplayer.data.AppPreferences
import com.stevendevlife.musicplayer.data.local.MIGRATION_1_2
import com.stevendevlife.musicplayer.data.local.MIGRATION_2_3
import com.stevendevlife.musicplayer.data.local.MusicDatabase
import com.stevendevlife.musicplayer.data.media.MediaStoreScanner
import com.stevendevlife.musicplayer.data.repository.HistoryRepository
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.data.repository.QueueStore
import com.stevendevlife.musicplayer.data.repository.SongRepository
import com.stevendevlife.musicplayer.player.PlayerConnection

class MusicApp : Application() {

    private val database by lazy {
        Room.databaseBuilder(this, MusicDatabase::class.java, "music.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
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

    val queueStore by lazy { QueueStore(database.queueDao(), this) }

    val playerConnection by lazy { PlayerConnection(this) }
}
```

## 9. `player/MusicService.kt` : 3 modifications

**a)** Ajoute le dépôt d'historique et deux variables, à côté de `queueStore` et `progressJob` :

```kotlin
    private val historyRepository by lazy { (application as MusicApp).historyRepository }

    private var historyJob: Job? = null
    private var recordedFor: String? = null      // morceau dont l'écoute en cours est déjà comptée
```

**b)** Dans l'objet `persistListener`, ajoute une ligne à `onMediaItemTransition` et une à la fin de `onIsPlayingChanged` :

```kotlin
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            saveProgress()
            recordedFor = null                 // <-- nouveau : nouveau morceau, nouvelle écoute
            scheduleHistoryRecord()            // <-- nouveau
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            progressJob?.cancel()
            if (isPlaying) {
                progressJob = mainScope.launch {
                    while (true) {
                        delay(10_000)
                        saveProgress()
                    }
                }
            } else {
                saveProgress()
            }
            scheduleHistoryRecord()            // <-- nouveau
        }
```

**c)** Ajoute cette fonction dans la classe (par exemple à côté de `saveProgress()`), et la constante dans le `companion object` :

```kotlin
    /**
     * Compte une écoute quand le morceau a joué [HISTORY_AFTER_MS] sans interruption.
     * Une pause annule le décompte, la reprise le relance.
     */
    private fun scheduleHistoryRecord() {
        historyJob?.cancel()
        val mediaId = player.currentMediaItem?.mediaId
        if (mediaId == null || mediaId == recordedFor || !player.isPlaying) return

        historyJob = mainScope.launch {
            delay(HISTORY_AFTER_MS)
            recordedFor = mediaId
            val songId = mediaId.toLongOrNull() ?: return@launch
            launch(Dispatchers.IO) {
                try {
                    historyRepository.record(songId)
                } catch (e: Exception) {
                    Log.w(TAG, "Impossible d'enregistrer l'écoute", e)
                }
            }
        }
    }
```

```kotlin
    private companion object {
        const val TAG = "MusicService"
        const val HISTORY_AFTER_MS = 10_000L          // <-- nouveau
    }
```

(Si ton `companion object` ne contient que `TAG`, ajoute simplement la deuxième ligne.)

## 10. `ui/home/HomeViewModel.kt`

```kotlin
package com.stevendevlife.musicplayer.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.data.AppPreferences
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.data.mix.DailyMix
import com.stevendevlife.musicplayer.data.repository.HistoryRepository
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.data.repository.SongRepository
import com.stevendevlife.musicplayer.player.PlayerConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

class HomeViewModel(
    songRepository: SongRepository,
    playlistRepository: PlaylistRepository,
    historyRepository: HistoryRepository,
    private val prefs: AppPreferences,
    private val player: PlayerConnection
) : ViewModel() {

    private fun <T> Flow<T>.asState(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val songCount = songRepository.songs.map { it.size }.asState(0)
    val favoriteCount = playlistRepository.favoriteSongs.map { it.size }.asState(0)
    val recentlyPlayed = historyRepository.recentlyPlayed(20).asState(emptyList())
    val mostPlayed = historyRepository.mostPlayed(20).asState(emptyList())

    val dailyMix: StateFlow<List<SongEntity>> = combine(
        songRepository.songs,
        playlistRepository.favoriteSongs,
        historyRepository.mostPlayed(30),
        historyRepository.recentlyPlayed(50)
    ) { all, favorites, top, recent -> resolveMix(all, favorites, top, recent) }
        .flowOn(Dispatchers.Default)
        .asState(emptyList())

    /**
     * Le mix est composé une fois par jour puis mémorisé : il ne change pas pendant que
     * l'historique et les favoris évoluent, et il reste le même après un redémarrage.
     */
    private fun resolveMix(
        all: List<SongEntity>,
        favorites: List<SongEntity>,
        top: List<SongEntity>,
        recent: List<SongEntity>
    ): List<SongEntity> {
        if (all.isEmpty()) return emptyList()
        val today = LocalDate.now().toEpochDay()

        if (prefs.dailyMixDay == today) {
            val byId = all.associateBy { it.id }
            val saved = prefs.dailyMixIds.split(',')
                .mapNotNull { it.toLongOrNull() }
                .mapNotNull { byId[it] }               // ignore les fichiers disparus depuis
            if (saved.isNotEmpty()) return saved
        }

        val mix = DailyMix.build(all, favorites, top, recent, seed = today)
        prefs.dailyMixDay = today
        prefs.dailyMixIds = mix.joinToString(",") { it.id.toString() }
        return mix
    }

    fun playMix() = playFrom(dailyMix.value, 0)

    fun playFrom(list: List<SongEntity>, index: Int) {
        if (index !in list.indices) return
        player.playQueue(list.map { it.id }, index)
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                HomeViewModel(
                    app.songRepository,
                    app.playlistRepository,
                    app.historyRepository,
                    app.appPreferences,
                    app.playerConnection
                )
            }
        }
    }
}
```

## 11. `ui/components/CassetteMix.kt`

La cassette de la maquette, dessinée en code. Elle s'adapte à la largeur disponible.

```kotlin
package com.stevendevlife.musicplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.stevendevlife.musicplayer.ui.theme.BrandOrange

/** Cassette « Mix du jour ». Un toucher lance la lecture. */
@Composable
fun CassetteMix(
    label: String,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(2.1f)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(role = Role.Button, onClickLabel = "Écouter", onClick = onClick)
            .semantics { contentDescription = description }
            .padding(14.dp)
    ) {
        // Étiquette bleue
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF2F52D0))
        ) {
            // Bandeau crème avec le titre
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 14.dp, top = 10.dp, end = 60.dp)
                    .fillMaxWidth()
                    .heightIn(min = 28.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFFBF7EA)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = Color(0xFF1A1A1A),
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }

            // Fenêtre de la bande : deux bobines et la bande orange
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 34.dp, vertical = 12.dp)
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF0C0C0E))
                    .padding(horizontal = 8.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Reel()
                Box(
                    Modifier
                        .size(width = 36.dp, height = 20.dp)
                        .background(BrandOrange)
                )
                Reel()
            }
        }
    }
}

@Composable
private fun Reel() {
    Box(
        Modifier
            .size(30.dp)
            .border(4.dp, Color(0xFFEEEEEE), CircleShape)
    )
}
```

## 12. `ui/home/HomeScreen.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.app.WidthClass
import com.stevendevlife.musicplayer.ui.app.rememberLayoutInfo
import com.stevendevlife.musicplayer.ui.components.AppLogo
import com.stevendevlife.musicplayer.ui.components.Artwork
import com.stevendevlife.musicplayer.ui.components.CassetteMix

@Composable
fun HomeScreen(
    onOpenFavorites: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
) {
    val songCount by viewModel.songCount.collectAsStateWithLifecycle()
    val favoriteCount by viewModel.favoriteCount.collectAsStateWithLifecycle()
    val recent by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val top by viewModel.mostPlayed.collectAsStateWithLifecycle()
    val mix by viewModel.dailyMix.collectAsStateWithLifecycle()

    // Pochettes un peu plus grandes sur tablette
    val cardSize = if (rememberLayoutInfo().widthClass == WidthClass.Compact) 112.dp else 140.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        // En-tête
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppLogo()
            Spacer(Modifier.width(10.dp))
            Text("MusicPlayer", style = MaterialTheme.typography.titleLarge)
        }

        if (songCount == 0) {
            Text(
                text = "Ta bibliothèque est vide pour l'instant. Ajoute de la musique sur ton téléphone : " +
                        "elle apparaîtra ici après l'analyse.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 48.dp)
            )
            return@Column
        }

        // Cassette « Mix du jour »
        val mixDescription = if (mix.isEmpty()) "Mix du jour en préparation"
                             else "Mix du jour, ${mix.size} morceaux. Toucher pour écouter."
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            CassetteMix(
                label = "Mix du jour",
                description = mixDescription,
                onClick = viewModel::playMix,
                modifier = Modifier.widthIn(max = 480.dp)
            )
        }
        Text(
            text = if (mix.isEmpty()) "Préparation du mix…" else "${mix.size} morceaux · pour aujourd'hui",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        )

        // Récemment joués / Les plus écoutés
        if (recent.isNotEmpty()) {
            SectionTitle("Récemment joués")
            SongCardsRow(recent, cardSize) { viewModel.playFrom(recent, it) }
        }
        if (top.isNotEmpty()) {
            SectionTitle("Les plus écoutés")
            SongCardsRow(top, cardSize) { viewModel.playFrom(top, it) }
        }
        if (recent.isEmpty()) {
            Text(
                text = "Écoute un morceau : tes récents et tes plus écoutés apparaîtront ici.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp)
            )
        }

        // Favoris
        FavoritesCard(count = favoriteCount, onClick = onOpenFavorites)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp)
    )
}

@Composable
private fun SongCardsRow(songs: List<SongEntity>, cardSize: Dp, onPlay: (Int) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
            Column(
                modifier = Modifier
                    .width(cardSize)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onPlay(index) }
            ) {
                Artwork(
                    songId = song.id,
                    albumId = song.albumId,
                    sizePx = 300,
                    modifier = Modifier.size(cardSize),
                    cornerRadius = 14.dp
                )
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FavoritesCard(count: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.tertiary)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Tes favoris",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiary
                )
                Text(
                    text = when (count) {
                        0 -> "Aucun favori pour l'instant"
                        1 -> "1 morceau"
                        else -> "$count morceaux"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiary
                )
            }
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiary
            )
        }
    }
}
```

## 13. `ui/app/MusicPlayerApp.kt` : 1 ligne

Dans le `NavHost`, remplace `composable(Destination.Home.route) { HomeScreen() }` par :

```kotlin
                            composable(Destination.Home.route) {
                                HomeScreen(onOpenFavorites = { navController.navigate(ROUTE_FAVORITES) })
                            }
```

---

## Test

1. **Run** (sans désinstaller). Au premier lancement, Room applique la migration : **tes favoris et tes playlists doivent être là**.
2. **Accueil** : la cassette « Mix du jour » apparaît avec « 30 morceaux · pour aujourd'hui » (ou moins si ta bibliothèque est petite). Les sections récents et plus écoutés sont vides, avec le message d'aide. La carte turquoise indique ton nombre de favoris.
3. **Historique** : lance un morceau et laisse-le jouer **plus de 10 secondes**. Reviens sur Accueil : « Récemment joués » apparaît avec la pochette. Un morceau lancé puis sauté avant 10 secondes n'est pas compté.
4. **Plus écoutés** : écoute le même morceau plusieurs fois (avec « répéter un titre » c'est rapide). Il monte dans « Les plus écoutés ».
5. **Mix** : touche la cassette, la lecture démarre sur le premier morceau du mix, et le compteur de l'écran de lecture indique la taille du mix. Ferme et rouvre l'app : **le mix est identique** (il change le lendemain).
6. **Favoris** : touche la carte turquoise, la liste de tes favoris s'ouvre, et Retour revient sur Accueil.
7. **Écran éteint** : lance un morceau, éteins l'écran 15 secondes, rallume : il est dans « Récemment joués » (l'enregistrement est fait par le service).
8. **Tablette ou paysage** : les pochettes sont plus grandes, la cassette reste centrée avec une largeur limitée.
9. **Mode clair et sombre** : la carte favoris passe du turquoise clair (sombre) au vert profond (clair).

Pour voir un nouveau mix sans attendre demain, efface les données de l'app (tu perds tes playlists de test), ou change la date du téléphone d'un jour. Un bouton « Régénérer » pourra venir avec les Réglages.

## Si ça ne marche pas

- **Crash au démarrage « Migration didn't properly handle: play_history »** : le texte SQL de la migration ne correspond pas à l'entité. Compare-le avec l'étape 3 (noms des index, clé étrangère). En dernier recours en développement : désinstalle l'app.
- **Crash « A migration from 2 to 3 was required but not found »** : `MIGRATION_2_3` n'est pas dans `addMigrations(...)` de `MusicApp.kt`.
- **L'historique reste vide** : cherche dans Logcat (filtre `tag:MusicService`) un avertissement « Impossible d'enregistrer l'écoute ». Vérifie aussi que `scheduleHistoryRecord()` est bien appelée dans les deux méthodes de l'étape 9b.
- **Le mix change à chaque ouverture** : les préférences ne sont pas sauvegardées. Vérifie les deux propriétés de l'étape 7.
- **`Unresolved reference: toEpochDay`** : `LocalDate` n'est pas importé (`java.time.LocalDate`).
- **Erreur sur `Arrangement.SpaceBetween` dans `CassetteMix.kt`** : ajoute l'import `androidx.compose.foundation.layout.Arrangement` et remplace le nom complet par `Arrangement.SpaceBetween`.
- **Autre erreur** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté.

## Après le test

```
git add .
git commit -m "Jalon 10 : accueil (historique d'écoute, mix du jour, récemment joués, plus écoutés)"
git tag v0.10
git push --tags
git push
```

## Prochain jalon

Le **jalon 11** enrichit la Bibliothèque : les onglets **Albums**, **Artistes** et **Dossiers**, avec les pages de détail (ouvrir un album, voir ses morceaux, lancer la lecture, parcourir les dossiers de ton téléphone).
