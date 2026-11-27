package com.stevendevlife.musicplayer.player

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.stevendevlife.musicplayer.data.media.ArtworkLoader
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class ArtworkBitmapLoader(private val context: Context) : BitmapLoader {

    private val executor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val fallback = DataSourceBitmapLoader(context)

    override fun supportsMimeType(mimeType: String): Boolean = fallback.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        fallback.decodeBitmap(data)

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val songId = songIdOrNull(uri) ?: return fallback.loadBitmap(uri)
        return executor.submit(Callable {
            ArtworkLoader.loadBlocking(context, songId, 0L, 512)
                ?: throw IOException("Pas de pochette pour ce morceau")
        })
    }

    // content://media/external/audio/media/<id> -> <id>
    private fun songIdOrNull(uri: Uri): Long? =
        if (uri.scheme == "content" && uri.authority == "media") {
            runCatching { ContentUris.parseId(uri) }.getOrNull()
        } else null
}