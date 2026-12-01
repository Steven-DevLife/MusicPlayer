# Jalon 13 : les paroles

Ta fonctionnalité de départ. Ce jalon gère les paroles **sans internet** ; la recherche en ligne viendra au jalon suivant.

Résultat attendu : dans l'écran de lecture, la pastille **Paroles** remplace la pochette par les paroles du morceau.

- **Synchronisées** (format `.lrc`) : la ligne en cours est mise en évidence et la liste défile toute seule en suivant la musique. Un toucher sur une ligne saute à ce moment du morceau.
- **Non synchronisées** : texte simple, à faire défiler.
- Le menu ⋮ du panneau permet d'**importer un fichier .lrc**, de **coller ou modifier** les paroles, de les **supprimer** ou de **relancer la recherche**.

## D'où viennent les paroles

L'app cherche dans cet ordre, au moment où tu ouvres les paroles d'un morceau :

1. **Déjà en mémoire** (cache dans la base de données) : instantané.
2. **Fichier `.lrc` voisin** : un fichier du même nom que le morceau, dans le même dossier (`Titre.mp3` et `Titre.lrc`).
3. **Paroles intégrées aux tags du fichier** : MP3 (ID3v2 : paroles simples et synchronisées) et FLAC.
4. **Rien trouvé** : un message propose d'importer un `.lrc` ou de coller les paroles.

Le résultat est mémorisé, même quand rien n'est trouvé : la recherche ne se refait pas à chaque ouverture.

**Limite d'Android à connaître** : depuis Android 10, une app ne peut plus lire librement un fichier `.lrc` posé à côté de la musique (ce n'est pas un fichier audio). La détection automatique d'un `.lrc` voisin fonctionne donc surtout sur Android 9 et moins. Sur les versions récentes, utilise **« Importer un fichier .lrc »** (le sélecteur de fichiers d'Android donne l'accès fichier par fichier) ou **« Coller les paroles »** : ça marche partout. Les paroles intégrées aux tags marchent sur toutes les versions.

Formats de tags non pris en charge pour l'instant : M4A/AAC et OGG.

## Base de données

Une nouvelle table `lyrics`, ajoutée par une **vraie migration** (version 3 vers 4). Tes favoris, playlists et historique sont conservés, **sans désinstaller**.

Fichiers concernés :

| Fichier | Action |
|---|---|
| `data/local/LibraryEntities.kt` | ajouter une entité |
| `data/local/LibraryDaos.kt` | ajouter un DAO |
| `data/local/Migrations.kt` | ajouter la migration |
| `data/local/MusicDatabase.kt` | remplacer |
| `data/lyrics/LrcParser.kt` | créer (nouveau package `lyrics`) |
| `data/lyrics/LyricsSources.kt` | créer |
| `data/repository/LyricsRepository.kt` | créer |
| `MusicApp.kt` | remplacer |
| `ui/nowplaying/PlayerViewModel.kt` | remplacer |
| `ui/nowplaying/LyricsPanel.kt` | créer |
| `ui/nowplaying/NowPlayingScreen.kt` | remplacer |

---

## 1. `data/local/LibraryEntities.kt` : ajoute l'entité

```kotlin
@Entity(
    tableName = "lyrics",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class LyricsEntity(
    @PrimaryKey val songId: Long,
    val text: String,                  // paroles brutes (texte simple ou format .lrc)
    val source: String,                // voir LyricsRepository : "lrc_file", "tag", "import", "manual", "none"
    val updatedAt: Long
)
```

## 2. `data/local/LibraryDaos.kt` : ajoute le DAO

Ajoute l'import `androidx.room.Upsert`, puis :

```kotlin
@Dao
interface LyricsDao {

    @Query("SELECT * FROM lyrics WHERE songId = :songId")
    fun observe(songId: Long): Flow<LyricsEntity?>

    @Query("SELECT * FROM lyrics WHERE songId = :songId")
    suspend fun get(songId: Long): LyricsEntity?

    @Upsert
    suspend fun upsert(entity: LyricsEntity)
}
```

## 3. `data/local/Migrations.kt` : ajoute la migration

```kotlin
/** Version 3 -> 4 : paroles. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `lyrics` (" +
                    "`songId` INTEGER NOT NULL, " +
                    "`text` TEXT NOT NULL, " +
                    "`source` TEXT NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`songId`), " +
                    "FOREIGN KEY(`songId`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
        )
    }
}
```

## 4. `data/local/MusicDatabase.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SongEntity::class,
        FavoriteEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        QueueItemEntity::class,
        PlayHistoryEntity::class,
        LyricsEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun queueDao(): QueueDao
    abstract fun historyDao(): HistoryDao
    abstract fun lyricsDao(): LyricsDao
}
```

## 5. `data/lyrics/LrcParser.kt` (nouveau package `lyrics`)

Lit le format `.lrc` : `[mm:ss.xx]texte`, plusieurs horodatages sur une même ligne, décalage `[offset:...]`, balises de mots `<mm:ss.xx>` ignorées. Sans horodatage, le texte est traité comme des paroles simples.

```kotlin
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
            // Un décalage positif fait apparaître les paroles plus tôt (convention du format)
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
```

## 6. `data/lyrics/LyricsSources.kt`

Lit les paroles d'un fichier `.lrc` voisin, ou dans les tags : **MP3** (ID3v2.2, 2.3 et 2.4 : images `USLT` pour les paroles simples, `SYLT` pour les paroles synchronisées) et **FLAC** (commentaires Vorbis `LYRICS`, `UNSYNCEDLYRICS`, `SYNCEDLYRICS`).

```kotlin
package com.stevendevlife.musicplayer.data.lyrics

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset

object LyricsSources {

    private const val MAX_TAG_BYTES = 16 * 1024 * 1024

    private fun songUri(songId: Long) =
        ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId)

    // ------------------------------------------------------------------
    // Fichier .lrc voisin
    // ------------------------------------------------------------------

    /**
     * Cherche « NomDuMorceau.lrc » à côté du fichier audio.
     * Depuis Android 10, l'accès à ce fichier est souvent refusé : on renvoie alors null.
     */
    fun readSidecar(context: Context, songId: Long): String? = try {
        val path = context.contentResolver
            .query(songUri(songId), arrayOf(MediaStore.Audio.Media.DATA), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

        if (path.isNullOrBlank()) {
            null
        } else {
            val base = path.substringBeforeLast('.', path)
            listOf("lrc", "LRC").map { File("$base.$it") }
                .firstOrNull { it.isFile && it.canRead() }
                ?.readText()
        }
    } catch (e: Exception) {
        null
    }

    // ------------------------------------------------------------------
    // Paroles intégrées aux tags
    // ------------------------------------------------------------------

    fun readTags(context: Context, songId: Long): String? = try {
        context.contentResolver.openInputStream(songUri(songId))?.use { readFrom(it) }
    } catch (e: Exception) {
        null
    }

    private fun readFrom(input: InputStream): String? {
        val data = DataInputStream(input.buffered(64 * 1024))
        val head = ByteArray(4)
        data.readFully(head)

        return when {
            head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte() ->
                readId3(major = head[3].toInt(), data = data)
            String(head, Charsets.ISO_8859_1) == "fLaC" -> readFlac(data)
            else -> null
        }
    }

    // --- MP3 : ID3v2 ---------------------------------------------------

    private fun readId3(major: Int, data: DataInputStream): String? {
        if (major !in 2..4) return null
        data.readUnsignedByte()                          // numéro de révision
        val flags = data.readUnsignedByte()
        val size = syncsafe(data.readInt())
        if (size <= 0 || size > MAX_TAG_BYTES) return null
        if (major == 2 && flags and 0x40 != 0) return null   // v2.2 compressé : non géré

        var tag = ByteArray(size)
        data.readFully(tag)
        if (major < 4 && flags and 0x80 != 0) tag = removeUnsync(tag)

        var pos = 0
        if (major >= 3 && flags and 0x40 != 0 && tag.size >= 4) {
            // En-tête étendu : on le saute
            pos = if (major == 4) syncsafe(int32(tag, 0)) else int32(tag, 0) + 4
        }

        val idLength = if (major == 2) 3 else 4
        val headerLength = if (major == 2) 6 else 10
        var plainFrame: String? = null
        var syncedFrame: String? = null

        while (pos >= 0 && pos + headerLength <= tag.size) {
            if (tag[pos] == 0.toByte()) break               // bourrage : fin des images
            val id = String(tag, pos, idLength, Charsets.ISO_8859_1)
            val frameSize = when (major) {
                2 -> u24(tag, pos + 3)
                3 -> int32(tag, pos + 4)
                else -> syncsafe(int32(tag, pos + 4))
            }
            val formatFlags = if (major == 2) 0 else tag[pos + 9].toInt() and 0xFF
            val start = pos + headerLength
            if (frameSize < 0 || start + frameSize > tag.size) break

            val wanted = id == "USLT" || id == "ULT" || id == "SYLT" || id == "SLT"
            if (wanted) {
                var body: ByteArray? = tag.copyOfRange(start, start + frameSize)
                if (major == 3 && formatFlags and 0xC0 != 0) body = null          // compressé ou chiffré
                if (major == 4) {
                    if (formatFlags and 0x0C != 0) body = null                     // compressé ou chiffré
                    if (body != null && formatFlags and 0x02 != 0) body = removeUnsync(body)
                    if (body != null && formatFlags and 0x01 != 0 && body.size > 4) {
                        body = body.copyOfRange(4, body.size)                      // indicateur de longueur
                    }
                }
                if (body != null) {
                    if (id == "USLT" || id == "ULT") {
                        if (plainFrame == null) plainFrame = decodeUslt(body)
                    } else if (syncedFrame == null) {
                        syncedFrame = decodeSylt(body)
                    }
                }
            }
            pos = start + frameSize
        }

        // Si le texte simple est déjà au format .lrc, on le garde ; sinon la version synchronisée prime
        return plainFrame?.takeIf { LrcParser.parse(it).synced } ?: syncedFrame ?: plainFrame
    }

    private fun decodeUslt(b: ByteArray): String? {
        if (b.size < 5) return null
        val encoding = b[0].toInt()
        val textStart = skipString(b, 4, encoding)             // saute l'encodage, la langue et la description
        if (textStart >= b.size) return null
        return String(b, textStart, b.size - textStart, charsetFor(encoding))
            .trim('\u0000', '\uFEFF', ' ', '\n', '\r')
            .ifBlank { null }
    }

    /** Convertit des paroles synchronisées ID3 en texte .lrc. */
    private fun decodeSylt(b: ByteArray): String? {
        if (b.size < 7) return null
        val encoding = b[0].toInt()
        val timestampFormat = b[4].toInt()
        if (timestampFormat != 2) return null                  // 1 = images MPEG : non géré
        val step = if (encoding == 1 || encoding == 2) 2 else 1
        val charset = charsetFor(encoding)

        var pos = skipString(b, 6, encoding)                   // saute la description
        val out = StringBuilder()
        while (pos < b.size) {
            val next = skipString(b, pos, encoding)
            val textLength = (next - pos - step).coerceAtLeast(0)
            val text = String(b, pos, textLength, charset).trim('\u0000', '\uFEFF', '\n', '\r', ' ')
            pos = next
            if (pos + 4 > b.size) break
            val time = int32(b, pos).toLong()
            pos += 4
            val minutes = time / 60_000
            val seconds = (time / 1000) % 60
            val hundredths = (time % 1000) / 10
            out.append("[%02d:%02d.%02d]%s\n".format(minutes, seconds, hundredths, text))
        }
        return out.toString().trim().ifBlank { null }
    }

    private fun charsetFor(encoding: Int): Charset = when (encoding) {
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        3 -> Charsets.UTF_8
        else -> Charsets.ISO_8859_1
    }

    /** Position juste après la chaîne terminée par un zéro qui commence en [from]. */
    private fun skipString(b: ByteArray, from: Int, encoding: Int): Int {
        val wide = encoding == 1 || encoding == 2
        var i = from
        if (wide) {
            while (i + 1 < b.size) {
                if (b[i] == 0.toByte() && b[i + 1] == 0.toByte()) return i + 2
                i += 2
            }
        } else {
            while (i < b.size) {
                if (b[i] == 0.toByte()) return i + 1
                i++
            }
        }
        return b.size
    }

    private fun removeUnsync(b: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(b.size)
        var i = 0
        while (i < b.size) {
            out.write(b[i].toInt())
            if (b[i] == 0xFF.toByte() && i + 1 < b.size && b[i + 1] == 0.toByte()) i++
            i++
        }
        return out.toByteArray()
    }

    private fun syncsafe(v: Int): Int =
        ((v shr 24) and 0x7F shl 21) or ((v shr 16) and 0x7F shl 14) or
                ((v shr 8) and 0x7F shl 7) or (v and 0x7F)

    private fun int32(b: ByteArray, i: Int): Int =
        ((b[i].toInt() and 0xFF) shl 24) or ((b[i + 1].toInt() and 0xFF) shl 16) or
                ((b[i + 2].toInt() and 0xFF) shl 8) or (b[i + 3].toInt() and 0xFF)

    private fun u24(b: ByteArray, i: Int): Int =
        ((b[i].toInt() and 0xFF) shl 16) or ((b[i + 1].toInt() and 0xFF) shl 8) or (b[i + 2].toInt() and 0xFF)

    // --- FLAC : commentaires Vorbis -----------------------------------------

    private fun readFlac(data: DataInputStream): String? {
        while (true) {
            val header = data.readInt()                        // 1 octet (dernier bloc + type) + 3 octets de longueur
            val last = (header ushr 31) == 1
            val type = (header ushr 24) and 0x7F
            val length = header and 0xFFFFFF

            if (type == 4) {                                   // VORBIS_COMMENT
                val block = ByteArray(length)
                data.readFully(block)
                return parseVorbisComments(block)
            }
            skipFully(data, length)                            // pochette, tables de recherche, etc.
            if (last) return null
        }
    }

    private fun parseVorbisComments(block: ByteArray): String? {
        val buffer = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN)
        if (buffer.remaining() < 4) return null
        val vendorLength = buffer.int
        if (vendorLength < 0 || vendorLength > buffer.remaining()) return null
        buffer.position(buffer.position() + vendorLength)
        if (buffer.remaining() < 4) return null
        val count = buffer.int

        val keys = setOf("LYRICS", "UNSYNCEDLYRICS", "SYNCEDLYRICS")
        repeat(count) {
            if (buffer.remaining() < 4) return null
            val length = buffer.int
            if (length < 0 || length > buffer.remaining()) return null
            val bytes = ByteArray(length)
            buffer.get(bytes)
            val entry = String(bytes, Charsets.UTF_8)
            val separator = entry.indexOf('=')
            if (separator > 0 && entry.substring(0, separator).uppercase() in keys) {
                val value = entry.substring(separator + 1).trim()
                if (value.isNotBlank()) return value
            }
        }
        return null
    }

    private fun skipFully(input: DataInputStream, count: Int) {
        var left = count
        while (left > 0) {
            val skipped = input.skipBytes(left)
            if (skipped > 0) {
                left -= skipped
            } else {
                if (input.read() < 0) throw EOFException()
                left -= 1
            }
        }
    }
}
```

## 7. `data/repository/LyricsRepository.kt`

```kotlin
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
```

## 8. `MusicApp.kt` (remplace le fichier)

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

    val lyricsRepository by lazy { LyricsRepository(database.lyricsDao(), this) }

    val queueStore by lazy { QueueStore(database.queueDao(), this) }

    val playerConnection by lazy { PlayerConnection(this) }
}
```

## 9. `ui/nowplaying/PlayerViewModel.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.ui.nowplaying

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.data.local.LyricsEntity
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
    fun lyricsFlow(songId: Long): Flow<LyricsEntity?> = lyricsRepository.observe(songId)

    fun loadLyrics(songId: Long, force: Boolean = false) {
        viewModelScope.launch { lyricsRepository.discover(songId, force) }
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

## 10. `ui/nowplaying/LyricsPanel.kt` (nouveau)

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

    // À l'ouverture et à chaque changement de morceau : recherche des paroles locales
    LaunchedEffect(songId) {
        if (songId != null) viewModel.loadLyrics(songId)
    }

    val parsed = remember(entity?.text) {
        entity?.text
            ?.takeIf { it.isNotBlank() }
            ?.let { LrcParser.parse(it) }
            ?.takeIf { it.lines.isNotEmpty() }
    }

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
            songId == null || entity == null ->
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = accent)

            parsed == null -> EmptyLyrics(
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

        if (songId != null && entity != null) {
            Box(modifier = Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Options des paroles")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Source : " + sourceLabel(entity?.source)) },
                        onClick = {},
                        enabled = false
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
            initial = entity?.text.orEmpty(),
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

    // Position de lecture relue 6 à 7 fois par seconde pendant la lecture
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

    // La ligne en cours reste au premier tiers de la zone, sauf si on est en train de faire défiler à la main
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
                    .clickable { onSeek(line.timeMs) }       // un toucher saute à cette ligne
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
// Aucune parole
// ---------------------------------------------------------------------------

@Composable
private fun EmptyLyrics(onImport: () -> Unit, onPaste: () -> Unit, modifier: Modifier = Modifier) {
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
            text = "Importe un fichier .lrc ou colle les paroles.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp, bottom = 14.dp)
        )
        FilledTonalButton(onClick = onImport) { Text("Importer un .lrc") }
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
    LyricsRepository.SOURCE_IMPORT -> "fichier importé"
    LyricsRepository.SOURCE_MANUAL -> "saisie manuelle"
    else -> "aucune"
}
```

## 11. `ui/nowplaying/NowPlayingScreen.kt` (remplace le fichier)

Même écran qu'au jalon 12, avec la pastille **Paroles** qui échange la pochette contre le panneau de paroles (en portrait, le panneau prend toute la largeur ; en paysage, il prend la place de la pochette).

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
    modifier: Modifier = Modifier,
    viewModel: PlayerViewModel = viewModel(factory = PlayerViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showLyrics by rememberSaveable { mutableStateOf(false) }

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
        onOpenQueue = { showQueue = true }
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
                            onOpenArtist = onOpenArtist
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
                        onOpenArtist = onOpenArtist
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
    onOpenArtist: (String) -> Unit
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
    val onOpenQueue: () -> Unit
)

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

        // Pastilles « Paroles » et « File d'attente »
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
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
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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

---

## Test

1. **Run** (sans désinstaller). Au premier lancement, Room applique la migration : favoris, playlists et historique sont toujours là.
2. **Test le plus rapide, sans fichier** : lance un morceau, ouvre l'écran de lecture, touche **Paroles**. La pochette est remplacée par le panneau, avec « Pas de paroles pour ce morceau ». Touche **Coller les paroles** et colle ce texte (adapte les temps à la durée de ton morceau) :
   ```
   [00:00.00]Première ligne
   [00:05.00]Deuxième ligne
   [00:10.00]Troisième ligne
   [00:15.00]Quatrième ligne
   [00:20.00]Cinquième ligne
   ```
   Enregistre : la ligne en cours devient colorée et en gras, et la liste défile toute seule. Touche une ligne : le morceau saute à ce moment. Avance la barre de progression : la ligne en cours suit.
3. **Paroles simples** : colle du texte sans horodatage : il s'affiche en texte normal, défilable, sans mise en évidence.
4. **Importer un .lrc** : crée un fichier texte `test.lrc` (sur le PC ou avec une application de notes), copie-le sur le téléphone, puis menu ⋮ du panneau → « Importer un fichier .lrc » → choisis-le dans le sélecteur.
5. **Tags** : si tu as un MP3 ou un FLAC qui contient des paroles dans ses tags, lance-le et ouvre les paroles : elles apparaissent toutes seules, avec « Source : tags du fichier » dans le menu ⋮.
6. **Fichier voisin** (surtout Android 9 et moins) : place `NomDuMorceau.lrc` à côté du morceau, puis menu ⋮ → « Rechercher à nouveau ».
7. **Changement de morceau** avec le panneau ouvert : les paroles du nouveau morceau se chargent.
8. **Mémoire** : ferme et rouvre l'app, rouvre les paroles du même morceau : elles sont déjà là.
9. **Supprimer** (menu ⋮) : le panneau redevient vide, et les paroles ne reviennent pas toutes seules.
10. **Rotation et tablette** : en paysage le panneau prend la place de la pochette. Avec un texte agrandi, tout reste lisible.

## Si ça ne marche pas

- **Crash au démarrage « Migration didn't properly handle: lyrics »** : la table créée par la migration ne correspond pas à l'entité. Compare avec l'étape 3. En dernier recours en développement, désinstalle l'app.
- **Crash « A migration from 3 to 4 was required but not found »** : `MIGRATION_3_4` manque dans `addMigrations(...)` de `MusicApp.kt`.
- **`Unresolved reference: Lyrics`** (icône) : vérifie la dépendance `material-icons-extended` (jalon 5).
- **`Unresolved reference: Upsert`** dans `LibraryDaos.kt` : ajoute `import androidx.room.Upsert`.
- **Les paroles intégrées ne sont pas trouvées** : le fichier n'est pas un MP3 ou un FLAC, ou ses paroles sont dans un format non géré (M4A, OGG). Utilise l'import ou la saisie. Si tu veux que je gère un autre format, dis-moi lequel.
- **Le défilement saute ou ne suit pas** : dis-moi si c'est au changement de ligne ou quand tu fais défiler à la main. Le défilement automatique est volontairement suspendu pendant que tu fais défiler toi-même.
- **Les paroles sont décalées par rapport à la musique** : le fichier `.lrc` a peut-être une balise `[offset:...]` ou des temps différents de ta version du morceau.
- **Caractères bizarres dans les paroles** : le fichier `.lrc` n'est pas en UTF-8. Ouvre-le dans un éditeur, enregistre-le en UTF-8, et réimporte-le.
- **Autre erreur** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté. La lecture des tags (`LyricsSources.kt`) est la partie la moins évidente à vérifier sans fichiers de test : si un de tes MP3 ou FLAC contient des paroles et n'est pas reconnu, dis-moi son format et son origine.

## Après le test

```
git add .
git commit -m "Jalon 13 : paroles locales (lrc, tags, import, saisie) avec affichage synchronisé"
git tag v0.13
git push --tags
git push
```

## Prochain jalon

Le **jalon 14** ajoute la **recherche des paroles en ligne** (service gratuit LRCLIB, avec les paroles synchronisées) : demande de la permission internet, option dans les réglages pour l'activer ou la couper, et mise en cache dans la base de données pour que tout reste utilisable hors ligne ensuite. Il vient avec un écran **Réglages** (thème clair, sombre ou automatique, régénérer le mix, relancer l'analyse, paroles en ligne, à propos).
