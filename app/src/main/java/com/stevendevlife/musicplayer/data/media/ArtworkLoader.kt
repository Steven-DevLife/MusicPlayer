package com.stevendevlife.musicplayer.data.media

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

object ArtworkLoader {

    // Cache mémoire : 1/8 de la mémoire disponible pour l'app, mesuré en Ko
    private val cache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    // Morceaux dont on sait qu'ils n'ont pas de pochette (évite de réessayer en boucle)
    private val missing = ConcurrentHashMap.newKeySet<String>()

    private fun albumKey(albumId: Long, sizePx: Int) = "a:$albumId:$sizePx"
    private fun songKey(songId: Long, sizePx: Int) = "s:$songId:$sizePx"

    /** Lecture instantanée du cache uniquement (aucun accès disque). */
    fun peek(songId: Long, albumId: Long, sizePx: Int): Bitmap? =
        (if (albumId > 0) cache.get(albumKey(albumId, sizePx)) else null)
            ?: cache.get(songKey(songId, sizePx))

    suspend fun load(context: Context, songId: Long, albumId: Long, sizePx: Int): Bitmap? =
        withContext(Dispatchers.IO) { loadBlocking(context, songId, albumId, sizePx) }

    /** Version bloquante : à appeler depuis un thread d'arrière-plan uniquement. */
    fun loadBlocking(context: Context, songId: Long, albumId: Long, sizePx: Int): Bitmap? {
        peek(songId, albumId, sizePx)?.let { return it }
        if (songKey(songId, sizePx) in missing) return null

        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId)
        val bitmap = try {
            if (Build.VERSION.SDK_INT >= 29) {
                context.contentResolver.loadThumbnail(uri, Size(sizePx, sizePx), null)
            } else {
                loadEmbedded(context, uri, sizePx)
            }?.toSoftware()
        } catch (e: Exception) {
            null
        }

        if (bitmap == null) {
            missing.add(songKey(songId, sizePx))
        } else {
            // Les morceaux d'un même album partagent la pochette quand l'album est connu
            cache.put(if (albumId > 0) albumKey(albumId, sizePx) else songKey(songId, sizePx), bitmap)
        }
        return bitmap
    }

    // Android 8-9 : pochette intégrée au fichier audio
    private fun loadEmbedded(context: Context, uri: android.net.Uri, sizePx: Int): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture?.let { decodeSampled(it, sizePx) }
        } finally {
            retriever.release()
        }
    }

    private fun decodeSampled(data: ByteArray, targetPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetPx && bounds.outHeight / (sample * 2) >= targetPx) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(data, 0, data.size, options)
    }

    // Palette ne sait pas lire les bitmaps « matériels » : on les convertit
    private fun Bitmap.toSoftware(): Bitmap =
        if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) ?: this else this
}