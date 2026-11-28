package com.stevendevlife.musicplayer.ui.theme.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Disque vinyle : halo orange, sillons, reflets, étiquette crème et point central. */
@Composable
fun VinylRecord(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary

    Canvas(modifier = modifier.aspectRatio(1f)) {
        val radius = size.minDimension / 2f
        val groove = 4.dp.toPx()
        val strokeWidth = 1.dp.toPx()

        // Halo
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.20f), Color.Transparent),
                radius = radius
            ),
            radius = radius
        )

        // Disque (légèrement plus petit que le halo)
        val disc = radius * 0.86f
        drawCircle(Color(0xFF0E0E10), radius = disc)

        // Sillons
        var r = disc * 0.45f
        while (r < disc * 0.98f) {
            drawCircle(Color.White.copy(alpha = 0.05f), radius = r, style = Stroke(width = strokeWidth))
            r += groove
        }

        // Reflets (deux secteurs opposés)
        val topLeft = Offset(center.x - disc, center.y - disc)
        val discSize = Size(disc * 2, disc * 2)
        drawArc(Color.White.copy(alpha = 0.06f), -70f, 30f, true, topLeft, discSize)
        drawArc(Color.White.copy(alpha = 0.06f), 110f, 30f, true, topLeft, discSize)

        // Étiquette et point central
        drawCircle(Color(0xFFFFF6EE), radius = disc * 0.38f)
        drawCircle(primary, radius = disc * 0.12f)
    }
}