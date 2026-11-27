# Jalon 5 : pochettes d'albums et design

Résultat attendu :
- les **pochettes** s'affichent dans la liste, le mini-player, l'écran de lecture et la **notification** (écran verrouillé compris) ;
- de **vraies icônes** remplacent les boutons texte (lecture, pause, suivant, cœur, menu, etc.) ;
- l'écran de lecture prend les **couleurs de la pochette** (dégradé de fond, bouton lecture, barre de progression), avec une transition douce quand le morceau change.

Principes :
- Pas de bibliothèque d'images externe : un petit chargeur maison avec **cache mémoire** (`LruCache`). Sur Android 10+ il utilise `loadThumbnail` (la méthode officielle), sur Android 8-9 il lit la pochette intégrée au fichier.
- Les couleurs viennent de l'API **Palette** d'AndroidX. Si un morceau n'a pas de pochette, l'app retombe sur la couleur du thème.
- Un morceau sans pochette affiche une icône de note de musique sur fond neutre.

Fichiers concernés :

| Fichier | Action |
|---|---|
| `libs.versions.toml` et `app/build.gradle.kts` | 2 dépendances |
| `data/media/ArtworkLoader.kt` | créer |
| `ui/components/Artwork.kt` | créer (nouveau package `components`) |
| `player/MediaItemMapper.kt` | remplacer |
| `player/PlayerConnection.kt` | 2 petites modifications |
| `player/ArtworkBitmapLoader.kt` | créer (pochette de la notification) |
| `player/MusicService.kt` | 1 ligne |
| `ui/library/SongList.kt` | remplacer |
| `ui/library/MiniPlayer.kt` | créer, et supprimer l'ancien dans `LibraryScreen.kt` |
| `ui/library/PlaylistsUi.kt` | 1 petite modification |
| `ui/nowplaying/NowPlayingScreen.kt` | remplacer |
| `ui/theme/Theme.kt` | optionnel (palette de couleurs) |

Pas de nouvelle permission, et la base de données ne change pas : **pas besoin de désinstaller** l'app cette fois.

---

## 0. Dépendances

Dans `gradle/libs.versions.toml` :

```toml
[versions]
palette = "1.0.0"

[libraries]
androidx-palette = { module = "androidx.palette:palette", version.ref = "palette" }
androidx-compose-material-icons-extended = { group = "androidx.compose.material", name = "material-icons-extended" }
```

La seconde ligne n'a pas de version : elle est gérée par le BOM Compose déjà présent dans ton projet (la ligne `implementation(platform(libs.androidx.compose.bom))` de `app/build.gradle.kts`).

Dans `app/build.gradle.kts`, section `dependencies` :

```kotlin
implementation(libs.androidx.palette)
implementation(libs.androidx.compose.material.icons.extended)
```

Puis **Sync Now**. La bibliothèque d'icônes étendue est grosse : le premier build sera un peu plus long, et elle est réduite automatiquement dans les versions « release ».

---

## 1. `data/media/ArtworkLoader.kt`

```kotlin
package com.stevendevlife.musicplayer.data.media

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

object ArtworkLoader {

    // Cache mémoire : 1/8 de la mémoire disponible pour l'app, mesuré en Ko
    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    // Morceaux dont on sait qu'ils n'ont pas de pochette (évite de réessayer en boucle)
    private val missing = ConcurrentHashMap.newKeySet<String>()

    private fun albumKey(albumId: Long, sizePx: Int) = "a:$albumId:$sizePx"
    private fun songKey(songId: Long, sizePx: Int) = "s:$songId:$sizePx"

    /** Lecture instantanée du cache uniquement (aucun accès disque). */
    fun peek(songId: Long, albumId: Long, sizePx: Int): Bitmap? =
        (if (albumId > 0) cache.get(albumKey(albumId, sizePx)) else null)
            ?: cache.get(songKey(songId, sizePx))

    suspend fun load(context: Context, songId: Long, albumId: Long, sizePx: Int): Bitmap? =
        withContext(Dispatchers.IO) { loadBlocking(context, songId, albumId, sizePx) }

    /** Version bloquante : à appeler depuis un thread d'arrière-plan uniquement. */
    fun loadBlocking(context: Context, songId: Long, albumId: Long, sizePx: Int): Bitmap? {
        peek(songId, albumId, sizePx)?.let { return it }
        if (songKey(songId, sizePx) in missing) return null

        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId)
        val bitmap = try {
            if (Build.VERSION.SDK_INT >= 29) {
                context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null)
            } else {
                loadEmbedded(context, uri, sizePx)
            }?.toSoftware()
        } catch (e: Exception) {
            null
        }

        if (bitmap == null) {
            missing.add(songKey(songId, sizePx))
        } else {
            // Les morceaux d'un même album partagent la pochette quand l'album est connu
            cache.put(if (albumId > 0) albumKey(albumId, sizePx) else songKey(songId, sizePx), bitmap)
        }
        return bitmap
    }

    // Android 8-9 : pochette intégrée au fichier audio
    private fun loadEmbedded(context: Context, uri: android.net.Uri, sizePx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture?.let { decodeSampled(it, sizePx) }
        } finally {
            retriever.release()
        }
    }

    private fun decodeSampled(data: ByteArray, targetPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(data, 0, data.size, options)
    }

    // Palette ne sait pas lire les bitmaps « matériels » : on les convertit
    private fun Bitmap.toSoftware(): Bitmap =
        if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) ?: this else this
}
```

## 2. `ui/components/Artwork.kt` (nouveau package `components`)

```kotlin
package com.stevendevlife.musicplayer.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import com.stevendevlife.musicplayer.data.media.ArtworkLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Charge la pochette (cache d'abord, disque ensuite). Renvoie null tant qu'elle n'est pas prête. */
@Composable
fun rememberArtwork(songId: Long?, albumId: Long, sizePx: Int): Bitmap? {
    val context = LocalContext.current.applicationContext
    val bitmap by produceState<Bitmap?>(initialValue = null, songId, albumId, sizePx) {
        // On repart du cache (ou de rien) pour ne pas afficher la pochette du morceau précédent
        value = songId?.let { ArtworkLoader.peek(it, albumId, sizePx) }
        if (value == null && songId != null) {
            value = ArtworkLoader.load(context, songId, albumId, sizePx)
        }
    }
    return bitmap
}

/** Couleur dominante de la pochette ([fallback] si absente ou illisible). */
@Composable
fun rememberAccentColor(bitmap: Bitmap?, fallback: Color): Color {
    val color by produceState(initialValue = fallback, bitmap, fallback) {
        value = if (bitmap == null) {
            fallback
        } else {
            withContext(Dispatchers.Default) {
                val palette = Palette.from(bitmap).maximumColorCount(16).generate()
                val rgb = (palette.vibrantSwatch ?: palette.mutedSwatch ?: palette.dominantSwatch)?.rgb
                if (rgb != null) Color(rgb) else fallback
            }
        }
    }
    return color
}

/** Affiche un bitmap en carré arrondi, ou une icône de note si [bitmap] est null. */
@Composable
fun ArtworkImage(
    bitmap: Bitmap?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Raccourci : charge et affiche la pochette d'un morceau. */
@Composable
fun Artwork(
    songId: Long?,
    albumId: Long,
    sizePx: Int,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp
) {
    ArtworkImage(rememberArtwork(songId, albumId, sizePx), modifier, cornerRadius)
}
```

## 3. `player/MediaItemMapper.kt` (remplace le fichier)

On ajoute l'URI de pochette (pour la notification) et l'identifiant d'album (pour le cache).

```kotlin
package com.stevendevlife.musicplayer.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.stevendevlife.musicplayer.data.local.SongEntity

const val EXTRA_ALBUM_ID = "albumId"

fun SongEntity.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(Uri.parse(uri))          // lu par ArtworkBitmapLoader pour la notification
                .setExtras(Bundle().apply { putLong(EXTRA_ALBUM_ID, albumId) })
                .build()
        )
        .build()
```

## 4. `player/PlayerConnection.kt` : 2 petites modifications

**a)** Dans `data class PlayerUiState`, ajoute un champ (par exemple après `artist`) :

```kotlin
    val albumId: Long = 0L,
```

**b)** Dans `private fun publish(player: Player)`, ajoute la ligne correspondante dans la construction de `PlayerUiState(...)` :

```kotlin
            albumId = item?.mediaMetadata?.extras?.getLong(EXTRA_ALBUM_ID) ?: 0L,
```

## 5. `player/ArtworkBitmapLoader.kt` (pochette dans la notification)

Media3 charge la pochette de la notification via un `BitmapLoader`. Le chargeur par défaut ne sait pas lire les pochettes des fichiers locaux sur Android 10+ : celui-ci utilise notre `ArtworkLoader`.

```kotlin
package com.stevendevlife.musicplayer.player

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.stevendevlife.musicplayer.data.media.ArtworkLoader
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class ArtworkBitmapLoader(private val context: Context) : BitmapLoader {

    private val executor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val fallback = DataSourceBitmapLoader(context)

    override fun supportsMimeType(mimeType: String): Boolean = fallback.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        fallback.decodeBitmap(data)

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val songId = songIdOrNull(uri) ?: return fallback.loadBitmap(uri)
        return executor.submit(Callable {
            ArtworkLoader.loadBlocking(context, songId, 0L, 512)
                ?: throw IOException("Pas de pochette pour ce morceau")
        })
    }

    // content://media/external/audio/media/<id> -> <id>
    private fun songIdOrNull(uri: Uri): Long? =
        if (uri.scheme == "content" && uri.authority == "media") {
            runCatching { ContentUris.parseId(uri) }.getOrNull()
        } else null
}
```

**Si ce fichier ne compile pas** (l'API `BitmapLoader` varie selon la version de Media3), supprime-le et supprime la ligne `.setBitmapLoader(...)` de l'étape suivante : tout le reste du jalon fonctionne sans, seule la pochette de la notification manquera. Dans ce cas, envoie-moi l'erreur exacte.

## 6. `player/MusicService.kt` : 1 ligne

Dans `onCreate()`, ajoute `.setBitmapLoader(...)` dans la construction de la session :

```kotlin
        mediaSession = MediaLibrarySession.Builder(
            this, player, object : MediaLibrarySession.Callback {}
        )
            .setSessionActivity(openAppIntent)
            .setBitmapLoader(ArtworkBitmapLoader(this))      // <-- nouveau
            .build()
```

## 7. `ui/library/SongList.kt` (remplace le fichier)

Pochette miniature à gauche de chaque ligne, vraies icônes pour le cœur et le menu.

```kotlin
package com.stevendevlife.musicplayer.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import com.stevendevlife.musicplayer.ui.components.Artwork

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
            .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Artwork(
                songId = song.id,
                albumId = song.albumId,
                sizePx = 128,
                modifier = Modifier.size(48.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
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
        }

        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                tint = if (isFavorite) MaterialTheme.colorScheme.primary
                       else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Plus d'options")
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

## 8. `ui/library/MiniPlayer.kt` (nouveau)

```kotlin
package com.stevendevlife.musicplayer.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stevendevlife.musicplayer.player.PlayerUiState
import com.stevendevlife.musicplayer.ui.components.Artwork

@Composable
fun MiniPlayer(
    state: PlayerUiState,
    onOpen: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit
) {
    Surface(tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpen),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Artwork(
                    songId = state.mediaId?.toLongOrNull(),
                    albumId = state.albumId,
                    sizePx = 128,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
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
            }
            IconButton(onClick = onPrevious) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Précédent")
            }
            IconButton(onClick = onPlayPause) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Lecture"
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Suivant")
            }
        }
    }
}
```

**Dans `ui/library/LibraryScreen.kt`**, supprime l'ancienne fonction `private fun MiniPlayer(...)` en bas du fichier (de `@Composable private fun MiniPlayer(` jusqu'à son accolade fermante). Sans cette suppression, le compilateur signalera un conflit. L'appel `MiniPlayer(state = ..., onOpen = ..., ...)` plus haut ne change pas, puisque le nom et les paramètres sont identiques. Les imports devenus inutiles (`Surface`, `PlayerUiState`, etc.) ne gênent pas.

## 9. `ui/library/PlaylistsUi.kt` : 1 petite modification

Dans `PlaylistDetail`, remplace le `Row` d'en-tête (celui qui contient « Retour », le nom et « Supprimer ») par :

```kotlin
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = "Supprimer la playlist")
            }
        }
```

Et ajoute ces imports en haut du fichier :

```kotlin
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
```

## 10. `ui/nowplaying/NowPlayingScreen.kt` (remplace le fichier)

Grande pochette, dégradé de fond tiré de la pochette, bouton lecture et barre de progression colorés avec le même accent, vraies icônes.

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import com.stevendevlife.musicplayer.ui.components.ArtworkImage
import com.stevendevlife.musicplayer.ui.components.rememberAccentColor
import com.stevendevlife.musicplayer.ui.components.rememberArtwork
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun NowPlayingScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = viewModel(factory = PlayerViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()

    BackHandler(onBack = onClose)

    // --- Couleurs dérivées de la pochette ---
    val songId = state.mediaId?.toLongOrNull()
    val artwork = rememberArtwork(songId, state.albumId, sizePx = 600)

    val surface = MaterialTheme.colorScheme.surface
    val fallback = MaterialTheme.colorScheme.primary
    val extracted = rememberAccentColor(artwork, fallback)

    // Si la couleur extraite se confond avec le fond, on garde la couleur du thème
    val target = if (abs(extracted.luminance() - surface.luminance()) > 0.15f) extracted else fallback
    val accent by animateColorAsState(target, tween(600), label = "accent")
    val gradientTop = accent.copy(alpha = 0.45f).compositeOver(surface)
    val onAccent = if (accent.luminance() > 0.5f) Color.Black else Color.White

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(gradientTop, surface)))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
                }
            }

            Spacer(Modifier.weight(1f))

            ArtworkImage(
                bitmap = artwork,
                cornerRadius = 20.dp,
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f)
            )

            Spacer(Modifier.height(28.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title ?: "",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.artist ?: "",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (songId != null) {
                    val isFavorite = songId in favoriteIds
                    IconButton(onClick = { viewModel.toggleFavorite(songId) }) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Favorite
                                          else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (isFavorite) "Retirer des favoris"
                                                 else "Ajouter aux favoris",
                            tint = if (isFavorite) accent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            SeekBar(
                mediaId = state.mediaId,
                durationMs = state.durationMs,
                isPlaying = state.isPlaying,
                accent = accent,
                currentPosition = viewModel::currentPosition,
                onSeek = viewModel::seekTo
            )

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = viewModel::toggleShuffle) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Lecture aléatoire",
                        tint = if (state.shuffleEnabled) accent
                               else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = viewModel::previous, modifier = Modifier.size(56.dp)) {
                    Icon(
                        Icons.Rounded.SkipPrevious,
                        contentDescription = "Précédent",
                        modifier = Modifier.size(36.dp)
                    )
                }
                FilledIconButton(
                    onClick = viewModel::togglePlayPause,
                    modifier = Modifier.size(72.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = accent,
                        contentColor = onAccent
                    )
                ) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Lecture",
                        modifier = Modifier.size(40.dp)
                    )
                }
                IconButton(onClick = viewModel::next, modifier = Modifier.size(56.dp)) {
                    Icon(
                        Icons.Rounded.SkipNext,
                        contentDescription = "Suivant",
                        modifier = Modifier.size(36.dp)
                    )
                }
                IconButton(onClick = viewModel::cycleRepeatMode) {
                    Icon(
                        imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne
                                      else Icons.Rounded.Repeat,
                        contentDescription = "Répéter",
                        tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) accent
                               else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun SeekBar(
    mediaId: String?,
    durationMs: Long,
    isPlaying: Boolean,
    accent: Color,
    currentPosition: () -> Long,
    onSeek: (Long) -> Unit
) {
    var position by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, mediaId) {
        position = currentPosition()
        while (isPlaying) {
            if (!dragging) position = currentPosition()
            delay(250)
        }
    }

    val shown = if (dragging) dragValue.toLong() else position

    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = shown.coerceIn(0L, maxOf(durationMs, 1L)).toFloat(),
            onValueChange = {
                dragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                val target = dragValue.toLong()
                onSeek(target)
                position = target
                dragging = false
            },
            valueRange = 0f..maxOf(durationMs, 1L).toFloat(),
            enabled = durationMs > 0,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent
            )
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(shown), style = MaterialTheme.typography.bodySmall)
            Text(formatTime(durationMs), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
```

## 11. Thème de l'app (optionnel) : `ui/theme/Theme.kt`

Si tu veux quitter le violet par défaut du modèle Android Studio, remplace les deux schémas de couleurs `DarkColorScheme` et `LightColorScheme` de ton `Theme.kt` par ceux-ci (ajoute l'import `androidx.compose.ui.graphics.Color` s'il manque) :

```kotlin
private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFFFB07A),
    onPrimary = Color(0xFF4A2200),
    secondary = Color(0xFFE4BEA6),
    tertiary = Color(0xFFB9CF8B),
    background = Color(0xFF16120F),
    surface = Color(0xFF16120F),
    surfaceVariant = Color(0xFF52443B),
    onSurfaceVariant = Color(0xFFD7C3B7)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF9A4A10),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF765845),
    tertiary = Color(0xFF52662B),
    background = Color(0xFFFFF8F5),
    surface = Color(0xFFFFF8F5),
    surfaceVariant = Color(0xFFF4DED2),
    onSurfaceVariant = Color(0xFF52443B)
)
```

Sur Android 12 et plus, l'app utilise la palette de ton fond d'écran (couleurs dynamiques du système) si `dynamicColor` est activé dans ce fichier : ces schémas servent alors surtout de repli, comme sur ton téléphone si sa version d'Android est plus ancienne.

---

## Test

1. **Run** (sans désinstaller). Les miniatures apparaissent dans la liste, d'abord un instant en icône de note, puis les pochettes.
2. Fais défiler vite la liste : pas de saccade, et les pochettes déjà vues reviennent instantanément (cache).
3. Lance un morceau : la pochette est dans le mini-player et dans la notification.
4. Ouvre l'écran de lecture : grande pochette, fond en dégradé de la couleur dominante, bouton lecture et barre dans cette couleur. Passe au morceau suivant : les couleurs se fondent en douceur vers celles du nouvel album.
5. Verrouille l'écran : la pochette est sur l'écran verrouillé.
6. Essaie un morceau sans pochette : icône de note et couleurs du thème.

## Si ça ne marche pas

- **Aucune pochette nulle part** : sur Android 8-9, seules les pochettes **intégrées au fichier** (tags ID3 ou FLAC) sont lues. Vérifie avec un morceau dont tu es sûr qu'il en a une. Sur Android 10 et plus, le système la trouve aussi dans un fichier `folder.jpg` ou `cover.jpg` du dossier.
- **Les icônes sont en rouge (`Unresolved reference`)** : la dépendance `material-icons-extended` n'est pas passée. Vérifie le Sync, et que le BOM Compose est bien déclaré.
- **Erreur dans `ArtworkBitmapLoader.kt`** : voir l'avertissement à l'étape 5.
- **Erreur de compilation Palette** : vérifie la ligne `implementation(libs.androidx.palette)` et le Sync.
- **Couleur étrange** : certaines pochettes très sombres ou presque grises donnent une couleur proche du fond. Le code retombe alors sur la couleur du thème, c'est voulu.
- **Autre erreur** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté.
