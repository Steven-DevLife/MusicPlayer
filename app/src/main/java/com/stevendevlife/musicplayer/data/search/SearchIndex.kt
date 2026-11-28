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