package com.stevendevlife.musicplayer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFB8A3C),
    onPrimary = Color(0xFF1A0E05),
    primaryContainer = Color(0xFF4A2A0F),
    onPrimaryContainer = Color(0xFFFFDCC2),
    secondary = Color(0xFFE4BEA6),
    onSecondary = Color(0xFF3A2A1E),
    tertiary = Color(0xFF5CC9B9),
    onTertiary = Color(0xFF0B2B27),
    background = Color(0xFF0B0B0C),
    onBackground = Color(0xFFF5F2EE),
    surface = Color(0xFF0B0B0C),
    onSurface = Color(0xFFF5F2EE),
    surfaceVariant = Color(0xFF1E1E21),
    onSurfaceVariant = Color(0xFFA9A4AE),
    surfaceContainerLowest = Color(0xFF070708),
    surfaceContainerLow = Color(0xFF111113),
    surfaceContainer = Color(0xFF141416),
    surfaceContainerHigh = Color(0xFF1A1A1D),
    surfaceContainerHighest = Color(0xFF1E1E21),
    outline = Color(0xFF6B6B72),
    outlineVariant = Color(0xFF2A2A2E)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFB34C00),          // orange foncé : texte blanc lisible dessus
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCC2),
    onPrimaryContainer = Color(0xFF3B1800),
    secondary = Color(0xFF765845),
    onSecondary = Color(0xFFFFFFFF),
    tertiary = Color(0xFF006B5F),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFFFF8F4),
    onBackground = Color(0xFF1D1B19),
    surface = Color(0xFFFFF8F4),
    onSurface = Color(0xFF1D1B19),
    surfaceVariant = Color(0xFFF4DED2),
    onSurfaceVariant = Color(0xFF52443B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFF1E8),
    surfaceContainer = Color(0xFFFBEBE0),
    surfaceContainerHigh = Color(0xFFF5E5D9),
    surfaceContainerHighest = Color(0xFFEFDFD3),
    outline = Color(0xFF85746A),
    outlineVariant = Color(0xFFD8C2B6)
)

@Composable
fun MusicPlayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content
    )
}