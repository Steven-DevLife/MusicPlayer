# Jalon 15 : égaliseur et minuteur de sommeil

## L'égaliseur

Un écran **Égaliseur** (accessible depuis Réglages et depuis le menu ⋮ de l'écran de lecture) :
- un interrupteur pour l'activer ou le couper ;
- des **préréglages** (Normal, Classique, Dance, Plat, Folk, Métal, Hip-hop, Jazz, Pop, Rock : la liste exacte dépend de ton téléphone) ;
- une **barre par bande de fréquence** (5 bandes sur la plupart des téléphones), à régler à la main : le préréglage passe alors à « Personnalisé » ;
- un réglage de **renforcement des basses** (si ton téléphone le gère) ;
- un bouton **Réinitialiser**.

Les réglages sont **mémorisés** et réappliqués à chaque lancement de la lecture. L'égaliseur s'applique à toute la sortie audio de l'app, enceinte, casque filaire ou Bluetooth.

Comment c'est branché : l'égaliseur d'Android (`android.media.audiofx`) s'attache à la **session audio du lecteur** dans le service de lecture, donc il marche aussi écran éteint. Sur certains téléphones l'effet n'est pas disponible : l'écran l'indique au lieu de planter.

## Le minuteur de sommeil

Une pastille **Minuteur** dans l'écran de lecture, à côté de Paroles et File d'attente :
- durées proposées : 5, 10, 15, 30, 45, 60 et 90 minutes, ou **Fin du morceau** ;
- quand un minuteur tourne, la pastille affiche le **temps restant** (« 42 min », puis « 0:45 ») ou « Fin du morceau » ;
- pour les durées : un **fondu sonore** sur les 10 dernières secondes, puis la musique se met en pause ;
- « Fin du morceau » : la lecture s'arrête à la fin du morceau en cours ;
- « Annuler le minuteur » le coupe à tout moment ; le volume est alors rétabli.

Le minuteur est géré par le **service de lecture** : il fonctionne écran éteint et même si tu fermes l'app.

Pas de changement de base de données : **pas de migration, pas de désinstallation**.

Fichiers concernés :

| Fichier | Action |
|---|---|
| `player/SleepTimer.kt` | créer |
| `player/AudioEffectsManager.kt` | créer |
| `MusicApp.kt` | remplacer |
| `player/MusicService.kt` | 4 modifications |
| `ui/equalizer/EqualizerViewModel.kt` | créer (nouveau package `equalizer`) |
| `ui/equalizer/EqualizerScreen.kt` | créer |
| `ui/nowplaying/PlayerViewModel.kt` | remplacer |
| `ui/nowplaying/SleepTimerDialog.kt` | créer |
| `ui/nowplaying/NowPlayingScreen.kt` | remplacer |
| `ui/settings/SettingsScreen.kt` | 2 modifications |
| `ui/app/Destination.kt` | 1 route |
| `ui/app/MusicPlayerApp.kt` | 4 modifications |

---

## 1. `player/SleepTimer.kt`

L'état du minuteur, partagé entre l'interface (qui le règle) et le service (qui l'exécute). Les deux vivent dans le même processus.

```kotlin
package com.stevendevlife.musicplayer.player

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface SleepTimerState {
    data object Idle : SleepTimerState
    /** Arrêt à [endsAt] (horloge SystemClock.elapsedRealtime, millisecondes). */
    data class Timed(val endsAt: Long) : SleepTimerState
    data object EndOfTrack : SleepTimerState
}

class SleepTimer {

    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Idle)
    val state: StateFlow<SleepTimerState> = _state.asStateFlow()

    fun startMinutes(minutes: Int) {
        _state.value = SleepTimerState.Timed(SystemClock.elapsedRealtime() + minutes * 60_000L)
    }

    fun startEndOfTrack() {
        _state.value = SleepTimerState.EndOfTrack
    }

    fun cancel() {
        _state.value = SleepTimerState.Idle
    }
}
```

## 2. `player/AudioEffectsManager.kt`

```kotlin
package com.stevendevlife.musicplayer.player

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Ce que l'appareil sait faire. */
data class EqualizerInfo(
    val centerFreqsHz: List<Int>,
    val minLevelMb: Int,                // niveaux en millibels (100 mB = 1 dB)
    val maxLevelMb: Int,
    val presets: List<String>,
    val bassBoostSupported: Boolean
) {
    val bandCount: Int get() = centerFreqsHz.size
}

data class EffectsState(
    val info: EqualizerInfo? = null,    // null : égaliseur indisponible (ou lecteur pas encore prêt)
    val enabled: Boolean = false,
    val preset: Int = -1,               // -1 : réglage personnalisé
    val bandLevels: List<Int> = emptyList(),
    val bassStrength: Int = 0           // 0..1000
)

/**
 * Égaliseur et renforcement des basses, attachés à la session audio du lecteur.
 * Le service appelle [attach] ; l'interface modifie les réglages. Tout est mémorisé.
 */
class AudioEffectsManager(context: Context) {

    private val prefs = context.getSharedPreferences("audio_effects", Context.MODE_PRIVATE)

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var info: EqualizerInfo? = null

    private var enabled = prefs.getBoolean(KEY_ENABLED, false)
    private var preset = prefs.getInt(KEY_PRESET, -1)
    private var savedBands = prefs.getString(KEY_BANDS, "").orEmpty()
        .split(',').mapNotNull { it.toIntOrNull() }
    private var bass = prefs.getInt(KEY_BASS, 0)

    private val _state = MutableStateFlow(EffectsState(enabled = enabled, bassStrength = bass))
    val state: StateFlow<EffectsState> = _state.asStateFlow()

    /** Appelé par le service avec l'identifiant de session audio du lecteur. */
    fun attach(audioSessionId: Int) {
        release()
        if (audioSessionId <= 0) return

        var bassSupported = false
        try {
            val eq = Equalizer(0, audioSessionId)
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val min = range[0].toInt()
            val max = range[1].toInt()
            val presets = List(eq.numberOfPresets.toInt()) { eq.getPresetName(it.toShort()) }

            if (preset in presets.indices) {
                eq.usePreset(preset.toShort())
            } else if (savedBands.size == bands) {
                savedBands.forEachIndexed { index, level ->
                    eq.setBandLevel(index.toShort(), level.coerceIn(min, max).toShort())
                }
            }
            eq.setEnabled(enabled)
            equalizer = eq

            // Le renforcement des basses n'existe pas sur tous les téléphones
            try {
                val boost = BassBoost(0, audioSessionId)
                if (boost.strengthSupported) {
                    boost.setStrength(bass.toShort())
                    boost.setEnabled(enabled && bass > 0)
                    bassBoost = boost
                    bassSupported = true
                } else {
                    boost.release()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Renforcement des basses indisponible", e)
            }

            info = EqualizerInfo(
                centerFreqsHz = List(bands) { eq.getCenterFreq(it.toShort()) / 1000 },
                minLevelMb = min,
                maxLevelMb = max,
                presets = presets,
                bassBoostSupported = bassSupported
            )
        } catch (e: Exception) {
            Log.w(TAG, "Égaliseur indisponible", e)
            equalizer = null
            info = null
        }
        publish()
    }

    fun release() {
        try { equalizer?.release() } catch (e: Exception) { /* déjà libéré */ }
        try { bassBoost?.release() } catch (e: Exception) { /* déjà libéré */ }
        equalizer = null
        bassBoost = null
        info = null
        publish()
    }

    // --- Réglages de l'utilisateur ---

    fun setEnabled(on: Boolean) {
        enabled = on
        equalizer?.setEnabled(on)
        bassBoost?.setEnabled(on && bass > 0)
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        publish()
    }

    fun selectPreset(index: Int) {
        val eq = equalizer ?: return
        if (index !in (info?.presets?.indices ?: return)) return
        preset = index
        eq.usePreset(index.toShort())
        saveBands(readBands(eq))
        prefs.edit().putInt(KEY_PRESET, index).apply()
        publish()
    }

    /** Modification d'une bande pendant le glissement : appliquée tout de suite, mémorisée par [commit]. */
    fun setBandLevel(band: Int, levelMb: Int) {
        val eq = equalizer ?: return
        val range = info ?: return
        preset = -1
        eq.setBandLevel(band.toShort(), levelMb.coerceIn(range.minLevelMb, range.maxLevelMb).toShort())
        publish()
    }

    /** À appeler quand l'utilisateur lâche une barre : mémorise les réglages. */
    fun commit() {
        val eq = equalizer ?: return
        saveBands(readBands(eq))
        prefs.edit().putInt(KEY_PRESET, preset).apply()
    }

    fun setBass(strength: Int) {
        bass = strength.coerceIn(0, 1000)
        bassBoost?.apply {
            setStrength(bass.toShort())
            setEnabled(enabled && bass > 0)
        }
        prefs.edit().putInt(KEY_BASS, bass).apply()
        publish()
    }

    fun reset() {
        val eq = equalizer
        if (eq != null) {
            repeat(info?.bandCount ?: 0) { eq.setBandLevel(it.toShort(), 0) }
            saveBands(readBands(eq))
        }
        preset = -1
        prefs.edit().putInt(KEY_PRESET, -1).apply()
        setBass(0)
    }

    // ------------------------------------------------------------------

    private fun readBands(eq: Equalizer): List<Int> =
        List(eq.numberOfBands.toInt()) { eq.getBandLevel(it.toShort()).toInt() }

    private fun saveBands(levels: List<Int>) {
        savedBands = levels
        prefs.edit().putString(KEY_BANDS, levels.joinToString(",")).apply()
    }

    private fun publish() {
        val eq = equalizer
        val details = info
        _state.value = if (eq != null && details != null) {
            try {
                EffectsState(
                    info = details,
                    enabled = enabled,
                    preset = preset,
                    bandLevels = readBands(eq),
                    bassStrength = bass
                )
            } catch (e: Exception) {
                EffectsState(enabled = enabled, bassStrength = bass)
            }
        } else {
            EffectsState(enabled = enabled, bassStrength = bass)
        }
    }

    private companion object {
        const val TAG = "AudioEffects"
        const val KEY_ENABLED = "enabled"
        const val KEY_PRESET = "preset"
        const val KEY_BANDS = "bands"
        const val KEY_BASS = "bass"
    }
}
```

## 3. `MusicApp.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer

import android.app.Application
import androidx.room.Room
import com.stevendevlife.musicplayer.data.AppPreferences
import com.stevendevlife.musicplayer.data.local.MIGRATION_1_2
import com.stevendevlife.musicplayer.data.local.MIGRATION_2_3
import com.stevendevlife.musicplayer.data.local.MIGRATION_3_4
import com.stevendevlife.musicplayer.data.local.MusicDatabase
import com.stevendevlife.musicplayer.data.media.MediaStoreScanner
import com.stevendevlife.musicplayer.data.repository.HistoryRepository
import com.stevendevlife.musicplayer.data.repository.LyricsRepository
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.data.repository.QueueStore
import com.stevendevlife.musicplayer.data.repository.SongRepository
import com.stevendevlife.musicplayer.player.AudioEffectsManager
import com.stevendevlife.musicplayer.player.PlayerConnection
import com.stevendevlife.musicplayer.player.SleepTimer

class MusicApp : Application() {

    private val database by lazy {
        Room.databaseBuilder(this, MusicDatabase::class.java, "music.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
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

    val lyricsRepository by lazy {
        LyricsRepository(database.lyricsDao(), database.songDao(), appPreferences, this)
    }

    val queueStore by lazy { QueueStore(database.queueDao(), this) }

    val playerConnection by lazy { PlayerConnection(this) }

    // Partagés entre l'interface et le service de lecture (même processus)
    val sleepTimer by lazy { SleepTimer() }
    val audioEffects by lazy { AudioEffectsManager(this) }
}
```

## 4. `player/MusicService.kt` : 4 modifications

**a)** Ajoute ces imports :

```kotlin
import android.os.SystemClock
```

**b)** À côté des autres propriétés (`queueStore`, `historyRepository`...), ajoute :

```kotlin
    private val sleepTimer by lazy { (application as MusicApp).sleepTimer }
    private val audioEffects by lazy { (application as MusicApp).audioEffects }

    private var sleepJob: Job? = null
```

**c)** Dans l'objet `persistListener`, ajoute ces deux méthodes :

```kotlin
        // L'égaliseur doit suivre la session audio du lecteur si elle change
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            audioEffects.attach(audioSessionId)
        }

        // « Fin du morceau » : le lecteur s'est mis en pause à la fin du morceau, le minuteur est terminé
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady &&
                reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                sleepTimer.state.value is SleepTimerState.EndOfTrack
            ) {
                sleepTimer.cancel()
            }
        }
```

Et dans `onCreate()`, juste après `player.addListener(persistListener)`, ajoute :

```kotlin
        // Égaliseur attaché à la session audio du lecteur
        audioEffects.attach(player.audioSessionId)

        // Minuteur de sommeil : le service exécute ce que l'interface demande
        mainScope.launch { sleepTimer.state.collect { applySleepTimer(it) } }
```

**d)** Ajoute cette fonction dans la classe (par exemple à côté de `saveProgress()`), la constante dans le `companion object`, et deux lignes dans `onDestroy()` :

```kotlin
    /** Applique l'état du minuteur : fondu puis pause pour une durée, pause en fin de morceau sinon. */
    private fun applySleepTimer(state: SleepTimerState) {
        sleepJob?.cancel()
        player.volume = 1f                                           // annule un éventuel fondu
        player.pauseAtEndOfMediaItems = state is SleepTimerState.EndOfTrack
        if (state !is SleepTimerState.Timed) return

        sleepJob = mainScope.launch {
            val remaining = state.endsAt - SystemClock.elapsedRealtime()
            if (remaining > FADE_MS) delay(remaining - FADE_MS)

            // Fondu progressif sur les dernières secondes
            while (true) {
                val left = state.endsAt - SystemClock.elapsedRealtime()
                if (left <= 0L) break
                player.volume = (left.toFloat() / FADE_MS).coerceIn(0f, 1f)
                delay(200)
            }
            player.pause()
            sleepTimer.cancel()                                      // revient à « Idle » et rétablit le volume
        }
    }
```

```kotlin
    private companion object {
        const val TAG = "MusicService"
        const val HISTORY_AFTER_MS = 10_000L
        const val FADE_MS = 10_000L                                  // <-- nouveau
    }
```

Dans `onDestroy()`, avant `player.release()`, ajoute :

```kotlin
        sleepTimer.cancel()
        audioEffects.release()
```

## 5. `ui/equalizer/EqualizerViewModel.kt` (nouveau package `equalizer`)

```kotlin
package com.stevendevlife.musicplayer.ui.equalizer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.player.AudioEffectsManager

class EqualizerViewModel(private val effects: AudioEffectsManager) : ViewModel() {

    val state = effects.state

    fun setEnabled(on: Boolean) = effects.setEnabled(on)
    fun selectPreset(index: Int) = effects.selectPreset(index)
    fun setBandLevel(band: Int, levelMb: Int) = effects.setBandLevel(band, levelMb)
    fun commit() = effects.commit()
    fun setBass(strength: Int) = effects.setBass(strength)
    fun reset() = effects.reset()

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                EqualizerViewModel(app.audioEffects)
            }
        }
    }
}
```

## 6. `ui/equalizer/EqualizerScreen.kt`

```kotlin
package com.stevendevlife.musicplayer.ui.equalizer

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EqualizerViewModel = viewModel(factory = EqualizerViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val info = state.info

    Column(modifier = modifier.fillMaxSize()) {
        // Barre du haut
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text("Égaliseur", style = MaterialTheme.typography.titleLarge)
        }

        if (info == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "L'égaliseur n'est pas disponible sur cet appareil, ou le lecteur n'est pas encore prêt. " +
                            "Lance un morceau puis reviens ici.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            return@Column
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            // Interrupteur
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Activer l'égaliseur",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = state.enabled, onCheckedChange = viewModel::setEnabled)
            }

            // Préréglages
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PresetChip(
                    label = "Personnalisé",
                    selected = state.preset == -1,
                    enabled = state.enabled,
                    onClick = {}
                )
                info.presets.forEachIndexed { index, name ->
                    PresetChip(
                        label = presetLabel(name),
                        selected = state.preset == index,
                        enabled = state.enabled,
                        onClick = { viewModel.selectPreset(index) }
                    )
                }
            }

            // Bandes de fréquences
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                info.centerFreqsHz.forEachIndexed { band, hz ->
                    val level = state.bandLevels.getOrElse(band) { 0 }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = frequencyLabel(hz),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.width(64.dp)
                        )
                        Slider(
                            value = level.toFloat(),
                            onValueChange = { viewModel.setBandLevel(band, it.roundToInt()) },
                            onValueChangeFinished = viewModel::commit,
                            valueRange = info.minLevelMb.toFloat()..info.maxLevelMb.toFloat(),
                            enabled = state.enabled,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = decibels(level),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(56.dp)
                        )
                    }
                }
            }

            // Renforcement des basses
            if (info.bassBoostSupported) {
                Text(
                    text = "Renforcement des basses",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Slider(
                        value = state.bassStrength.toFloat(),
                        onValueChange = { viewModel.setBass(it.roundToInt()) },
                        valueRange = 0f..1000f,
                        enabled = state.enabled,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${state.bassStrength / 10} %",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(56.dp)
                    )
                }
            }

            Spacer(Modifier.padding(top = 8.dp))
            TextButton(
                onClick = viewModel::reset,
                enabled = state.enabled,
                modifier = Modifier.padding(horizontal = 12.dp)
            ) { Text("Réinitialiser") }
        }
    }
}

@Composable
private fun PresetChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHighest
            )
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                selected -> MaterialTheme.colorScheme.onPrimary
                else -> MaterialTheme.colorScheme.onSurface
            }
        )
    }
}

/** Noms des préréglages d'Android, traduits quand on les connaît. */
private fun presetLabel(name: String): String = when (name.lowercase()) {
    "normal" -> "Normal"
    "classical" -> "Classique"
    "dance" -> "Dance"
    "flat" -> "Plat"
    "folk" -> "Folk"
    "heavy metal" -> "Métal"
    "hip hop" -> "Hip-hop"
    "jazz" -> "Jazz"
    "pop" -> "Pop"
    "rock" -> "Rock"
    "latin" -> "Latino"
    else -> name
}

private fun frequencyLabel(hz: Int): String =
    if (hz >= 1000) {
        val khz = hz / 1000f
        if (khz == khz.roundToInt().toFloat()) "${khz.roundToInt()} kHz" else "%.1f kHz".format(khz)
    } else {
        "$hz Hz"
    }

private fun decibels(levelMb: Int): String {
    val db = (levelMb / 100f).roundToInt()
    return if (db > 0) "+$db dB" else "$db dB"
}
```

## 7. `ui/nowplaying/PlayerViewModel.kt` (remplace le fichier)

Ajout : le minuteur de sommeil.

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.data.local.LyricsEntity
import com.stevendevlife.musicplayer.data.repository.DiscoverStatus
import com.stevendevlife.musicplayer.data.repository.LyricsRepository
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.player.PlayerConnection
import com.stevendevlife.musicplayer.player.QueueEntry
import com.stevendevlife.musicplayer.player.SleepTimer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val player: PlayerConnection,
    private val playlistRepository: PlaylistRepository,
    private val lyricsRepository: LyricsRepository,
    private val sleepTimer: SleepTimer
) : ViewModel() {

    val state = player.state
    val queueVersion = player.queueVersion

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

    // --- File d'attente ---
    fun readQueue(): List<QueueEntry> = player.readQueue()
    fun moveQueueItem(from: Int, to: Int) = player.moveQueueItem(from, to)
    fun removeQueueItem(index: Int) = player.removeQueueItem(index)
    fun playQueueItem(index: Int) = player.playQueueItem(index)

    // --- Minuteur de sommeil ---
    val sleepState = sleepTimer.state
    fun startSleepTimer(minutes: Int) = sleepTimer.startMinutes(minutes)
    fun startSleepTimerEndOfTrack() = sleepTimer.startEndOfTrack()
    fun cancelSleepTimer() = sleepTimer.cancel()

    // --- Paroles ---

    /** Une recherche de paroles est en cours (locale ou en ligne). */
    var lyricsSearching by mutableStateOf(false)
        private set

    /** La dernière recherche en ligne a échoué faute de connexion. */
    var lyricsOffline by mutableStateOf(false)
        private set

    fun lyricsFlow(songId: Long): Flow<LyricsEntity?> = lyricsRepository.observe(songId)

    /** @param online demande explicite de l'utilisateur (bouton « Chercher en ligne ») */
    fun loadLyrics(songId: Long, force: Boolean = false, online: Boolean = false) {
        viewModelScope.launch {
            lyricsSearching = true
            lyricsOffline = false
            try {
                lyricsOffline = lyricsRepository.discover(songId, force, online) == DiscoverStatus.Offline
            } finally {
                lyricsSearching = false
            }
        }
    }

    fun importLyrics(songId: Long, uri: Uri) {
        viewModelScope.launch { lyricsRepository.importFromUri(songId, uri) }
    }

    fun saveLyrics(songId: Long, text: String) {
        viewModelScope.launch { lyricsRepository.saveManual(songId, text) }
    }

    fun clearLyrics(songId: Long) {
        viewModelScope.launch { lyricsRepository.clear(songId) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                PlayerViewModel(
                    app.playerConnection,
                    app.playlistRepository,
                    app.lyricsRepository,
                    app.sleepTimer
                )
            }
        }
    }
}
```

## 8. `ui/nowplaying/SleepTimerDialog.kt`

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stevendevlife.musicplayer.player.SleepTimerState
import kotlinx.coroutines.delay

private val durations = listOf(5, 10, 15, 30, 45, 60, 90)

@Composable
fun SleepTimerDialog(
    state: SleepTimerState,
    onMinutes: (Int) -> Unit,
    onEndOfTrack: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Minuteur de sommeil") },
        text = {
            Column {
                durations.forEach { minutes ->
                    OptionRow(label = if (minutes == 60) "1 heure" else if (minutes == 90) "1 h 30" else "$minutes minutes") {
                        onMinutes(minutes)
                    }
                }
                OptionRow(label = "À la fin du morceau", onClick = onEndOfTrack)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
        dismissButton = if (state !is SleepTimerState.Idle) {
            { TextButton(onClick = onCancel) { Text("Annuler le minuteur") } }
        } else null
    )
}

@Composable
private fun OptionRow(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
            .alignByBaselineSafe()
    )
}

// Petit utilitaire pour garder un texte centré verticalement dans sa ligne
private fun Modifier.alignByBaselineSafe(): Modifier = this

/** Texte affiché sur la pastille : temps restant, « Fin du morceau », ou null s'il n'y a pas de minuteur. */
@Composable
fun rememberSleepLabel(state: SleepTimerState): String? {
    val label by produceState<String?>(initialValue = null, state) {
        when (state) {
            SleepTimerState.Idle -> value = null
            SleepTimerState.EndOfTrack -> value = "Fin du morceau"
            is SleepTimerState.Timed -> while (true) {
                val remaining = state.endsAt - SystemClock.elapsedRealtime()
                if (remaining <= 0L) {
                    value = null
                    break
                }
                value = formatRemaining(remaining)
                delay(1_000)
            }
        }
    }
    return label
}

private fun formatRemaining(remainingMs: Long): String {
    val seconds = (remainingMs + 999) / 1000
    return if (seconds >= 60) "${(seconds + 59) / 60} min" else "0:%02d".format(seconds)
}
```

(La fonction `alignByBaselineSafe` ne fait rien : tu peux supprimer cette ligne dans `OptionRow` et la fonction, elles sont inutiles.)

## 9. `ui/nowplaying/NowPlayingScreen.kt` (remplace le fichier)

Nouveautés : pastille **Minuteur**, entrée **Égaliseur** dans le menu ⋮, et les trois pastilles passent à la ligne quand l'écran est étroit.

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.Player
import com.stevendevlife.musicplayer.player.PlayerUiState
import com.stevendevlife.musicplayer.ui.components.ArtworkImage
import com.stevendevlife.musicplayer.ui.components.rememberAccentColor
import com.stevendevlife.musicplayer.ui.components.rememberArtwork
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun NowPlayingScreen(
    onClose: () -> Unit,
    onAddToPlaylist: (songId: Long) -> Unit,
    onOpenAlbum: (albumId: Long) -> Unit,
    onOpenArtist: (artistName: String) -> Unit,
    onOpenEqualizer: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = viewModel(factory = PlayerViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val sleepState by viewModel.sleepState.collectAsStateWithLifecycle()
    val sleepLabel = rememberSleepLabel(sleepState)

    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showLyrics by rememberSaveable { mutableStateOf(false) }
    var showSleepTimer by rememberSaveable { mutableStateOf(false) }

    BackHandler(onBack = onClose)

    // --- Couleurs dérivées de la pochette ---
    val songId = state.mediaId?.toLongOrNull()
    val artwork = rememberArtwork(songId, state.albumId, sizePx = 600)

    val surface = MaterialTheme.colorScheme.surface
    val fallback = MaterialTheme.colorScheme.primary
    val extracted = rememberAccentColor(artwork, fallback)
    val target = if (abs(extracted.luminance() - surface.luminance()) > 0.15f) extracted else fallback
    val accent by animateColorAsState(target, tween(600), label = "accent")
    val gradientTop = accent.copy(alpha = 0.45f).compositeOver(surface)
    val onAccent = if (accent.luminance() > 0.5f) Color.Black else Color.White

    val body = PlayerBody(
        state = state,
        accent = accent,
        onAccent = onAccent,
        isFavorite = songId != null && songId in favoriteIds,
        onToggleFavorite = { songId?.let(viewModel::toggleFavorite) },
        onPrevious = viewModel::previous,
        onPlayPause = viewModel::togglePlayPause,
        onNext = viewModel::next,
        onShuffle = viewModel::toggleShuffle,
        onRepeat = viewModel::cycleRepeatMode,
        onSeek = viewModel::seekTo,
        currentPosition = viewModel::currentPosition,
        lyricsActive = showLyrics,
        onToggleLyrics = { showLyrics = !showLyrics },
        onOpenQueue = { showQueue = true },
        sleepLabel = sleepLabel,
        onOpenSleepTimer = { showSleepTimer = true }
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(gradientTop, surface)))
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val landscape = maxWidth > maxHeight

            if (landscape) {
                // Paysage / tablette en paysage : pochette (ou paroles) à gauche, commandes à droite
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(start = 24.dp, top = 8.dp, bottom = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val side = minOf(maxHeight - 16.dp, maxWidth * 0.42f, 400.dp)
                        CoverOrLyrics(
                            showLyrics = showLyrics,
                            artwork = artwork,
                            songId = songId,
                            isPlaying = state.isPlaying,
                            accent = accent,
                            viewModel = viewModel,
                            coverModifier = Modifier.size(side),
                            lyricsModifier = Modifier.size(side)
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        PlayerTopBar(
                            state = state,
                            onClose = onClose,
                            onAddToPlaylist = onAddToPlaylist,
                            onOpenAlbum = onOpenAlbum,
                            onOpenArtist = onOpenArtist,
                            onOpenEqualizer = onOpenEqualizer
                        )
                        BodyScroller(modifier = Modifier.weight(1f)) { PlayerBodyContent(body) }
                    }
                }
            } else {
                // Portrait
                Column(modifier = Modifier.fillMaxSize()) {
                    PlayerTopBar(
                        state = state,
                        onClose = onClose,
                        onAddToPlaylist = onAddToPlaylist,
                        onOpenAlbum = onOpenAlbum,
                        onOpenArtist = onOpenArtist,
                        onOpenEqualizer = onOpenEqualizer
                    )
                    BoxWithConstraints(modifier = Modifier.weight(1f)) {
                        val artSize = minOf(maxWidth - 48.dp, maxHeight * 0.42f, 420.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .heightIn(min = maxHeight),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CoverOrLyrics(
                                showLyrics = showLyrics,
                                artwork = artwork,
                                songId = songId,
                                isPlaying = state.isPlaying,
                                accent = accent,
                                viewModel = viewModel,
                                coverModifier = Modifier.size(artSize),
                                // Les paroles gardent la même hauteur que la pochette, mais toute la largeur
                                lyricsModifier = Modifier
                                    .width(maxWidth - 48.dp)
                                    .height(artSize)
                            )
                            Spacer(Modifier.height(24.dp))
                            PlayerBodyContent(body)
                        }
                    }
                }
            }
        }
    }

    if (showQueue) {
        QueueSheet(
            viewModel = viewModel,
            currentMediaId = state.mediaId,
            shuffleEnabled = state.shuffleEnabled,
            onDismiss = { showQueue = false }
        )
    }

    if (showSleepTimer) {
        SleepTimerDialog(
            state = sleepState,
            onMinutes = {
                viewModel.startSleepTimer(it)
                showSleepTimer = false
            },
            onEndOfTrack = {
                viewModel.startSleepTimerEndOfTrack()
                showSleepTimer = false
            },
            onCancel = {
                viewModel.cancelSleepTimer()
                showSleepTimer = false
            },
            onDismiss = { showSleepTimer = false }
        )
    }
}

@Composable
private fun CoverOrLyrics(
    showLyrics: Boolean,
    artwork: Bitmap?,
    songId: Long?,
    isPlaying: Boolean,
    accent: Color,
    viewModel: PlayerViewModel,
    coverModifier: Modifier,
    lyricsModifier: Modifier
) {
    if (showLyrics) {
        LyricsPanel(
            songId = songId,
            isPlaying = isPlaying,
            accent = accent,
            viewModel = viewModel,
            modifier = lyricsModifier
        )
    } else {
        ArtworkImage(bitmap = artwork, cornerRadius = 20.dp, modifier = coverModifier)
    }
}

/** Zone défilante centrée verticalement (le contenu défile si l'écran est trop petit). */
@Composable
private fun BodyScroller(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    BoxWithConstraints(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight),
            verticalArrangement = Arrangement.Center
        ) {
            content()
        }
    }
}

// ---------------------------------------------------------------------------
// Barre du haut
// ---------------------------------------------------------------------------

@Composable
private fun PlayerTopBar(
    state: PlayerUiState,
    onClose: () -> Unit,
    onAddToPlaylist: (Long) -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenEqualizer: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val songId = state.mediaId?.toLongOrNull()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Réduire")
        }
        Text(
            text = "EN LECTURE",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Plus d'options")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                if (songId != null) {
                    DropdownMenuItem(
                        text = { Text("Ajouter à une playlist") },
                        onClick = {
                            menuOpen = false
                            onAddToPlaylist(songId)
                        }
                    )
                }
                if (state.albumId > 0) {
                    DropdownMenuItem(
                        text = { Text("Voir l'album") },
                        onClick = {
                            menuOpen = false
                            onOpenAlbum(state.albumId)
                        }
                    )
                }
                if (!state.artist.isNullOrBlank()) {
                    DropdownMenuItem(
                        text = { Text("Voir l'artiste") },
                        onClick = {
                            menuOpen = false
                            onOpenArtist(state.artist)
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Égaliseur") },
                    onClick = {
                        menuOpen = false
                        onOpenEqualizer()
                    }
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Titre, progression, commandes
// ---------------------------------------------------------------------------

private class PlayerBody(
    val state: PlayerUiState,
    val accent: Color,
    val onAccent: Color,
    val isFavorite: Boolean,
    val onToggleFavorite: () -> Unit,
    val onPrevious: () -> Unit,
    val onPlayPause: () -> Unit,
    val onNext: () -> Unit,
    val onShuffle: () -> Unit,
    val onRepeat: () -> Unit,
    val onSeek: (Long) -> Unit,
    val currentPosition: () -> Long,
    val lyricsActive: Boolean,
    val onToggleLyrics: () -> Unit,
    val onOpenQueue: () -> Unit,
    val sleepLabel: String?,
    val onOpenSleepTimer: () -> Unit
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerBodyContent(body: PlayerBody) {
    val state = body.state

    Column(modifier = Modifier.padding(horizontal = 24.dp)) {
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
            IconButton(onClick = body.onToggleFavorite) {
                Icon(
                    imageVector = if (body.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (body.isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                    tint = if (body.isFavorite) body.accent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        SeekBar(
            mediaId = state.mediaId,
            durationMs = state.durationMs,
            isPlaying = state.isPlaying,
            accent = body.accent,
            currentPosition = body.currentPosition,
            onSeek = body.onSeek
        )

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = body.onShuffle) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = "Lecture aléatoire",
                    tint = if (state.shuffleEnabled) body.accent
                           else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = body.onPrevious, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Précédent", modifier = Modifier.size(36.dp))
            }
            FilledIconButton(
                onClick = body.onPlayPause,
                modifier = Modifier.size(72.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = body.accent,
                    contentColor = body.onAccent
                )
            ) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Lecture",
                    modifier = Modifier.size(40.dp)
                )
            }
            IconButton(onClick = body.onNext, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Suivant", modifier = Modifier.size(36.dp))
            }
            IconButton(onClick = body.onRepeat) {
                Icon(
                    imageVector = if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne
                                  else Icons.Rounded.Repeat,
                    contentDescription = "Répéter",
                    tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) body.accent
                           else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // Pastilles : Paroles, File d'attente, Minuteur (elles passent à la ligne si l'écran est étroit)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PillButton(
                label = "Paroles",
                icon = Icons.Rounded.Lyrics,
                selected = body.lyricsActive,
                accent = body.accent,
                onClick = body.onToggleLyrics
            )
            PillButton(
                label = "File d'attente",
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                selected = false,
                accent = body.accent,
                onClick = body.onOpenQueue
            )
            PillButton(
                label = body.sleepLabel ?: "Minuteur",
                icon = Icons.Rounded.Bedtime,
                selected = body.sleepLabel != null,
                accent = body.accent,
                onClick = body.onOpenSleepTimer
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PillButton(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(
                if (selected) accent.copy(alpha = 0.25f)
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) accent else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurface
        )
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
            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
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

## 10. `ui/settings/SettingsScreen.kt` : 2 modifications

**a)** Ajoute un paramètre à la fonction :

```kotlin
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenEqualizer: () -> Unit,                     // <-- nouveau
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
) {
```

**b)** Ajoute une section « Audio » juste avant `SectionHeader("Paroles")` :

```kotlin
            SectionHeader("Audio")
            ActionRow(
                title = "Égaliseur",
                subtitle = "Préréglages, bandes de fréquences et renforcement des basses",
                onClick = onOpenEqualizer
            )

```

## 11. `ui/app/Destination.kt` : 1 route

```kotlin
const val ROUTE_EQUALIZER = "equalizer"
```

## 12. `ui/app/MusicPlayerApp.kt` : 4 modifications

**a)** Ajoute cet import :

```kotlin
import com.stevendevlife.musicplayer.ui.equalizer.EqualizerScreen
```

**b)** Dans le calcul de `selectedTab`, l'égaliseur garde l'onglet Accueil sélectionné :

```kotlin
        Destination.Home.route, ROUTE_SETTINGS, ROUTE_EQUALIZER -> Destination.Home
```

**c)** Dans le `NavHost`, remplace l'appel à `SettingsScreen` et ajoute la page de l'égaliseur :

```kotlin
                            composable(ROUTE_SETTINGS) {
                                SettingsScreen(
                                    onBack = { navController.popBackStack() },
                                    onOpenEqualizer = { navController.navigate(ROUTE_EQUALIZER) }
                                )
                            }

                            composable(ROUTE_EQUALIZER) {
                                EqualizerScreen(onBack = { navController.popBackStack() })
                            }
```

**d)** Dans l'appel à `NowPlayingScreen(...)`, ajoute le nouveau paramètre :

```kotlin
                    onOpenEqualizer = {
                        showNowPlaying = false
                        navController.navigate(ROUTE_EQUALIZER)
                    },
```

---

## Test

**Égaliseur**
1. **Run** (sans désinstaller). Lance un morceau, ouvre l'écran de lecture, menu ⋮ → **Égaliseur** (ou Accueil → roue dentée → Égaliseur).
2. Active l'interrupteur. Touche un préréglage (par exemple Rock ou Dance) : les barres bougent, et le son change **tout de suite** pendant la lecture.
3. Remonte la bande des graves, puis baisse-la : tu dois entendre la différence. Le préréglage passe à « Personnalisé ».
4. **Renforcement des basses** (si affiché) : monte-le, les basses doivent s'épaissir. Met l'interrupteur sur désactivé : le son redevient normal.
5. **Réinitialiser** remet tout à plat.
6. **Mémoire** : règle un préréglage, ferme complètement l'app, rouvre-la, relance un morceau : le réglage est conservé.
7. **Appareil sans égaliseur** : l'écran affiche le message d'indisponibilité au lieu de planter.
8. Essaie avec un **casque** (filaire ou Bluetooth) : l'égaliseur doit s'appliquer aussi.

**Minuteur**
9. Dans l'écran de lecture, touche **Minuteur** et choisis une durée. Pour tester sans attendre, remplace temporairement `5` par `1` dans la liste `durations` de `SleepTimerDialog.kt`.
10. La pastille affiche le temps restant et décompte. Pendant les **10 dernières secondes**, le volume baisse progressivement, puis la musique se met en pause.
11. Après l'arrêt, relance la lecture : le **volume est revenu normal**.
12. **Annuler** : règle un minuteur, rouvre le dialogue, « Annuler le minuteur » : la pastille redevient « Minuteur ». Annule aussi pendant un fondu : le volume remonte.
13. **Fin du morceau** : avance dans un morceau jusqu'aux 20 dernières secondes, choisis « À la fin du morceau » : la lecture s'arrête à la fin du morceau, et la pastille redevient « Minuteur ».
14. **Écran éteint** : règle un minuteur de 1 minute, éteins l'écran : la musique s'arrête quand même.
15. **Écran étroit ou texte agrandi** : les 3 pastilles passent sur deux lignes sans être coupées.

## Si ça ne marche pas

- **L'égaliseur est « indisponible » alors que le téléphone le supporte** : regarde Logcat avec le filtre `tag:AudioEffects`. Un message d'erreur y précise la cause (par exemple un effet refusé par le constructeur). Certains téléphones n'exposent pas ces effets : dans ce cas, l'écran le dit, et rien d'autre n'est cassé.
- **Pas de changement de son** alors que les barres bougent : vérifie que `audioEffects.attach(player.audioSessionId)` est bien dans `onCreate()` du service (étape 4c).
- **Le minuteur ne fait rien** : vérifie les 4 modifications de `MusicService.kt`, surtout `mainScope.launch { sleepTimer.state.collect { ... } }`.
- **`Unresolved reference: pauseAtEndOfMediaItems`** : le nom exact dans ta version peut différer. Remplace par `player.setPauseAtEndOfMediaItems(...)`.
- **`Unresolved reference: Bedtime`** : vérifie la dépendance `material-icons-extended` (jalon 5), ou remplace par `Icons.Rounded.Timer`.
- **`FlowRow` ou `ExperimentalLayoutApi` introuvable** : mets à jour le BOM Compose, ou remplace `FlowRow` par un `Row` (les pastilles ne passeront pas à la ligne).
- **Erreur dans `SleepTimerDialog.kt` sur `dismissButton`** : le `if` renvoie une lambda ou `null`. Garde bien les accolades comme dans l'étape 8.
- **`NowPlayingScreen` ne compile plus dans `MusicPlayerApp.kt`** : tu n'as pas ajouté le paramètre `onOpenEqualizer` (étape 12d).
- **`SettingsScreen` : paramètre manquant** : étapes 10a et 12c.
- **Autre erreur** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté, et je n'ai pas pu tester l'égaliseur sur un vrai appareil : son comportement exact (nombre de bandes, préréglages, renforcement des basses) dépend de ton téléphone et de son constructeur.

## Après le test

Mets à jour la feuille de route du `README.md` (égaliseur et minuteur cochés), puis :

```
git add .
git commit -m "Jalon 15 : égaliseur et minuteur de sommeil"
git tag v0.15
git push --tags
git push
```

## Prochain jalon

Le **jalon 16** passe à la finition et à la préparation de la sortie :
- un **widget** d'écran d'accueil (titre en cours, lecture, suivant) ;
- **Android Auto** et les contrôles du casque Bluetooth ;
- l'**icône** de l'application ;
- la **version « release »** : signature, réduction du code (R8), tests sur plusieurs tailles d'écran.

Dis-moi lesquels t'intéressent le plus et dans quel ordre, ou si tu préfères d'abord un tour d'horizon des bugs à corriger.
