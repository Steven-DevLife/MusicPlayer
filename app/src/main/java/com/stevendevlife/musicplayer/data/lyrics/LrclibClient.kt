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