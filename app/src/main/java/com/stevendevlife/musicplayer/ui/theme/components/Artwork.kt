package com.stevendevlife.musicplayer.ui.theme.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.palette.graphics.Palette
import com.stevendevlife.musicplayer.data.media.ArtworkLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Charge la pochette (cache d'abord, disque ensuite). Renvoie null tant qu'elle n'est pas prête. */
@Composable
fun rememberArtwork(songId: Long?, albumId: Long, sizePx: Int): Bitmap? {
    val context = LocalContext.current.applicationContext
    val bitmap by produceState<Bitmap?>(initialValue = null, songId, albumId, sizePx) {
        // On repart du cache (ou de rien) pour ne pas afficher la pochette du morceau précédent
        value = songId?.let { ArtworkLoader.peek(it, albumId, sizePx) }
        if (value == null && songId != null) {
            value = ArtworkLoader.load(context, songId, albumId, sizePx)
        }
    }
    return bitmap
}

/** Couleur dominante de la pochette ([fallback] si absente ou illisible). */
@Composable
fun rememberAccentColor(bitmap: Bitmap?, fallback: Color): Color {
    val color by produceState(initialValue = fallback, bitmap, fallback) {
        value = if (bitmap == null) {
            fallback
        } else {
            withContext(Dispatchers.Default) {
                val palette = Palette.from(bitmap).maximumColorCount(16).generate()
                val rgb = (palette.vibrantSwatch ?: palette.mutedSwatch ?: palette.dominantSwatch)?.rgb
                if (rgb != null) Color(rgb) else fallback
            }
        }
    }
    return color
}

/** Affiche un bitmap en carré arrondi, ou une icône de note si [bitmap] est null. */
@Composable
fun ArtworkImage(
    bitmap: Bitmap?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Raccourci : charge et affiche la pochette d'un morceau. */
@Composable
fun Artwork(
    songId: Long?,
    albumId: Long,
    sizePx: Int,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp
) {
    ArtworkImage(rememberArtwork(songId, albumId, sizePx), modifier, cornerRadius)
}