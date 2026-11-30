package com.stevendevlife.musicplayer.data.mix

import com.stevendevlife.musicplayer.data.local.SongEntity
import kotlin.random.Random

object DailyMix {

    /**
     * Compose le mix : ~40 % de favoris, ~30 % de plus écoutés, le reste en découverte
     * (morceaux pas écoutés récemment). Le résultat dépend de [seed] : même graine, même mix.
     */
    fun build(
        all: List<SongEntity>,
        favorites: List<SongEntity>,
        mostPlayed: List<SongEntity>,
        recent: List<SongEntity>,
        seed: Long,
        size: Int = 30
    ): List<SongEntity> {
        val random = Random(seed)
        val picked = LinkedHashMap<Long, SongEntity>()

        fun take(source: List<SongEntity>, max: Int) {
            if (max <= 0) return
            source.shuffled(random).asSequence()
                .filter { it.id !in picked }
                .take(max)
                .forEach { picked[it.id] = it }
        }

        take(favorites, size * 4 / 10)
        take(mostPlayed, size * 3 / 10)

        val recentIds = recent.mapTo(HashSet()) { it.id }
        take(all.filter { it.id !in recentIds }, size - picked.size)     // découverte

        // Petite bibliothèque : on complète avec n'importe quel morceau
        if (picked.size < size) take(all, size - picked.size)

        return picked.values.toList().shuffled(random)
    }
}