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