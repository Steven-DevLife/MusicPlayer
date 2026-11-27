# Jalon 1 : afficher tes vraies musiques

Package utilisé partout : `com.stevendevlife.musicplayer`. Sans Hilt pour l'instant (injection manuelle via la classe `Application`).

Résultat attendu : au lancement, l'app demande la permission, scanne les musiques du téléphone, les stocke dans Room et les affiche dans une liste.

Simplifications volontaires par rapport au guide précédent :
- la clé primaire de `songs` est directement l'ID MediaStore (stable, pratique pour les playlists plus tard) ;
- favoris, compteur d'écoutes et historique iront dans des tables séparées au jalon suivant, pour ne jamais être écrasés par un re-scan ;
- pas de pochettes pour l'instant (la gestion correcte demande `loadThumbnail`, on la fera ensuite) ;
- scan lancé depuis le ViewModel, on le passera dans un Worker plus tard.

---

## 0. Dépendances à ajouter

Dans `gradle/libs.versions.toml`, section `[libraries]` (adapte `version.ref` au nom de la version lifecycle déjà présente dans ton fichier, souvent `lifecycleRuntimeKtx`) :

```toml
androidx-lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycleRuntimeKtx" }
androidx-lifecycle-runtime-compose   = { module = "androidx.lifecycle:lifecycle-runtime-compose",   version.ref = "lifecycleRuntimeKtx" }
```

Dans `app/build.gradle.kts`, section `dependencies` :

```kotlin
implementation(libs.androidx.lifecycle.viewmodel.compose)
implementation(libs.androidx.lifecycle.runtime.compose)
```

Puis **Sync Now**.

---

## 1. `data/local/SongEntity.kt`

```kotlin
package com.stevendevlife.musicplayer.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "songs", indices = [Index("title")])
data class SongEntity(
    @PrimaryKey val id: Long,          // _ID de MediaStore
    val uri: String,                   // content://media/external/audio/media/<id>
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val trackNumber: Int,
    val year: Int,
    val dateAdded: Long,               // secondes (epoch)
    val mimeType: String?,
    val sizeBytes: Long
)
```

## 2. `data/local/SongDao.kt`

```kotlin
package com.stevendevlife.musicplayer.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SongDao {

    @Query("SELECT * FROM songs ORDER BY title COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<SongEntity>>

    @Upsert
    suspend fun upsertAll(songs: List<SongEntity>)

    @Query("SELECT id FROM songs")
    suspend fun getAllIds(): List<Long>

    @Query("DELETE FROM songs WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}
```

## 3. `data/local/MusicDatabase.kt`

```kotlin
package com.stevendevlife.musicplayer.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [SongEntity::class],
    version = 1,
    exportSchema = false
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
}
```

Pendant le développement, si tu modifies une entité, **désinstalle l'app du téléphone** avant de relancer (sinon Room refuse d'ouvrir l'ancienne base). Les vraies migrations viendront quand l'app sera utilisée au quotidien.

## 4. `data/media/MediaStoreScanner.kt`

```kotlin
package com.stevendevlife.musicplayer.data.media

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.stevendevlife.musicplayer.data.local.SongEntity

class MediaStoreScanner(private val context: Context) {

    fun scan(): List<SongEntity> {
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)

        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.MIME_TYPE,
            MediaStore.Audio.Media.SIZE
        )

        // Seulement de la musique, et pas les sonneries ou notifications (< 30 s)
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND " +
                "${MediaStore.Audio.Media.DURATION} >= 30000"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val songs = mutableListOf<SongEntity>()

        context.contentResolver.query(collection, projection, selection, null, sortOrder)
            ?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val trackCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val yearCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)

                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    songs += SongEntity(
                        id = id,
                        uri = ContentUris.withAppendedId(collection, id).toString(),
                        title = c.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Titre inconnu",
                        artist = c.getString(artistCol).cleanUnknown("Artiste inconnu"),
                        album = c.getString(albumCol).cleanUnknown("Album inconnu"),
                        albumId = c.getLong(albumIdCol),
                        durationMs = c.getLong(durationCol),
                        trackNumber = c.getInt(trackCol),
                        year = c.getInt(yearCol),
                        dateAdded = c.getLong(dateCol),
                        mimeType = c.getString(mimeCol),
                        sizeBytes = c.getLong(sizeCol)
                    )
                }
            }
        return songs
    }

    // MediaStore renvoie "<unknown>" quand le tag est absent
    private fun String?.cleanUnknown(fallback: String): String =
        if (this.isNullOrBlank() || this == MediaStore.UNKNOWN_STRING) fallback else this
}
```

## 5. `data/repository/SongRepository.kt`

```kotlin
package com.stevendevlife.musicplayer.data.repository

import com.stevendevlife.musicplayer.data.local.SongDao
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.data.media.MediaStoreScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class SongRepository(
    private val dao: SongDao,
    private val scanner: MediaStoreScanner
) {
    // Room = source de vérité : l'UI observe ce flux
    val songs: Flow<List<SongEntity>> = dao.observeAll()

    /** Re-scanne le téléphone, met à jour Room, supprime les fichiers disparus. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        val found = scanner.scan()
        dao.upsertAll(found)

        val foundIds = found.map { it.id }.toHashSet()
        val stale = dao.getAllIds().filterNot { it in foundIds }
        stale.chunked(500).forEach { dao.deleteByIds(it) }   // évite la limite de variables SQLite
    }
}
```

## 6. `MusicApp.kt` (à la racine du package, à côté de `MainActivity.kt`)

```kotlin
package com.stevendevlife.musicplayer

import android.app.Application
import androidx.room.Room
import com.stevendevlife.musicplayer.data.local.MusicDatabase
import com.stevendevlife.musicplayer.data.media.MediaStoreScanner
import com.stevendevlife.musicplayer.data.repository.SongRepository

class MusicApp : Application() {

    private val database by lazy {
        Room.databaseBuilder(this, MusicDatabase::class.java, "music.db").build()
    }

    val songRepository by lazy {
        SongRepository(database.songDao(), MediaStoreScanner(this))
    }
}
```

**Déclare-la dans `AndroidManifest.xml`** : ajoute `android:name=".MusicApp"` dans la balise `<application>` :

```xml
<application
    android:name=".MusicApp"
    ... (le reste ne change pas)>
```

## 7. `ui/library/LibraryViewModel.kt`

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
import com.stevendevlife.musicplayer.data.repository.SongRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(private val repository: SongRepository) : ViewModel() {

    val songs = repository.songs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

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

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                LibraryViewModel(app.songRepository)
            }
        }
    }
}
```

## 8. `ui/library/LibraryScreen.kt`

```kotlin
package com.stevendevlife.musicplayer.ui.library

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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

private val audioPermission =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory)
) {
    val context = LocalContext.current
    val songs by viewModel.songs.collectAsStateWithLifecycle()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    // Demande la permission au premier affichage
    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(audioPermission)
    }

    // Dès que la permission est accordée : scan
    LaunchedEffect(hasPermission) {
        if (hasPermission) viewModel.refresh()
    }

    Column(modifier = modifier.fillMaxSize()) {
        when {
            !hasPermission -> PermissionRequest(onRequest = { launcher.launch(audioPermission) })

            else -> {
                if (viewModel.isScanning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                if (songs.isEmpty() && !viewModel.isScanning) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Aucune musique trouvée sur cet appareil")
                    }
                } else {
                    Text(
                        text = "${songs.size} morceaux",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                    LazyColumn {
                        items(songs, key = { it.id }) { song -> SongRow(song) }
                    }
                }
            }
        }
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
private fun SongRow(song: SongEntity) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            text = song.title,
            style = MaterialTheme.typography.bodyLarge,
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
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
```

## 9. `MainActivity.kt`

Remplace le contenu du `setContent` pour afficher l'écran. Garde la ligne `package` et le nom de ton thème tels qu'ils sont déjà dans ton fichier (le template génère `MusicPlayerTheme`, mais vérifie) :

```kotlin
package com.stevendevlife.musicplayer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.stevendevlife.musicplayer.ui.library.LibraryScreen
import com.stevendevlife.musicplayer.ui.theme.MusicPlayerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MusicPlayerTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    LibraryScreen(modifier = Modifier.padding(innerPadding))
                }
            }
        }
    }
}
```

---

## Test

1. Vérifie que ton téléphone contient quelques fichiers audio (dossier Music ou Téléchargements).
2. **Désinstalle l'ancienne app** du téléphone, puis **Run**.
3. Accepte la permission. La liste doit apparaître avec le nombre de morceaux.
4. Si la liste est vide alors qu'il y a de la musique : attends quelques secondes (le scan peut durer), puis relance l'app.

## Erreurs possibles

- **`Unresolved reference` sur un import** : fais `Alt+Entrée` sur le mot en rouge, Android Studio propose l'import correct. Si c'est `viewModel` ou `collectAsStateWithLifecycle`, vérifie l'étape 0 et refais un Sync.
- **Erreur Room à la compilation** : vérifie que le plugin `ksp` est bien dans `app/build.gradle.kts` et la ligne `ksp(libs.androidx.room.compiler)` dans les dépendances.
- **Autre erreur** : copie-moi le message complet de l'onglet *Build* ou le `FATAL EXCEPTION` de Logcat.
