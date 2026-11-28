package com.stevendevlife.musicplayer.ui.theme.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration

enum class WidthClass { Compact, Medium, Expanded }

@Immutable
data class LayoutInfo(
    val widthClass: WidthClass,
    /** True : barre de navigation sur le côté (tablette, pliable, téléphone en paysage). */
    val useRail: Boolean
)

/** Seuils standards d'Android : < 600 dp compact, < 840 dp medium, sinon expanded. */
@Composable
fun rememberLayoutInfo(): LayoutInfo {
    val config = LocalConfiguration.current
    val width = config.screenWidthDp
    val height = config.screenHeightDp
    return remember(width, height) {
        LayoutInfo(
            widthClass = when {
                width < 600 -> WidthClass.Compact
                width < 840 -> WidthClass.Medium
                else -> WidthClass.Expanded
            },
            // Un téléphone en paysage est large, mais bas : la barre du bas prendrait trop de place
            useRail = width >= 600 || height < 480
        )
    }
}