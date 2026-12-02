# Jalon 14 : paroles en ligne et Réglages

Ce jalon apporte la partie « online au besoin » de ton projet, et l'écran **Réglages** de la maquette.

## Paroles en ligne

Service utilisé : **LRCLIB** (lrclib.net), une base de paroles gratuite, sans compte ni clé, qui fournit des paroles **synchronisées**. L'app interroge `https://lrclib.net/api/get` (titre, artiste, album, durée), puis `https://lrclib.net/api/search` en secours.

**Ce qui est envoyé** : le titre, l'artiste, l'album et la durée du morceau (et, forcément, l'adresse IP de la connexion). Rien d'autre, et aucun fichier.

**Respect de tes données mobiles** : la recherche en ligne est **désactivée par défaut**. Dans Réglages, tu choisis :
- **Désactivée** : l'app ne contacte jamais internet toute seule ;
- **Wi-Fi uniquement** : recherche automatique seulement sur Wi-Fi ou Ethernet ;
- **Wi-Fi et données mobiles**.

Quel que soit le réglage, le bouton **« Chercher en ligne »** du panneau de paroles lance une recherche **à ta demande**, pour ce morceau seulement, dès qu'il y a une connexion.

**Comportement** :
- ordre de recherche : mémoire, fichier `.lrc`, tags, puis en ligne ;
- les paroles trouvées sont **mémorisées** : ensuite tout marche hors ligne ;
- « introuvable en ligne » est mémorisé aussi, pour ne pas redemander à chaque ouverture ;
- une **panne de connexion** n'est pas mémorisée : la recherche sera retentée plus tard, avec un message « Pas de connexion » ;
- morceau **instrumental** : LRCLIB l'indique, le panneau affiche « Morceau instrumental » ;
- les paroles synchronisées sont préférées aux paroles simples.

## Réglages

Accessibles par la roue dentée en haut de l'Accueil :
- **Apparence** : thème Automatique, Clair ou Sombre. Les icônes de la barre d'état suivent ce choix, même s'il diffère du réglage du téléphone.
- **Paroles** : mode de recherche en ligne (ci-dessus).
- **Bibliothèque** : relancer l'analyse, régénérer le mix du jour.
- **Données** : effacer l'historique d'écoute, vider les paroles mémorisées (avec confirmation).
- **À propos** : version et crédits.

Pas de changement de base de données ce jalon : **pas de migration, pas de désinstallation**.

Fichiers concernés :

| Fichier | Action |
|---|---|
| `AndroidManifest.xml` | 2 permissions |
| `data/AppPreferences.kt` | remplacer |
| `data/local/LibraryDaos.kt` | 3 requêtes à ajouter |
| `data/repository/HistoryRepository.kt` | 1 fonction |
| `data/lyrics/LrclibClient.kt` | créer |
| `data/repository/LyricsRepository.kt` | remplacer |
| `MusicApp.kt` | remplacer |
| `ui/nowplaying/PlayerViewModel.kt` | remplacer |
| `ui/nowplaying/LyricsPanel.kt` | remplacer |
| `ui/settings/SettingsViewModel.kt` | créer (nouveau package `settings`) |
| `ui/settings/SettingsScreen.kt` | créer |
| `ui/home/HomeViewModel.kt` | 2 modifications |
| `ui/home/HomeScreen.kt` | 3 modifications |
| `ui/app/Destination.kt` | 1 route |
| `ui/app/MusicPlayerApp.kt` | 4 modifications |
| `MainActivity.kt` | remplacer |

---

## 1. `AndroidManifest.xml`

Ajoute avec les autres permissions, avant `<application>` :

```xml
<uses-permission android:name="android.permission.INTERNET" />
<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />
```

Ce sont des permissions « normales » : Android les accorde à l'installation, sans demande à l'utilisateur.

## 2. `data/AppPreferences.kt` (remplace le fichier)

Nouveautés : mode du thème, mode des paroles en ligne, et le « sel » qui permet de régénérer le mix.

```kotlin
package com.stevendevlife.musicplayer.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { System, Light, Dark }

enum class LyricsOnlineMode { Off, WifiOnly, Always }

class AppPreferences(context: Context) {

    private val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    /** Vrai une fois le parcours de premier lancement terminé (ou passé). */
    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    /** Vrai dès qu'on a demandé la permission de notification. */
    var notificationsAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS_ASKED, value).apply()

    /** Jour (numéro de jour depuis 1970) pour lequel le mix mémorisé a été composé. */
    var dailyMixDay: Long
        get() = prefs.getLong(KEY_MIX_DAY, -1L)
        set(value) = prefs.edit().putLong(KEY_MIX_DAY, value).apply()

    /** Identifiants des morceaux du mix du jour, séparés par des virgules. */
    var dailyMixIds: String
        get() = prefs.getString(KEY_MIX_IDS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MIX_IDS, value).apply()

    /** Change à chaque « Régénérer le mix » : modifie la graine du mélange. */
    var mixSalt: Int
        get() = prefs.getInt(KEY_MIX_SALT, 0)
        set(value) = prefs.edit().putInt(KEY_MIX_SALT, value).apply()

    // --- Thème ---

    private val _themeMode = MutableStateFlow(readEnum(KEY_THEME, ThemeMode.System))
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _themeMode.value = mode
    }

    // --- Paroles en ligne (désactivées par défaut) ---

    private val _lyricsOnlineMode = MutableStateFlow(readEnum(KEY_LYRICS_ONLINE, LyricsOnlineMode.Off))
    val lyricsOnlineMode: StateFlow<LyricsOnlineMode> = _lyricsOnlineMode.asStateFlow()

    fun setLyricsOnlineMode(mode: LyricsOnlineMode) {
        prefs.edit().putString(KEY_LYRICS_ONLINE, mode.name).apply()
        _lyricsOnlineMode.value = mode
    }

    // --- Régénérer le mix du jour ---

    private val _mixVersion = MutableStateFlow(0)
    val mixVersion: StateFlow<Int> = _mixVersion.asStateFlow()

    fun regenerateMix() {
        mixSalt += 1
        dailyMixDay = -1L              // force un nouveau calcul
        _mixVersion.value += 1         // prévient l'écran d'accueil
    }

    private inline fun <reified T : Enum<T>> readEnum(key: String, default: T): T =
        runCatching { enumValueOf<T>(prefs.getString(key, default.name) ?: default.name) }
            .getOrDefault(default)

    private companion object {
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"
        const val KEY_MIX_DAY = "daily_mix_day"
        const val KEY_MIX_IDS = "daily_mix_ids"
        const val KEY_MIX_SALT = "daily_mix_salt"
        const val KEY_THEME = "theme_mode"
        const val KEY_LYRICS_ONLINE = "lyrics_online_mode"
    }
}
```

## 3. `data/local/LibraryDaos.kt` : 3 requêtes à ajouter

Dans `HistoryDao` :

```kotlin
    @Query("DELETE FROM play_history")
    suspend fun clear()
```

Dans `LyricsDao` :

```kotlin
    @Query("DELETE FROM lyrics")
    suspend fun clearAll()
```

Et dans `SongDao` (fichier `data/local/SongDao.kt`) :

```kotlin
    @Query("SELECT * FROM songs WHERE id = :id")
    suspend fun getById(id: Long): SongEntity?
```

## 4. `data/repository/HistoryRepository.kt` : 1 fonction

```kotlin
    suspend fun clear() = dao.clear()
```

## 5. `data/lyrics/LrclibClient.kt` (nouveau)

Client minimal, sans bibliothèque supplémentaire : `HttpURLConnection` et `org.json`, tous deux inclus dans Android.

```kotlin
package com.stevendevlife.musicplayer.data.lyrics

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import kotlin.math.abs

data class OnlineLyrics(
    val synced: String?,
    val plain: String?,
    val instrumental: Boolean
)

sealed interface OnlineResult {
    data class Found(val lyrics: OnlineLyrics) : OnlineResult
    data object NotFound : OnlineResult
    data object NetworkError : OnlineResult
}

/** Client pour LRCLIB (https://lrclib.net), base de paroles gratuite avec paroles synchronisées. */
object LrclibClient {

    private const val BASE_URL = "https://lrclib.net/api"
    // LRCLIB demande de s'identifier. Ajoute l'adresse de ton dépôt GitHub quand il sera public.
    private const val USER_AGENT = "MusicPlayer/1.0 (lecteur de musique Android)"
    private const val TIMEOUT_MS = 8_000
    private const val UNKNOWN_ARTIST = "Artiste inconnu"
    private const val UNKNOWN_ALBUM = "Album inconnu"

    private val brackets = Regex("""\([^)]*\)|\[[^]]*]""")
    private val accents = Regex("\\p{M}+")
    private val separators = Regex("[^\\p{L}\\p{N}]+")

    /** À appeler hors du thread principal. */
    fun fetch(title: String, artist: String, album: String, durationSec: Int): OnlineResult = try {
        val artistKnown = artist.isNotBlank() && artist != UNKNOWN_ARTIST
        val albumKnown = album.isNotBlank() && album != UNKNOWN_ALBUM

        // 1) Correspondance exacte (titre + artiste [+ album] + durée)
        val exact = if (artistKnown) {
            val params = buildList {
                add("track_name" to title)
                add("artist_name" to artist)
                if (albumKnown) add("album_name" to album)
                if (durationSec > 0) add("duration" to durationSec.toString())
            }
            getObject("$BASE_URL/get?" + query(params))?.let(::toOnlineLyrics)
        } else null

        if (exact != null) {
            OnlineResult.Found(exact)
        } else {
            // 2) Recherche approchante, avec contrôle du titre et de la durée
            val params = buildList {
                add("track_name" to title)
                if (artistKnown) add("artist_name" to artist)
            }
            val candidates = getArray("$BASE_URL/search?" + query(params))
            val best = pick(candidates, title, durationSec)
            if (best != null) OnlineResult.Found(best) else OnlineResult.NotFound
        }
    } catch (e: IOException) {
        OnlineResult.NetworkError           // pas de connexion, délai dépassé, erreur serveur
    } catch (e: JSONException) {
        OnlineResult.NotFound
    }

    // ------------------------------------------------------------------

    private fun query(params: List<Pair<String, String>>): String =
        params.joinToString("&") { (key, value) -> "$key=${URLEncoder.encode(value, "UTF-8")}" }

    /** Renvoie null si le serveur répond 404 (morceau inconnu). */
    private fun getObject(url: String): JSONObject? {
        val body = request(url) ?: return null
        return JSONObject(body)
    }

    private fun getArray(url: String): JSONArray {
        val body = request(url) ?: return JSONArray()
        return JSONArray(body)
    }

    private fun request(url: String): String? {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.setRequestProperty("User-Agent", USER_AGENT)
            connection.setRequestProperty("Accept", "application/json")
            return when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK ->
                    connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                HttpURLConnection.HTTP_NOT_FOUND -> null
                else -> throw IOException("Réponse HTTP $code")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun toOnlineLyrics(obj: JSONObject): OnlineLyrics = OnlineLyrics(
        synced = text(obj, "syncedLyrics"),
        plain = text(obj, "plainLyrics"),
        instrumental = obj.optBoolean("instrumental", false)
    )

    // org.json renvoie la chaîne "null" pour une valeur JSON null : on la traite à part
    private fun text(obj: JSONObject, key: String): String? =
        if (obj.isNull(key)) null else obj.getString(key).takeIf { it.isNotBlank() }

    /** Meilleur candidat : même titre (à peu près), durée proche, paroles synchronisées en priorité. */
    private fun pick(array: JSONArray, title: String, durationSec: Int): OnlineLyrics? {
        val wanted = normalize(title)
        if (wanted.isEmpty()) return null

        var best: OnlineLyrics? = null
        var bestScore = -1
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue

            val duration = obj.optDouble("duration", -1.0)
            if (durationSec > 0 && duration >= 0 && abs(duration - durationSec) > 4.0) continue

            val name = normalize(obj.optString("trackName", ""))
            if (name.isEmpty() || !(name == wanted || name.contains(wanted) || wanted.contains(name))) continue

            val candidate = toOnlineLyrics(obj)
            var score = when {
                candidate.synced != null -> 4
                candidate.plain != null -> 2
                candidate.instrumental -> 1
                else -> continue
            }
            if (name == wanted) score += 1
            if (score > bestScore) {
                best = candidate
                bestScore = score
            }
        }
        return best
    }

    private fun normalize(text: String): String {
        val noBrackets = brackets.replace(text.lowercase(), " ")
        val decomposed = Normalizer.normalize(noBrackets, Normalizer.Form.NFD)
        return decomposed.replace(accents, "").replace(separators, " ").trim()
    }
}
```

## 6. `data/repository/LyricsRepository.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.util.Log
import com.stevendevlife.musicplayer.data.AppPreferences
import com.stevendevlife.musicplayer.data.LyricsOnlineMode
import com.stevendevlife.musicplayer.data.local.LyricsDao
import com.stevendevlife.musicplayer.data.local.LyricsEntity
import com.stevendevlife.musicplayer.data.local.SongDao
import com.stevendevlife.musicplayer.data.lyrics.LrclibClient
import com.stevendevlife.musicplayer.data.lyrics.LyricsSources
import com.stevendevlife.musicplayer.data.lyrics.OnlineResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/** Résultat d'une recherche, pour que l'écran puisse afficher « Pas de connexion ». */
enum class DiscoverStatus { Done, Offline }

class LyricsRepository(
    private val dao: LyricsDao,
    private val songDao: SongDao,
    private val prefs: AppPreferences,
    private val context: Context
) {
    fun observe(songId: Long): Flow<LyricsEntity?> = dao.observe(songId)

    /**
     * Cherche les paroles : mémoire, fichier .lrc, tags, puis en ligne si c'est autorisé.
     *
     * @param force refait toute la recherche, même si un résultat est déjà mémorisé
     * @param manualOnline demande explicite de l'utilisateur : la recherche en ligne est permise
     *        même si le réglage est « Désactivée » (une connexion reste nécessaire)
     */
    suspend fun discover(
        songId: Long,
        force: Boolean = false,
        manualOnline: Boolean = false
    ): DiscoverStatus = withContext(Dispatchers.IO) {
        val existing = dao.get(songId)

        if (!force && existing != null) {
            // « Rien trouvé en local » a été mémorisé : on peut retenter, en ligne cette fois
            val canRetryOnline = existing.source == SOURCE_NONE_LOCAL && onlineAllowed(manualOnline)
            return@withContext if (canRetryOnline) searchOnline(songId, existing) else DiscoverStatus.Done
        }

        // Sources locales
        val fromFile = LyricsSources.readSidecar(context, songId)
        val fromTag = if (fromFile.isNullOrBlank()) LyricsSources.readTags(context, songId) else null
        val local = when {
            !fromFile.isNullOrBlank() -> fromFile to SOURCE_FILE
            !fromTag.isNullOrBlank() -> fromTag to SOURCE_TAG
            else -> null
        }
        if (local != null && !(manualOnline && force)) {
            store(songId, local.first.take(MAX_CHARS), local.second)
            return@withContext DiscoverStatus.Done
        }

        // En ligne
        if (onlineAllowed(manualOnline)) {
            val result = searchOnline(songId, existing = if (local != null) null else existing)
            if (local != null && dao.get(songId)?.source != SOURCE_ONLINE) {
                // Rien de mieux en ligne : on garde les paroles locales
                store(songId, local.first.take(MAX_CHARS), local.second)
            }
            return@withContext result
        }

        if (local != null) {
            store(songId, local.first.take(MAX_CHARS), local.second)
        } else {
            store(songId, "", SOURCE_NONE_LOCAL)
        }
        DiscoverStatus.Done
    }

    private suspend fun searchOnline(songId: Long, existing: LyricsEntity?): DiscoverStatus {
        val song = songDao.getById(songId) ?: return DiscoverStatus.Done
        val durationSec = (song.durationMs / 1000).toInt()

        return when (val result = LrclibClient.fetch(song.title, song.artist, song.album, durationSec)) {
            is OnlineResult.Found -> {
                val lyrics = result.lyrics
                val text = lyrics.synced ?: lyrics.plain
                when {
                    text != null -> store(songId, text.take(MAX_CHARS), SOURCE_ONLINE)
                    lyrics.instrumental -> store(songId, "", SOURCE_INSTRUMENTAL)
                    else -> markNotFound(songId, existing)
                }
                DiscoverStatus.Done
            }

            OnlineResult.NotFound -> {
                markNotFound(songId, existing)
                DiscoverStatus.Done
            }

            OnlineResult.NetworkError -> {
                // Pas mémorisé comme « introuvable » : on retentera plus tard
                if (existing == null) store(songId, "", SOURCE_NONE_LOCAL)
                DiscoverStatus.Offline
            }
        }
    }

    /** Introuvable en ligne : on le mémorise, sans effacer des paroles qu'on avait déjà. */
    private suspend fun markNotFound(songId: Long, existing: LyricsEntity?) {
        val hasLyrics = existing != null && existing.text.isNotBlank()
        if (!hasLyrics) store(songId, "", SOURCE_NONE)
    }

    /** Réseau disponible, et politique de l'utilisateur respectée (Wi-Fi uniquement, etc.). */
    private fun onlineAllowed(manual: Boolean): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false
        if (manual) return true

        return when (prefs.lyricsOnlineMode.value) {
            LyricsOnlineMode.Off -> false
            LyricsOnlineMode.Always -> true
            LyricsOnlineMode.WifiOnly ->
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        }
    }

    /** Importe un fichier choisi par l'utilisateur (sélecteur de fichiers d'Android). */
    suspend fun importFromUri(songId: Long, uri: Uri) = withContext(Dispatchers.IO) {
        val text = try {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        } catch (e: Exception) {
            Log.w(TAG, "Impossible de lire le fichier de paroles", e)
            null
        }
        if (!text.isNullOrBlank()) store(songId, text.take(MAX_CHARS), SOURCE_IMPORT)
    }

    suspend fun saveManual(songId: Long, text: String) = withContext(Dispatchers.IO) {
        store(songId, text.trim().take(MAX_CHARS), if (text.isBlank()) SOURCE_NONE else SOURCE_MANUAL)
    }

    /** Efface les paroles du morceau, sans les rechercher de nouveau tout de suite. */
    suspend fun clear(songId: Long) = withContext(Dispatchers.IO) {
        store(songId, "", SOURCE_NONE)
    }

    /** Vide toute la mémoire des paroles (réglages). */
    suspend fun clearAll() = withContext(Dispatchers.IO) { dao.clearAll() }

    private suspend fun store(songId: Long, text: String, source: String) {
        try {
            dao.upsert(LyricsEntity(songId, text, source, System.currentTimeMillis()))
        } catch (e: Exception) {
            Log.w(TAG, "Impossible d'enregistrer les paroles", e)
        }
    }

    companion object {
        const val SOURCE_FILE = "lrc_file"
        const val SOURCE_TAG = "tag"
        const val SOURCE_ONLINE = "online"
        const val SOURCE_IMPORT = "import"
        const val SOURCE_MANUAL = "manual"
        const val SOURCE_INSTRUMENTAL = "instrumental"
        const val SOURCE_NONE = "none"                  // cherché partout (en ligne compris), rien trouvé
        const val SOURCE_NONE_LOCAL = "none_local"      // cherché en local seulement

        private const val TAG = "LyricsRepository"
        private const val MAX_CHARS = 200_000
    }
}
```

## 7. `MusicApp.kt` (remplace le fichier)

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
import com.stevendevlife.musicplayer.player.PlayerConnection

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
}
```

## 8. `ui/nowplaying/PlayerViewModel.kt` (remplace le fichier)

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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlayerViewModel(
    private val player: PlayerConnection,
    private val playlistRepository: PlaylistRepository,
    private val lyricsRepository: LyricsRepository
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

    // --- Paroles ---

    /** Une recherche de paroles est en cours (locale ou en ligne). */
    var lyricsSearching by mutableStateOf(false)
        private set

    /** La dernière recherche en ligne a échoué faute de connexion. */
    var lyricsOffline by mutableStateOf(false)
        private set

    fun lyricsFlow(songId: Long): Flow<LyricsEntity?> = lyricsRepository.observe(songId)

    /**
     * @param online demande explicite de l'utilisateur (bouton « Chercher en ligne »)
     */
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
                PlayerViewModel(app.playerConnection, app.playlistRepository, app.lyricsRepository)
            }
        }
    }
}
```

## 9. `ui/nowplaying/LyricsPanel.kt` (remplace le fichier)

Nouveautés : bouton « Chercher en ligne », message « Pas de connexion », écran « Recherche en cours », affichage « Morceau instrumental ».

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.lyrics.LrcParser
import com.stevendevlife.musicplayer.data.lyrics.LyricLine
import com.stevendevlife.musicplayer.data.repository.LyricsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf

/** Panneau de paroles : prend la place de la pochette dans l'écran de lecture. */
@Composable
fun LyricsPanel(
    songId: Long?,
    isPlaying: Boolean,
    accent: Color,
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier
) {
    val entity by remember(songId) {
        if (songId != null) viewModel.lyricsFlow(songId) else flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = null)
    val current = entity

    // À l'ouverture et à chaque changement de morceau : recherche (selon les réglages)
    LaunchedEffect(songId) {
        if (songId != null) viewModel.loadLyrics(songId)
    }

    val parsed = remember(current?.text) {
        current?.text
            ?.takeIf { it.isNotBlank() }
            ?.let { LrcParser.parse(it) }
            ?.takeIf { it.lines.isNotEmpty() }
    }

    val searching = viewModel.lyricsSearching
    var menuOpen by remember { mutableStateOf(false) }
    var showEditor by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && songId != null) viewModel.importLyrics(songId, uri)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
    ) {
        when {
            songId == null || current == null ->
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = accent)

            parsed == null && searching -> SearchingMessage(
                accent = accent,
                modifier = Modifier.align(Alignment.Center)
            )

            parsed == null && current.source == LyricsRepository.SOURCE_INSTRUMENTAL -> InstrumentalMessage(
                modifier = Modifier.align(Alignment.Center)
            )

            parsed == null -> EmptyLyrics(
                offline = viewModel.lyricsOffline,
                onSearchOnline = { viewModel.loadLyrics(songId, force = true, online = true) },
                onImport = { importLauncher.launch(arrayOf("*/*")) },
                onPaste = { showEditor = true },
                modifier = Modifier.align(Alignment.Center)
            )

            parsed.synced -> SyncedLyrics(
                lines = parsed.lines,
                isPlaying = isPlaying,
                accent = accent,
                currentPosition = viewModel::currentPosition,
                onSeek = viewModel::seekTo
            )

            else -> PlainLyrics(lines = parsed.lines)
        }

        if (songId != null && current != null) {
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Options des paroles")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Source : " + sourceLabel(current.source)) },
                        onClick = {},
                        enabled = false
                    )
                    DropdownMenuItem(
                        text = { Text("Chercher en ligne") },
                        onClick = {
                            menuOpen = false
                            viewModel.loadLyrics(songId, force = true, online = true)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Importer un fichier .lrc") },
                        onClick = {
                            menuOpen = false
                            importLauncher.launch(arrayOf("*/*"))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Coller ou modifier les paroles") },
                        onClick = {
                            menuOpen = false
                            showEditor = true
                        }
                    )
                    if (parsed != null) {
                        DropdownMenuItem(
                            text = { Text("Supprimer les paroles") },
                            onClick = {
                                menuOpen = false
                                viewModel.clearLyrics(songId)
                            }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text("Rechercher à nouveau") },
                            onClick = {
                                menuOpen = false
                                viewModel.loadLyrics(songId, force = true)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showEditor && songId != null) {
        LyricsEditDialog(
            initial = current?.text.orEmpty(),
            onSave = { text ->
                viewModel.saveLyrics(songId, text)
                showEditor = false
            },
            onDismiss = { showEditor = false }
        )
    }
}

// ---------------------------------------------------------------------------
// Paroles synchronisées
// ---------------------------------------------------------------------------

@Composable
private fun SyncedLyrics(
    lines: List<LyricLine>,
    isPlaying: Boolean,
    accent: Color,
    currentPosition: () -> Long,
    onSeek: (Long) -> Unit
) {
    val listState = rememberLazyListState()
    var position by remember { mutableLongStateOf(currentPosition()) }

    LaunchedEffect(isPlaying, lines) {
        position = currentPosition()
        while (isPlaying) {
            delay(150)
            position = currentPosition()
        }
    }

    val activeIndex by remember(lines) {
        derivedStateOf { LrcParser.activeLineIndex(lines, position) }
    }

    // La ligne en cours reste au premier tiers de la zone, sauf pendant un défilement à la main
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && !listState.isScrollInProgress) {
            listState.animateScrollToItem(activeIndex, -listState.layoutInfo.viewportSize.height / 3)
        }
    }

    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 96.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(lines) { index, line ->
            val active = index == activeIndex
            Text(
                text = line.text.ifBlank { "♪" },
                style = if (active) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSeek(line.timeMs) }
                    .padding(vertical = 8.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Paroles non synchronisées
// ---------------------------------------------------------------------------

@Composable
private fun PlainLyrics(lines: List<LyricLine>) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 56.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(lines) { _, line ->
            if (line.text.isBlank()) {
                Spacer(Modifier.height(16.dp))
            } else {
                Text(
                    text = line.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(vertical = 3.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// États sans paroles
// ---------------------------------------------------------------------------

@Composable
private fun SearchingMessage(accent: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(color = accent)
        Text(
            text = "Recherche des paroles…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}

@Composable
private fun InstrumentalMessage(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("♪", style = MaterialTheme.typography.displaySmall)
        Text(
            text = "Morceau instrumental",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun EmptyLyrics(
    offline: Boolean,
    onSearchOnline: () -> Unit,
    onImport: () -> Unit,
    onPaste: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Rounded.Lyrics,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(36.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Pas de paroles pour ce morceau.",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            text = if (offline) "Pas de connexion : la recherche en ligne est impossible."
                   else "Cherche-les en ligne, importe un fichier .lrc ou colle-les.",
            style = MaterialTheme.typography.bodyMedium,
            color = if (offline) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
        )
        FilledTonalButton(onClick = onSearchOnline) { Text("Chercher en ligne") }
        TextButton(onClick = onImport) { Text("Importer un .lrc") }
        TextButton(onClick = onPaste) { Text("Coller les paroles") }
    }
}

@Composable
private fun LyricsEditDialog(initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(initial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paroles") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                minLines = 6,
                maxLines = 12,
                placeholder = { Text("Colle les paroles, ou du texte au format .lrc") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onSave(text) }) { Text("Enregistrer") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Annuler") }
        }
    )
}

private fun sourceLabel(source: String?): String = when (source) {
    LyricsRepository.SOURCE_FILE -> "fichier .lrc"
    LyricsRepository.SOURCE_TAG -> "tags du fichier"
    LyricsRepository.SOURCE_ONLINE -> "LRCLIB (en ligne)"
    LyricsRepository.SOURCE_IMPORT -> "fichier importé"
    LyricsRepository.SOURCE_MANUAL -> "saisie manuelle"
    LyricsRepository.SOURCE_INSTRUMENTAL -> "LRCLIB (instrumental)"
    else -> "aucune"
}
```

## 10. `ui/settings/SettingsViewModel.kt` (nouveau package `settings`)

```kotlin
package com.stevendevlife.musicplayer.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.data.AppPreferences
import com.stevendevlife.musicplayer.data.LyricsOnlineMode
import com.stevendevlife.musicplayer.data.ThemeMode
import com.stevendevlife.musicplayer.data.repository.HistoryRepository
import com.stevendevlife.musicplayer.data.repository.LyricsRepository
import com.stevendevlife.musicplayer.data.repository.SongRepository
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val prefs: AppPreferences,
    private val songRepository: SongRepository,
    private val historyRepository: HistoryRepository,
    private val lyricsRepository: LyricsRepository
) : ViewModel() {

    val themeMode = prefs.themeMode
    val lyricsOnlineMode = prefs.lyricsOnlineMode

    var isScanning by mutableStateOf(false)
        private set

    fun setThemeMode(mode: ThemeMode) = prefs.setThemeMode(mode)

    fun setLyricsOnlineMode(mode: LyricsOnlineMode) = prefs.setLyricsOnlineMode(mode)

    fun rescan() {
        if (isScanning) return
        viewModelScope.launch {
            isScanning = true
            try {
                songRepository.refresh()
            } finally {
                isScanning = false
            }
        }
    }

    fun regenerateMix() = prefs.regenerateMix()

    fun clearHistory() {
        viewModelScope.launch { historyRepository.clear() }
    }

    fun clearLyricsCache() {
        viewModelScope.launch { lyricsRepository.clearAll() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                SettingsViewModel(
                    app.appPreferences,
                    app.songRepository,
                    app.historyRepository,
                    app.lyricsRepository
                )
            }
        }
    }
}
```

## 11. `ui/settings/SettingsScreen.kt`

```kotlin
package com.stevendevlife.musicplayer.ui.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stevendevlife.musicplayer.data.LyricsOnlineMode
import com.stevendevlife.musicplayer.data.ThemeMode

private enum class Confirm { History, Lyrics }

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
) {
    val context = LocalContext.current
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val lyricsMode by viewModel.lyricsOnlineMode.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull() ?: "?"
    }

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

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
            Text("Réglages", style = MaterialTheme.typography.titleLarge)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            SectionHeader("Apparence")
            ChoiceGroup(
                options = listOf(
                    ThemeMode.System to "Automatique (suit le téléphone)",
                    ThemeMode.Light to "Clair",
                    ThemeMode.Dark to "Sombre"
                ),
                selected = themeMode,
                onSelect = viewModel::setThemeMode
            )

            SectionHeader("Paroles")
            ChoiceGroup(
                options = listOf(
                    LyricsOnlineMode.Off to "Recherche en ligne désactivée",
                    LyricsOnlineMode.WifiOnly to "Chercher en ligne en Wi-Fi uniquement",
                    LyricsOnlineMode.Always to "Chercher en ligne en Wi-Fi et données mobiles"
                ),
                selected = lyricsMode,
                onSelect = viewModel::setLyricsOnlineMode
            )
            Text(
                text = "La recherche en ligne utilise LRCLIB (lrclib.net) et envoie le titre, l'artiste, " +
                        "l'album et la durée du morceau. Le bouton « Chercher en ligne » du panneau de paroles " +
                        "fonctionne toujours, à ta demande. Les paroles trouvées sont mémorisées.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )

            SectionHeader("Bibliothèque")
            ActionRow(
                title = "Relancer l'analyse",
                subtitle = if (viewModel.isScanning) "Analyse en cours…"
                           else "Cherche les nouveaux morceaux sur le téléphone",
                enabled = !viewModel.isScanning,
                onClick = viewModel::rescan
            )
            ActionRow(
                title = "Régénérer le mix du jour",
                subtitle = "Compose un nouveau mix tout de suite",
                onClick = {
                    viewModel.regenerateMix()
                    toast("Nouveau mix composé")
                }
            )

            SectionHeader("Données")
            ActionRow(
                title = "Effacer l'historique d'écoute",
                subtitle = "Vide « Récemment joués » et « Les plus écoutés »",
                onClick = { confirm = Confirm.History }
            )
            ActionRow(
                title = "Vider les paroles mémorisées",
                subtitle = "Elles seront cherchées de nouveau à la prochaine ouverture",
                onClick = { confirm = Confirm.Lyrics }
            )

            SectionHeader("À propos")
            Text(
                text = "MusicPlayer · version $version",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
            Text(
                text = "Lecteur de musique hors ligne pour Android. Paroles en ligne : LRCLIB (lrclib.net).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }
    }

    // Confirmations des actions destructives
    when (confirm) {
        Confirm.History -> ConfirmDialog(
            title = "Effacer l'historique ?",
            message = "« Récemment joués » et « Les plus écoutés » seront vidés. Tes playlists et tes favoris ne changent pas.",
            onConfirm = {
                viewModel.clearHistory()
                confirm = null
                toast("Historique effacé")
            },
            onDismiss = { confirm = null }
        )

        Confirm.Lyrics -> ConfirmDialog(
            title = "Vider les paroles mémorisées ?",
            message = "Toutes les paroles enregistrées (y compris celles que tu as importées ou collées) seront supprimées.",
            onConfirm = {
                viewModel.clearLyricsCache()
                confirm = null
                toast("Paroles supprimées")
            },
            onDismiss = { confirm = null }
        )

        null -> Unit
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp)
    )
}

@Composable
private fun <T> ChoiceGroup(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column(modifier = Modifier.selectableGroup()) {
        options.forEach { (value, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .selectable(
                        selected = value == selected,
                        onClick = { onSelect(value) },
                        role = Role.RadioButton
                    )
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = value == selected, onClick = null)
                Spacer(Modifier.width(16.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, onClick: () -> Unit, enabled: Boolean = true) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ConfirmDialog(title: String, message: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Confirmer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}
```

## 12. `ui/home/HomeViewModel.kt` : 2 modifications

**a)** Dans `dailyMix`, ajoute la version du mix comme cinquième flux, pour que « Régénérer » rafraîchisse l'écran :

```kotlin
    val dailyMix: StateFlow<List<SongEntity>> = combine(
        songRepository.songs,
        playlistRepository.favoriteSongs,
        historyRepository.mostPlayed(30),
        historyRepository.recentlyPlayed(50),
        prefs.mixVersion
    ) { all, favorites, top, recent, _ -> resolveMix(all, favorites, top, recent) }
        .flowOn(Dispatchers.Default)
        .asState(emptyList())
```

**b)** Dans `resolveMix`, la graine tient maintenant compte du « sel » (change à chaque régénération) :

```kotlin
        val mix = DailyMix.build(all, favorites, top, recent, seed = today * 31 + prefs.mixSalt)
```

## 13. `ui/home/HomeScreen.kt` : 3 modifications

**a)** Ajoute un paramètre à la fonction :

```kotlin
@Composable
fun HomeScreen(
    onOpenFavorites: () -> Unit,
    onOpenSettings: () -> Unit,                       // <-- nouveau
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
) {
```

**b)** Remplace l'en-tête (le `Row` avec le logo et « MusicPlayer ») par :

```kotlin
        // En-tête
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppLogo()
            Spacer(Modifier.width(10.dp))
            Text(
                text = "MusicPlayer",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = "Réglages")
            }
        }
```

**c)** Ajoute ces imports :

```kotlin
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.IconButton
```

## 14. `ui/app/Destination.kt` : 1 route

```kotlin
const val ROUTE_SETTINGS = "settings"
```

## 15. `ui/app/MusicPlayerApp.kt` : 4 modifications

**a)** Ajoute ces imports :

```kotlin
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.ui.settings.SettingsScreen
```

**b)** Les préférences doivent être **l'instance unique** de l'application (pour que le thème se mette à jour partout). Remplace :

```kotlin
    val prefs = remember { AppPreferences(context) }
```

par :

```kotlin
    val prefs = remember { (context.applicationContext as MusicApp).appPreferences }
```

(L'import `AppPreferences` devient inutile, tu peux le supprimer.)

**c)** Dans le calcul de `selectedTab`, ajoute la route des réglages à l'onglet Accueil :

```kotlin
        Destination.Home.route, ROUTE_SETTINGS -> Destination.Home
```

**d)** Dans le `NavHost`, remplace l'appel à `HomeScreen` et ajoute la page Réglages :

```kotlin
                            composable(Destination.Home.route) {
                                HomeScreen(
                                    onOpenFavorites = { navController.navigate(ROUTE_FAVORITES) },
                                    onOpenSettings = { navController.navigate(ROUTE_SETTINGS) }
                                )
                            }

                            composable(ROUTE_SETTINGS) {
                                SettingsScreen(onBack = { navController.popBackStack() })
                            }
```

## 16. `MainActivity.kt` (remplace le fichier)

Le thème suit maintenant le réglage, et les icônes des barres système (heure, batterie, boutons) restent lisibles même si le thème choisi diffère de celui du téléphone.

```kotlin
package com.stevendevlife.musicplayer

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.ThemeMode
import com.stevendevlife.musicplayer.ui.app.MusicPlayerApp
import com.stevendevlife.musicplayer.ui.theme.MusicPlayerTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val prefs = (application as MusicApp).appPreferences

        setContent {
            val themeMode by prefs.themeMode.collectAsStateWithLifecycle()
            val dark = when (themeMode) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }

            // Icônes des barres système : claires sur fond sombre, sombres sur fond clair
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(
                        Color.argb(0xE6, 0xFF, 0xFF, 0xFF),
                        Color.argb(0x80, 0x1B, 0x1B, 0x1B)
                    ) { dark }
                )
                onDispose { }
            }

            MusicPlayerTheme(darkTheme = dark) {
                MusicPlayerApp()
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

**Réglages**
1. **Run** (sans désinstaller). Sur Accueil, touche la **roue dentée** en haut à droite : l'écran Réglages s'ouvre, et Retour revient à Accueil.
2. **Thème** : choisis Sombre, puis Clair, puis Automatique. L'app change immédiatement, et l'heure et la batterie en haut de l'écran restent lisibles dans chaque cas (même si le téléphone est en mode clair et l'app en sombre).
3. **Relancer l'analyse** : le sous-titre passe à « Analyse en cours… » puis revient.
4. **Régénérer le mix** : un message confirme, et la cassette de l'Accueil propose de nouveaux morceaux.
5. **Effacer l'historique** : confirmation, puis « Récemment joués » et « Les plus écoutés » disparaissent de l'Accueil. Favoris et playlists restent.
6. **À propos** : le numéro de version s'affiche.

**Paroles en ligne** (avec une connexion)
7. Choisis un morceau connu qui n'a pas de paroles locales, ouvre le panneau de paroles : « Pas de paroles pour ce morceau » (le réglage est sur « désactivée » par défaut).
8. Touche **Chercher en ligne** : « Recherche des paroles… » puis les paroles apparaissent, synchronisées si LRCLIB les a. Le menu ⋮ indique « Source : LRCLIB (en ligne) ».
9. **Hors ligne** : active le mode avion, prends un autre morceau sans paroles, touche « Chercher en ligne » : le message « Pas de connexion » s'affiche. Coupe le mode avion et réessaie : ça marche, car l'échec n'avait pas été mémorisé.
10. **Mémoire** : rouvre les paroles d'un morceau trouvé en ligne, en mode avion : elles s'affichent quand même.
11. **Automatique** : dans Réglages, passe à « Wi-Fi uniquement », puis ouvre les paroles d'un nouveau morceau en Wi-Fi : la recherche se fait toute seule. Passe en données mobiles : rien n'est envoyé tout seul (le bouton manuel marche toujours).
12. **Introuvable** : un morceau très rare donne « Pas de paroles », et la recherche ne se relance pas à chaque ouverture.
13. **Instrumental** : un morceau instrumental connu de LRCLIB affiche « Morceau instrumental ».

## Si ça ne marche pas

- **« Pas de connexion » alors que le téléphone est connecté** : vérifie que les deux permissions sont dans le manifeste (étape 1) et réinstalle si besoin.
- **Aucune parole trouvée pour des morceaux connus** : le titre ou l'artiste des tags est peut-être mal écrit (« Track 03 », nom de fichier). LRCLIB retrouve mieux avec des tags propres. Utilise l'import ou la saisie.
- **Crash au démarrage `Unresolved reference` ou `Missing ...`** : un des fichiers remplacés n'a pas été remplacé en entier. Vérifie `MusicApp.kt` (le constructeur de `LyricsRepository` a 4 paramètres) et `PlayerViewModel.kt`.
- **`Unresolved reference: getById`** : ajoute la requête dans `SongDao` (étape 3).
- **`Unresolved reference: clear` ou `clearAll`** : ajoute-les dans `HistoryDao` et `LyricsDao` (étape 3) et `HistoryRepository` (étape 4).
- **Le thème ne change pas** : `MusicPlayerApp.kt` utilise encore une nouvelle instance de `AppPreferences` : refais l'étape 15b.
- **Les icônes de la barre d'état sont invisibles** : vérifie que `MainActivity.kt` est bien celui de l'étape 16.
- **`SystemBarStyle` introuvable** : mets à jour `androidx.activity` (version 1.8 ou plus récente).
- **Erreur sur `data object`** : ta version de Kotlin est ancienne : remplace `data object` par `object`.
- **Autre erreur** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté, et je n'ai pas pu tester les réponses réelles de LRCLIB depuis ici : la structure des réponses vient de la documentation publique du service.

## Après le test

Pense à mettre à jour la feuille de route du `README.md` (paroles et réglages cochés, et la mention du service LRCLIB), puis :

```
git add .
git commit -m "Jalon 14 : paroles en ligne (LRCLIB) et écran Réglages"
git tag v0.14
git push --tags
git push
```

## Prochain jalon

Le **jalon 15** apporte l'**égaliseur** (préréglages et bandes réglables, avec renforcement des basses) et le **minuteur de sommeil** (arrêt de la musique après un délai ou à la fin du morceau). Ils ont leur place dans l'écran de lecture et dans Réglages. Après ça, il restera à soigner la finition : widget d'écran d'accueil, Android Auto, tests, et la préparation d'une version « release » (icône, signature, réduction du code).
