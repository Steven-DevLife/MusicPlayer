# Jalon 7 : recherche instantanée (titre, artiste, album, dossier)

Résultat attendu : un champ de recherche en haut de la bibliothèque. Les résultats s'affichent pendant que tu tapes, et un toucher sur un résultat lance la lecture avec **la liste des résultats comme file d'attente**.

Comportement de la recherche :
- insensible à la **casse** et aux **accents** : « ete » trouve « Été », « beyonce » trouve « Beyoncé » ;
- les séparateurs sont ignorés : « hip hop » trouve un dossier nommé `Hip-Hop` ;
- **plusieurs mots** : ils doivent tous être présents, dans n'importe quel champ (« marley rock » trouve un titre de Marley rangé dans un dossier Rock) ;
- classement : les titres qui **commencent** par ta recherche d'abord, puis ceux qui la **contiennent**, puis ceux qui la trouvent dans l'artiste, l'album ou le dossier.

## Choix technique

Plutôt qu'une requête SQL, la recherche se fait **en mémoire** sur un index préparé en arrière-plan à partir de la liste des morceaux. Les raisons :
- SQLite ne gère pas les accents dans les recherches `LIKE`, alors que c'est essentiel en français ;
- même avec plusieurs milliers de morceaux, filtrer une liste en mémoire prend quelques millisecondes ;
- l'index se reconstruit tout seul quand le scan met la bibliothèque à jour.

Le seul changement de base de données est une nouvelle colonne **`folder`** (le dossier de chaque morceau). On l'ajoute avec une **vraie migration** Room (version 1 vers 2) : tes favoris et tes playlists sont conservés, **sans désinstaller l'app**. La colonne se remplit au premier scan qui suit.

Fichiers concernés :

| Fichier | Action |
|---|---|
| `data/local/SongEntity.kt` | 1 champ |
| `data/local/Migrations.kt` | créer |
| `data/local/MusicDatabase.kt` | version 2 |
| `MusicApp.kt` | 1 ligne |
| `data/media/MediaStoreScanner.kt` | 4 petites modifications |
| `data/search/SearchIndex.kt` | créer (nouveau package `search`) |
| `ui/library/LibraryViewModel.kt` | ajouts |
| `ui/library/SearchField.kt` | créer |
| `ui/library/SongList.kt` | 2 petites modifications (affichage du dossier) |
| `ui/library/LibraryScreen.kt` | 4 modifications |

---

## 1. `data/local/SongEntity.kt`

Ajoute le champ `folder` à la fin de la classe (après `sizeBytes`), avec une valeur par défaut :

```kotlin
    val sizeBytes: Long,
    val folder: String = ""            // ex. "Music/Rock" (chemin relatif du dossier)
```

## 2. `data/local/Migrations.kt` (nouveau)

```kotlin
package com.stevendevlife.musicplayer.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Version 1 -> 2 : ajout du dossier de chaque morceau. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE songs ADD COLUMN folder TEXT NOT NULL DEFAULT ''")
    }
}
```

Les lignes déjà présentes reçoivent un dossier vide, puis le prochain scan les met à jour (le `@Upsert` du jalon 1 réécrit les colonnes de chaque morceau). Favoris, playlists et file d'attente ne sont pas touchés.

## 3. `data/local/MusicDatabase.kt`

Passe la version à 2 :

```kotlin
@Database(
    entities = [
        SongEntity::class,
        FavoriteEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        QueueItemEntity::class
    ],
    version = 2,                       // <-- était 1
    exportSchema = false
)
```

## 4. `MusicApp.kt`

Branche la migration sur la construction de la base :

```kotlin
    private val database by lazy {
        Room.databaseBuilder(this, MusicDatabase::class.java, "music.db")
            .addMigrations(MIGRATION_1_2)          // <-- nouveau
            .build()
    }
```

Ajoute l'import :

```kotlin
import com.stevendevlife.musicplayer.data.local.MIGRATION_1_2
```

## 5. `data/media/MediaStoreScanner.kt` : 4 petites modifications

Sur Android 10 et plus, MediaStore fournit directement le dossier (`RELATIVE_PATH`, par exemple « Music/Rock/ »). Sur Android 8-9, on le déduit du chemin du fichier.

**a)** Ajoute l'import :

```kotlin
import android.os.Build
```

**b)** Dans `scan()`, juste avant `val projection = arrayOf(`, ajoute :

```kotlin
        // Dossier : colonne différente selon la version d'Android
        val folderColumn =
            if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH
            else MediaStore.Audio.Media.DATA
```

**c)** Ajoute `folderColumn` à la fin du tableau `projection`, et lis sa colonne avec les autres :

```kotlin
            MediaStore.Audio.Media.SIZE,
            folderColumn                                   // <-- nouveau
        )
```

```kotlin
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val folderCol = c.getColumnIndexOrThrow(folderColumn)       // <-- nouveau
```

**d)** Dans la construction de `SongEntity(...)`, ajoute le champ, et ajoute la fonction `folderFrom` en bas de la classe (à côté de `cleanUnknown`) :

```kotlin
                        sizeBytes = c.getLong(sizeCol),
                        folder = folderFrom(c.getString(folderCol))      // <-- nouveau
                    )
```

```kotlin
    // "Music/Rock/" (Android 10+) ou "/storage/emulated/0/Music/Rock/titre.mp3" (Android 8-9)  ->  "Music/Rock"
    private fun folderFrom(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return if (Build.VERSION.SDK_INT >= 29) {
            raw.trim('/')
        } else {
            raw.substringBeforeLast('/').removePrefix("/storage/emulated/0/").trim('/')
        }
    }
```

## 6. `data/search/SearchIndex.kt` (nouveau package `search`)

```kotlin
package com.stevendevlife.musicplayer.data.search

import com.stevendevlife.musicplayer.data.local.SongEntity
import java.text.Normalizer

/**
 * Index de recherche en mémoire. Chaque morceau est associé à un texte « normalisé »
 * (minuscules, sans accents, séparateurs remplacés par des espaces) construit une seule fois.
 */
class SearchIndex private constructor(private val entries: List<Entry>) {

    private class Entry(
        val song: SongEntity,
        val title: String,        // titre normalisé, pour le classement
        val haystack: String      // titre + artiste + album + dossier, normalisés
    )

    fun search(query: String): List<SongEntity> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val tokens = q.split(' ')

        return entries.asSequence()
            .filter { entry -> tokens.all { it in entry.haystack } }
            // Tri stable : à rang égal, l'ordre alphabétique de la bibliothèque est conservé
            .sortedBy { entry ->
                when {
                    entry.title.startsWith(q) -> 0
                    entry.title.contains(q) -> 1
                    else -> 2
                }
            }
            .map { it.song }
            .toList()
    }

    companion object {

        fun build(songs: List<SongEntity>): SearchIndex =
            SearchIndex(songs.map { song ->
                Entry(
                    song = song,
                    title = normalize(song.title),
                    haystack = normalize("${song.title} ${song.artist} ${song.album} ${song.folder}")
                )
            })

        private val accents = Regex("\\p{M}+")
        private val separators = Regex("[^\\p{L}\\p{N}]+")

        fun normalize(text: String): String {
            val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            return decomposed
                .replace(accents, "")          // "é" -> "e"
                .replace(separators, " ")      // "Hip-Hop/2020" -> "hip hop 2020"
                .trim()
        }
    }
}
```

## 7. `ui/library/LibraryViewModel.kt` : ajouts

**a)** Ajoute ces imports :

```kotlin
import androidx.compose.runtime.snapshotFlow
import com.stevendevlife.musicplayer.data.search.SearchIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
```

**b)** Au-dessus de la déclaration `class LibraryViewModel`, ajoute :

```kotlin
/** Résultats d'une recherche, avec le texte pour lequel ils ont été calculés. */
data class SearchResult(val query: String, val songs: List<SongEntity>)
```

**c)** Dans la classe, après `val playlists = ...`, ajoute :

```kotlin
    // --- Recherche ---

    var searchQuery by mutableStateOf("")
        private set

    fun onSearchQueryChange(query: String) {
        searchQuery = query
    }

    // L'index est reconstruit (en arrière-plan) à chaque mise à jour de la bibliothèque
    private val searchIndex = repository.songs
        .map { SearchIndex.build(it) }
        .flowOn(Dispatchers.Default)

    // La recherche attend 120 ms après la dernière frappe pour ne pas se relancer à chaque lettre
    @OptIn(FlowPreview::class)
    val searchResult = combine(
        searchIndex,
        snapshotFlow { searchQuery }.debounce(120)
    ) { index, query -> SearchResult(query, index.search(query)) }
        .flowOn(Dispatchers.Default)
        .asState(SearchResult("", emptyList()))
```

Le champ `searchQuery` est un état Compose (et non un flux) : la saisie reste instantanée et le curseur ne saute pas. Le champ `query` du résultat sert à l'écran à savoir si les résultats affichés correspondent bien à ce qui est tapé, pour ne pas afficher « Aucun résultat » pendant les 120 ms de délai.

## 8. `ui/library/SearchField.kt` (nouveau)

```kotlin
package com.stevendevlife.musicplayer.ui.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    focusManager: FocusManager = LocalFocusManager.current
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        placeholder = { Text("Titre, artiste, album ou dossier") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = "Effacer la recherche")
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() })   // ferme le clavier
    )
}
```

## 9. `ui/library/SongList.kt` : afficher le dossier dans les résultats

Quand un morceau est trouvé grâce à son dossier, on veut voir ce dossier. On ajoute une option `showFolder`.

**a)** Dans la signature de `SongList`, ajoute un paramètre (après `onRemoveFromPlaylist`) et transmets-le à `SongRow` :

```kotlin
    onRemoveFromPlaylist: ((SongEntity) -> Unit)? = null,
    showFolder: Boolean = false                                  // <-- nouveau
) {
```

```kotlin
            SongRow(
                song = song,
                isCurrent = song.id.toString() == currentMediaId,
                isFavorite = song.id in favoriteIds,
                showFolder = showFolder,                         // <-- nouveau
                onClick = { onPlay(index) },
                // ... le reste est inchangé
```

**b)** Dans la signature de `SongRow`, ajoute le paramètre :

```kotlin
private fun SongRow(
    song: SongEntity,
    isCurrent: Boolean,
    isFavorite: Boolean,
    showFolder: Boolean,                                         // <-- nouveau
    onClick: () -> Unit,
    // ... le reste est inchangé
```

Puis, dans la `Column` qui contient le titre et la ligne « artiste · durée », ajoute juste après ce second `Text` :

```kotlin
                if (showFolder && song.folder.isNotBlank()) {
                    Text(
                        text = song.folder,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
```

## 10. `ui/library/LibraryScreen.kt` : 4 modifications

**a)** Ajoute ces imports :

```kotlin
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.platform.LocalFocusManager
```

**b)** Dans `LibraryScreen`, avec les autres `collectAsStateWithLifecycle()`, ajoute :

```kotlin
    val searchResult by viewModel.searchResult.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
```

**c)** Juste après le `BackHandler` existant de la playlist ouverte, ajoute un second `BackHandler` : le bouton Retour efface d'abord la recherche.

```kotlin
    BackHandler(enabled = openedPlaylist == null && viewModel.searchQuery.isNotEmpty()) {
        focusManager.clearFocus()
        viewModel.onSearchQueryChange("")
    }
```

Et dans la racine de l'écran, ajoute `imePadding()` pour que le clavier ne cache pas la liste ni le mini-player :

```kotlin
    Column(modifier = modifier.fillMaxSize().imePadding()) {
```

**d)** Dans le bloc qui affiche le contenu (quand la permission est accordée et qu'aucune playlist n'est ouverte), remplace tout le `else { TabRow(...) ... when (tab) { ... } }` par ceci :

```kotlin
                } else {
                    SearchField(
                        value = viewModel.searchQuery,
                        onValueChange = viewModel::onSearchQueryChange
                    )

                    if (viewModel.searchQuery.isNotBlank()) {

                        // --- Résultats de recherche ---
                        val ready = searchResult.query == viewModel.searchQuery
                        if (ready && searchResult.songs.isNotEmpty()) {
                            Text(
                                text = "${searchResult.songs.size} résultat(s)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                            )
                        }
                        SongList(
                            songs = searchResult.songs,
                            currentMediaId = playerState.mediaId,
                            favoriteIds = favoriteIds,
                            showFolder = true,
                            emptyMessage = if (ready) "Aucun résultat pour « ${viewModel.searchQuery.trim()} »"
                                           else "Recherche…",
                            onPlay = {
                                focusManager.clearFocus()
                                viewModel.playFrom(searchResult.songs, it)
                            },
                            onToggleFavorite = viewModel::toggleFavorite,
                            onAddToPlaylist = { songToAdd = it },
                            modifier = Modifier.weight(1f)
                        )

                    } else {

                        // --- Onglets habituels (inchangés) ---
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
```

Le reste du fichier (permissions, mini-player, dialogues) ne change pas.

---

## Test

1. **Run** (sans désinstaller). Au premier lancement après la mise à jour, Room applique la migration : **tes favoris et tes playlists doivent toujours être là**. Laisse le scan se terminer quelques secondes pour que les dossiers se remplissent.
2. Tape quelques lettres d'un titre : la liste se réduit pendant la frappe.
3. **Accents** : cherche un titre ou un artiste accentué sans taper les accents (« ete » pour « Été »).
4. **Dossier** : tape le nom d'un de tes dossiers de musique (par exemple « download » ou le nom d'un album rangé dans son dossier) : les morceaux de ce dossier apparaissent, avec le chemin du dossier affiché en petit sous chaque titre.
5. **Plusieurs mots** : tape un nom d'artiste et un mot du titre ou du dossier : seuls les morceaux qui contiennent tous les mots restent.
6. **Classement** : cherche un mot qui commence plusieurs titres et apparaît aussi en milieu d'autres titres ou dans des artistes : les titres qui commencent par ce mot passent en premier.
7. Touche un résultat : la lecture démarre, et le compteur de l'écran de lecture indique le **nombre de résultats** comme taille de file.
8. La croix du champ efface la recherche. Le bouton Retour du téléphone efface aussi la recherche (sans quitter l'app) quand elle n'est pas vide.
9. Cherche quelque chose d'inexistant : le message « Aucun résultat pour « ... » » s'affiche.
10. Le clavier ne cache pas le mini-player ni la fin de la liste.

## Si ça ne marche pas

- **Crash au démarrage « Migration didn't properly handle: songs »** : l'entité et la colonne ajoutée ne correspondent pas. Vérifie que `folder: String = ""` est bien dans `SongEntity` (sans `@ColumnInfo`) et que la migration crée `folder TEXT NOT NULL DEFAULT ''`. En dernier recours en développement : désinstalle l'app (tu perds tes favoris et playlists de test).
- **Crash « A migration from 1 to 2 was required but not found »** : l'étape 4 (`.addMigrations(MIGRATION_1_2)`) manque dans `MusicApp.kt`.
- **La recherche par dossier ne trouve rien** : le scan n'a pas encore rempli la colonne. Attends la fin du scan, ou ferme et rouvre l'app. Si le dossier reste vide, vérifie l'étape 5 (colonne `RELATIVE_PATH` ou `DATA` dans la projection).
- **Le curseur saute pendant la saisie** : vérifie que `searchQuery` est bien un état Compose (`by mutableStateOf`) dans le ViewModel et que le champ lit `viewModel.searchQuery`.
- **La recherche est lente avec une très grosse bibliothèque** : dis-moi le nombre de morceaux et le délai constaté. On pourra passer l'index en préparation dans la base de données.
- **`Unresolved reference` sur `snapshotFlow`** : vérifie l'import `androidx.compose.runtime.snapshotFlow`.
- **Autre erreur** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté.

## Après le test

Coche la ligne « Recherche instantanée » dans la feuille de route du `README.md`, puis :

```
git add .
git commit -m "Jalon 7 : recherche instantanée (titre, artiste, album, dossier)"
git tag v0.7
git push --tags
git push
```
