# Jalon 2 : jouer un morceau avec Media3

Résultat attendu : un clic sur un titre lance la lecture. La musique continue quand tu quittes l'app ou verrouilles l'écran, avec une notification de contrôle (play/pause, précédent, suivant), et un mini-player s'affiche en bas de la liste.

Architecture de ce jalon :

```
UI (LibraryScreen) → LibraryViewModel → PlayerConnection (MediaController)
                                              │  (IPC)
                                              ▼
                              MusicService (MediaLibraryService)
                                  └─ MediaLibrarySession + ExoPlayer
```

L'UI ne touche jamais à ExoPlayer directement : elle parle au `MediaController`, et c'est le service qui possède le lecteur. C'est ce qui permet à la musique de survivre à la fermeture de l'écran.

Rien de nouveau à ajouter dans Gradle : `media3-exoplayer` et `media3-session` sont déjà là depuis l'étape 4.

---

## 1. `AndroidManifest.xml`

Ajoute les permissions juste avant `<application>` (garde celles du jalon 1) :

```xml
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
<uses-permission android:name="android.permission.WAKE_LOCK" />
```

Et déclare le service **dans** la balise `<application>`, à côté de `<activity>` :

```xml
<service
    android:name=".player.MusicService"
    android:exported="true"
    android:foregroundServiceType="mediaPlayback">
    <intent-filter>
        <action android:name="androidx.media3.session.MediaLibraryService" />
        <action android:name="android.media.browse.MediaBrowserService" />
    </intent-filter>
</service>
```

---

## 2. `player/MusicService.kt`

```kotlin
package com.stevendevlife.musicplayer.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.stevendevlife.musicplayer.MainActivity

class MusicService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()

        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true       // pause automatique lors d'un appel
            )
            .setHandleAudioBecomingNoisy(true)       // pause si le casque est débranché
            .setWakeMode(C.WAKE_MODE_LOCAL)          // garde le CPU éveillé pendant la lecture
            .build()

        // Toucher la notification rouvre l'app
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
    }

    // Les contrôleurs (notre app, la notification, Bluetooth...) se connectent ici
    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        mediaSession

    // L'utilisateur ferme l'app depuis les récents : on s'arrête sauf si ça joue
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
```

Le callback est vide pour l'instant (`object : MediaLibrarySession.Callback {}`) : les comportements par défaut suffisent. On le remplira plus tard pour Android Auto et la reprise de lecture.

## 3. `player/MediaItemMapper.kt`

```kotlin
package com.stevendevlife.musicplayer.player

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.stevendevlife.musicplayer.data.local.SongEntity

fun SongEntity.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(id.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .build()
        )
        .build()
```

## 4. `player/PlayerConnection.kt`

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
    val isPlaying: Boolean = false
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
            publish(c)       // reprend l'état courant si la musique jouait déjà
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

    private fun publish(player: Player) {
        val item = player.currentMediaItem
        _state.value = PlayerUiState(
            mediaId = item?.mediaId,
            title = item?.mediaMetadata?.title?.toString(),
            artist = item?.mediaMetadata?.artist?.toString(),
            isPlaying = player.isPlaying
        )
    }
}
```

## 5. `MusicApp.kt` : ajoute la connexion

```kotlin
package com.stevendevlife.musicplayer

import android.app.Application
import androidx.room.Room
import com.stevendevlife.musicplayer.data.local.MusicDatabase
import com.stevendevlife.musicplayer.data.media.MediaStoreScanner
import com.stevendevlife.musicplayer.data.repository.SongRepository
import com.stevendevlife.musicplayer.player.PlayerConnection

class MusicApp : Application() {

    private val database by lazy {
        Room.databaseBuilder(this, MusicDatabase::class.java, "music.db").build()
    }

    val songRepository by lazy {
        SongRepository(database.songDao(), MediaStoreScanner(this))
    }

    val playerConnection by lazy { PlayerConnection(this) }
}
```

## 6. `MainActivity.kt` : connecter et déconnecter

Garde ton `onCreate` du jalon 1 et ajoute `onStart` / `onStop` :

```kotlin
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // ... identique au jalon 1 ...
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

## 7. `ui/library/LibraryViewModel.kt` (remplace le fichier)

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
import com.stevendevlife.musicplayer.player.PlayerConnection
import com.stevendevlife.musicplayer.player.toMediaItem
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LibraryViewModel(
    private val repository: SongRepository,
    private val player: PlayerConnection
) : ViewModel() {

    val songs = repository.songs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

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

    /**
     * Lance la lecture du morceau à [index] avec la liste affichée comme file d'attente.
     * La file est limitée à une fenêtre de 500 titres autour du morceau cliqué :
     * envoyer des milliers de MediaItem d'un coup au service peut dépasser la limite
     * de la communication inter-processus d'Android. On fera mieux plus tard en
     * laissant le service retrouver les titres lui-même dans Room.
     */
    fun play(index: Int) {
        val all = songs.value
        if (index !in all.indices) return
        val start = maxOf(0, index - 100)
        val end = minOf(all.size, start + 500)
        val window = all.subList(start, end).map { it.toMediaItem() }
        player.playQueue(window, index - start)
    }

    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.skipToNext()
    fun previous() = player.skipToPrevious()

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                LibraryViewModel(app.songRepository, app.playerConnection)
            }
        }
    }
}
```

## 8. `ui/library/LibraryScreen.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.ui.library

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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

@Composable
fun LibraryScreen(
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory)
) {
    val context = LocalContext.current
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }

    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    // Permission de notification (Android 13+ uniquement) : sans elle, la lecture
    // marche mais la notification de contrôle n'apparaît pas.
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

    Column(modifier = modifier.fillMaxSize()) {

        // Zone principale (la liste) : prend tout l'espace sauf le mini-player
        Column(modifier = Modifier.weight(1f)) {
            when {
                !hasPermission -> PermissionRequest(onRequest = { audioLauncher.launch(audioPermission) })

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
                            itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                                SongRow(
                                    song = song,
                                    isCurrent = song.id.toString() == playerState.mediaId,
                                    onClick = { viewModel.play(index) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Mini-player en bas, visible dès qu'un morceau est chargé
        if (playerState.mediaId != null) {
            MiniPlayer(
                state = playerState,
                onPrevious = viewModel::previous,
                onPlayPause = viewModel::togglePlayPause,
                onNext = viewModel::next
            )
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
private fun SongRow(song: SongEntity, isCurrent: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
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
}

@Composable
private fun MiniPlayer(
    state: PlayerUiState,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit
) {
    Surface(
        tonalElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
            // Boutons texte pour l'instant ; on mettra de vraies icônes au moment du design
            TextButton(onClick = onPrevious) { Text("Préc.") }
            TextButton(onClick = onPlayPause) { Text(if (state.isPlaying) "Pause" else "Lecture") }
            TextButton(onClick = onNext) { Text("Suiv.") }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
```

---

## Test

1. **Run** sur le téléphone.
2. Touche un morceau : la musique démarre, le titre passe en couleur et en gras, le mini-player apparaît.
3. Appuie sur Pause / Lecture, puis Suiv. et Préc.
4. Appuie sur le bouton Accueil : la musique continue et la **notification de contrôle** apparaît dans le panneau du haut.
5. Verrouille l'écran : les contrôles s'affichent sur l'écran verrouillé.
6. Ferme l'app depuis les applications récentes pendant la lecture : la musique doit continuer. Touche la notification pour rouvrir l'app, le mini-player doit retrouver le bon morceau.
7. Ferme l'app depuis les récents alors que la musique est en **pause** : le service s'arrête et la notification disparaît.

## Si ça ne marche pas

- **La musique s'arrête quand l'écran se verrouille (Huawei)** : les téléphones Huawei coupent agressivement les applications en arrière-plan. Va dans *Paramètres → Batterie → Lancement d'applications* (ou *Démarrage d'applications*), trouve MusicPlayer, désactive « Gérer automatiquement » et active les trois options (lancement automatique, lancement secondaire, exécution en arrière-plan).
- **Rien ne se passe au clic** : regarde Logcat avec le filtre `package:mine`. Si `controller` est nul, c'est que la connexion au service a échoué. Vérifie la déclaration `<service>` dans le manifeste (nom `.player.MusicService`).
- **Pas de notification sur Android 13+** : la permission de notification a été refusée. Active-la dans les paramètres de l'app.
- **Crash au clic** : copie-moi le bloc `FATAL EXCEPTION` de Logcat.
- **Import en rouge** : `Alt+Entrée` propose l'import correct.

Le code n'a pas été compilé de mon côté : si une signature d'API diffère dans ta version de Media3, envoie-moi le message d'erreur exact.
