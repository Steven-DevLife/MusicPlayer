package com.stevendevlife.musicplayer.data.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.stevendevlife.musicplayer.data.local.LyricsDao
import com.stevendevlife.musicplayer.data.local.LyricsEntity
import com.stevendevlife.musicplayer.data.lyrics.LyricsSources
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class LyricsRepository(
    private val dao: LyricsDao,
    private val context: Context
) {
    fun observe(songId: Long): Flow<LyricsEntity?> = dao.observe(songId)

    /**
     * Cherche les paroles locales (fichier .lrc voisin, puis tags) et les mémorise.
     * Sans [force], un résultat déjà mémorisé (même « rien trouvé ») n'est pas recherché de nouveau.
     */
    suspend fun discover(songId: Long, force: Boolean = false) = withContext(Dispatchers.IO) {
        if (!force && dao.get(songId) != null) return@withContext

        val fromFile = LyricsSources.readSidecar(context, songId)
        val fromTag = if (fromFile.isNullOrBlank()) LyricsSources.readTags(context, songId) else null

        val (text, source) = when {
            !fromFile.isNullOrBlank() -> fromFile to SOURCE_FILE
            !fromTag.isNullOrBlank() -> fromTag to SOURCE_TAG
            else -> "" to SOURCE_NONE
        }
        store(songId, text.take(MAX_CHARS), source)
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

    /** Efface les paroles, mais mémorise « rien » pour ne pas les retrouver tout de suite dans les tags. */
    suspend fun clear(songId: Long) = withContext(Dispatchers.IO) {
        store(songId, "", SOURCE_NONE)
    }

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
        const val SOURCE_IMPORT = "import"
        const val SOURCE_MANUAL = "manual"
        const val SOURCE_NONE = "none"

        private const val TAG = "LyricsRepository"
        private const val MAX_CHARS = 200_000
    }
}