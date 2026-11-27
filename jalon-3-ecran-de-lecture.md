# Jalon 3 : écran de lecture, seek, shuffle et repeat

Résultat attendu : un toucher sur le mini-player ouvre un écran de lecture avec une barre de progression (tu peux avancer et reculer dans le morceau), les boutons précédent / lecture / suivant, et deux options : lecture aléatoire et répétition (off, toute la file, un seul morceau). Le bouton Retour du téléphone ferme l'écran.

Ce jalon ne touche ni au manifeste ni à Gradle. Fichiers concernés :

| Fichier | Action |
|---|---|
| `player/PlayerConnection.kt` | remplacer |
| `ui/nowplaying/PlayerViewModel.kt` | créer |
| `ui/nowplaying/NowPlayingScreen.kt` | créer |
| `ui/library/LibraryScreen.kt` | 3 petites modifications |
| `MainActivity.kt` | remplacer le contenu de `setContent` |

---

## 1. `player/PlayerConnection.kt` (remplace le fichier)

Nouveautés : durée, shuffle et repeat dans l'état ; position courante, seek, bascule du shuffle, cycle du repeat.

```kotlin
package com.stevendevlife.musicplayer.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlayerUiState(
    val mediaId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val isPlaying: Boolean = false,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF
)

class PlayerConnection(private val context: Context) {

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            publish(player)
        }
    }

    /** À appeler depuis MainActivity.onStart() */
    fun connect() {
        if (controllerFuture != null) return
        val token = SessionToken(context, ComponentName(context, MusicService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener({
            val c = try {
                future.get()
            } catch (e: Exception) {
                controllerFuture = null
                return@addListener
            }
            controller = c
            c.addListener(listener)
            publish(c)
        }, ContextCompat.getMainExecutor(context))
    }

    /** À appeler depuis MainActivity.onStop(). Le service, lui, continue de jouer. */
    fun disconnect() {
        controller?.removeListener(listener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
    }

    fun playQueue(items: List<MediaItem>, startIndex: Int) {
        val c = controller ?: return
        c.setMediaItems(items, startIndex, C.TIME_UNSET)
        c.prepare()
        c.play()
    }

    fun togglePlayPause() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun skipToNext() { controller?.seekToNextMediaItem() }

    fun skipToPrevious() { controller?.seekToPreviousMediaItem() }

    // --- Nouveautés du jalon 3 ---

    /** Position actuelle dans le morceau, en millisecondes (l'UI l'interroge régulièrement). */
    fun currentPosition(): Long = controller?.currentPosition ?: 0L

    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs) }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
    }

    /** Off -> toute la file -> un seul morceau -> off */
    fun cycleRepeatMode() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    private fun publish(player: Player) {
        val item = player.currentMediaItem
        _state.value = PlayerUiState(
            mediaId = item?.mediaId,
            title = item?.mediaMetadata?.title?.toString(),
            artist = item?.mediaMetadata?.artist?.toString(),
            isPlaying = player.isPlaying,
            durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L,
            shuffleEnabled = player.shuffleModeEnabled,
            repeatMode = player.repeatMode
        )
    }
}
```

## 2. `ui/nowplaying/PlayerViewModel.kt` (nouveau, créer le package `nowplaying`)

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.player.PlayerConnection

class PlayerViewModel(private val player: PlayerConnection) : ViewModel() {

    val state = player.state

    fun currentPosition(): Long = player.currentPosition()
    fun seekTo(positionMs: Long) = player.seekTo(positionMs)
    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.skipToNext()
    fun previous() = player.skipToPrevious()
    fun toggleShuffle() = player.toggleShuffle()
    fun cycleRepeatMode() = player.cycleRepeatMode()

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                PlayerViewModel(app.playerConnection)
            }
        }
    }
}
```

## 3. `ui/nowplaying/NowPlayingScreen.kt` (nouveau)

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import kotlinx.coroutines.delay

@Composable
fun NowPlayingScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = viewModel(factory = PlayerViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Le bouton Retour du téléphone ferme l'écran de lecture
    BackHandler(onBack = onClose)

    // Surface opaque : l'écran recouvre complètement la liste en dessous
    Surface(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onClose) { Text("Retour") }
            }

            Spacer(Modifier.weight(1f))

            Text(
                text = state.title ?: "",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = state.artist ?: "",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp)
            )

            Spacer(Modifier.height(32.dp))

            SeekBar(
                mediaId = state.mediaId,
                durationMs = state.durationMs,
                isPlaying = state.isPlaying,
                currentPosition = viewModel::currentPosition,
                onSeek = viewModel::seekTo
            )

            Spacer(Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = viewModel::previous) { Text("Préc.") }
                Button(onClick = viewModel::togglePlayPause) {
                    Text(if (state.isPlaying) "Pause" else "Lecture")
                }
                TextButton(onClick = viewModel::next) { Text("Suiv.") }
            }

            Spacer(Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                FilterChip(
                    selected = state.shuffleEnabled,
                    onClick = viewModel::toggleShuffle,
                    label = { Text(if (state.shuffleEnabled) "Aléatoire : oui" else "Aléatoire : non") }
                )
                FilterChip(
                    selected = state.repeatMode != Player.REPEAT_MODE_OFF,
                    onClick = viewModel::cycleRepeatMode,
                    label = {
                        Text(
                            when (state.repeatMode) {
                                Player.REPEAT_MODE_ALL -> "Répéter : tout"
                                Player.REPEAT_MODE_ONE -> "Répéter : un titre"
                                else -> "Répéter : non"
                            }
                        )
                    }
                )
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
    currentPosition: () -> Long,
    onSeek: (Long) -> Unit
) {
    var position by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }

    // Le lecteur n'envoie pas d'événement à chaque seconde : on interroge la position
    // toutes les 250 ms, uniquement pendant la lecture et sans écraser un glissement en cours.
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
            enabled = durationMs > 0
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

## 4. `ui/library/LibraryScreen.kt` : 3 petites modifications

**a)** Ajoute un paramètre à la fonction `LibraryScreen` :

```kotlin
@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    onOpenNowPlaying: () -> Unit = {},          // <-- nouveau
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory)
) {
```

**b)** Dans l'appel à `MiniPlayer(...)` du même fichier, ajoute `onOpen` :

```kotlin
MiniPlayer(
    state = playerState,
    onOpen = onOpenNowPlaying,                  // <-- nouveau
    onPrevious = viewModel::previous,
    onPlayPause = viewModel::togglePlayPause,
    onNext = viewModel::next
)
```

**c)** Dans la fonction `MiniPlayer`, ajoute le paramètre `onOpen` et rends la zone du titre cliquable :

```kotlin
@Composable
private fun MiniPlayer(
    state: PlayerUiState,
    onOpen: () -> Unit,                         // <-- nouveau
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
                    .clickable(onClick = onOpen)    // <-- nouveau
            ) {
                // ... le reste est inchangé (Text du titre et de l'artiste)
```

L'import `androidx.compose.foundation.clickable` est déjà présent dans ce fichier depuis le jalon 2.

## 5. `MainActivity.kt` : remplace le contenu de `setContent`

Le principe : la liste reste affichée en permanence (donc ne se re-scanne pas), et l'écran de lecture se pose par-dessus quand `showNowPlaying` est vrai.

```kotlin
package com.stevendevlife.musicplayer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.stevendevlife.musicplayer.ui.library.LibraryScreen
import com.stevendevlife.musicplayer.ui.nowplaying.NowPlayingScreen
import com.stevendevlife.musicplayer.ui.theme.MusicPlayerTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MusicPlayerTheme {
                var showNowPlaying by rememberSaveable { mutableStateOf(false) }

                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Box(modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                    ) {
                        LibraryScreen(onOpenNowPlaying = { showNowPlaying = true })

                        if (showNowPlaying) {
                            NowPlayingScreen(onClose = { showNowPlaying = false })
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as MusicApp).playerConnection.connect()
    }

    override fun onStop() {
        (application as MusicApp).playerConnection.disconnect()
        super.onStop()
    }
}
```

---

## Test

1. **Run**, lance un morceau, puis touche le titre dans le mini-player : l'écran de lecture s'ouvre.
2. La barre avance toute seule. Glisse-la : le morceau saute à l'endroit voulu, y compris en pause.
3. **Aléatoire** : appuie sur la puce, puis sur Suiv. : l'ordre ne suit plus la liste.
4. **Répéter** : touche la puce trois fois pour parcourir « non », « tout » et « un titre ». Pour tester « un titre », glisse la barre presque à la fin : le morceau doit recommencer au lieu de passer au suivant.
5. Bouton Retour du téléphone : tu reviens à la liste, sans nouveau scan.
6. Les contrôles de la notification et de l'écran verrouillé restent synchronisés avec l'écran de lecture (la barre de la notification bouge aussi quand tu fais un seek).

## Limites connues (volontaires)

- Le shuffle mélange la **fenêtre de 500 titres** envoyée au service, pas toute ta bibliothèque. Ça sera corrigé quand le service retrouvera lui-même les titres dans Room.
- Les boutons sont en texte : de vraies icônes arriveront avec le design.
- Pas de pochette : elle demande un chargement d'image par morceau (via `loadThumbnail`), prévu à une étape suivante.

## Si ça ne marche pas

- **`Unresolved reference` sur `mutableLongStateOf` ou `mutableFloatStateOf`** : ta version de Compose est ancienne. Remplace-les par `mutableStateOf(0L)` et `mutableStateOf(0f)`.
- **La barre reste à zéro** : vérifie que `LaunchedEffect(isPlaying, mediaId)` est bien présent et que `currentPosition` est passé depuis le ViewModel.
- **La durée reste à 0:00** : elle apparaît quelques instants après le début de la lecture. Si elle ne vient jamais, copie-moi les erreurs de Logcat avec le filtre `package:mine`.
- **Autre erreur de compilation** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté.
