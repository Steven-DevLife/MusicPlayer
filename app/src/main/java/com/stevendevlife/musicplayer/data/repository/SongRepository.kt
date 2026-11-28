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

    /**
     * Retrouve des morceaux à partir de leurs identifiants.
     * Par paquets de 500 : SQLite limite le nombre de valeurs dans un « IN (...) ».
     */
    suspend fun getByIds(ids: Collection<Long>): Map<Long, SongEntity> =
        withContext(Dispatchers.IO) {
            ids.distinct()
                .chunked(500)
                .flatMap { dao.getByIds(it) }
                .associateBy { it.id }
        }
}