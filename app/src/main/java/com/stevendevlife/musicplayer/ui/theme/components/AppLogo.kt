package com.stevendevlife.musicplayer.ui.theme.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Petit disque : le logo de l'app (provisoire, avant l'icône définitive). */
@Composable
fun AppLogo(modifier: Modifier = Modifier, size: Dp = 28.dp) {
    Box(
        modifier = modifier
            .size(size)
            .background(Color(0xFFFFF6EE), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .size(size * 0.33f)
                .background(MaterialTheme.colorScheme.primary, CircleShape)
        )
    }
}