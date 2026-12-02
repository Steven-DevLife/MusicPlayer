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