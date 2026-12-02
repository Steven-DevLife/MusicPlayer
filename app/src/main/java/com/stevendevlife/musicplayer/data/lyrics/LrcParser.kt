package com.stevendevlife.musicplayer.data.lyrics

data class LyricLine(
    val timeMs: Long,        // -1 pour des paroles non synchronisées
    val text: String
)

data class ParsedLyrics(
    val lines: List<LyricLine>,
    val synced: Boolean
)

object LrcParser {

    private val timeTag = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val metaTag = Regex("""^\[([A-Za-z]+):(.*)]$""")
    private val wordTag = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")

    fun parse(raw: String): ParsedLyrics {
        val text = raw.replace("\r\n", "\n").replace('\r', '\n').removePrefix("\uFEFF")

        var offset = 0L
        val timed = mutableListOf<LyricLine>()
        val plain = mutableListOf<String>()

        for (rawLine in text.split('\n')) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                plain += ""
                continue
            }

            val tags = timeTag.findAll(line).toList()
            if (tags.isEmpty()) {
                val meta = metaTag.matchEntire(line)
                if (meta != null) {
                    // [ar:...], [ti:...] : informations ignorées ; [offset:...] : décalage
                    if (meta.groupValues[1].equals("offset", ignoreCase = true)) {
                        offset = meta.groupValues[2].trim().toLongOrNull() ?: 0L
                    }
                    continue
                }
                plain += line
                continue
            }

            val content = wordTag.replace(line.substring(tags.last().range.last + 1), "").trim()
            for (tag in tags) timed += LyricLine(toMillis(tag), content)
        }

        if (timed.isNotEmpty()) {
            // Un décalage positif fait apparaître les paroles plus tôt (convention du format.)
            val lines = timed
                .map { it.copy(timeMs = (it.timeMs - offset).coerceAtLeast(0L)) }
                .sortedBy { it.timeMs }
            return ParsedLyrics(lines, synced = true)
        }

        val lines = plain
            .dropWhile { it.isEmpty() }
            .dropLastWhile { it.isEmpty() }
            .map { LyricLine(-1L, it) }
        return ParsedLyrics(lines, synced = false)
    }

    private fun toMillis(tag: MatchResult): Long {
        val minutes = tag.groupValues[1].toLong()
        val seconds = tag.groupValues[2].toLong()
        val fraction = tag.groupValues[3]
        val millis = when (fraction.length) {
            0 -> 0L
            1 -> fraction.toLong() * 100
            2 -> fraction.toLong() * 10
            else -> fraction.take(3).toLong()
        }
        return minutes * 60_000 + seconds * 1_000 + millis
    }

    /** Index de la ligne en cours à [positionMs] (-1 avant la première ligne). */
    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.lastIndex
        var answer = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return answer
    }
}