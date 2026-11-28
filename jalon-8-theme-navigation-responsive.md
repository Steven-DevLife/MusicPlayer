# Jalon 8 : thème, navigation à 4 onglets et responsive

Réponse à tes questions :
- **Oui**, les maquettes sont en mode sombre. Le **mode clair est codé directement** dans ce jalon (palette chaude, orange foncé pour garder un bon contraste). Il suit le réglage clair/sombre du téléphone. Un choix manuel viendra avec l'écran Réglages.
- **On continue sur le code existant** : la base de données, le service de lecture, la recherche, les playlists et les favoris ne changent pas. Seule l'interface est restructurée.
- **Responsive** : dès ce jalon, l'app s'adapte à la taille de l'écran.

## Ce que ce jalon met en place

1. **Thème** : couleurs sombre et claire, police Plus Jakarta Sans, mini-player teinté par la pochette.
2. **Navigation** : les 4 onglets de la maquette (Accueil, Bibliothèque, Playlists, Recherche) avec Navigation Compose. Les pages de détail (une playlist, les favoris) s'ouvrent par-dessus l'onglet Playlists, et le bouton Retour fonctionne comme attendu.
3. **Responsive** :
   - **téléphone en portrait** : barre de navigation en bas, mini-player juste au-dessus ;
   - **tablette, pliable ou téléphone en paysage** : la barre passe sur le côté (« rail »), le mini-player se place en bas du contenu ;
   - le contenu est limité à une largeur lisible (840 dp) et centré sur les grands écrans ;
   - la grille des playlists ajuste son nombre de colonnes selon la largeur ;
   - le clavier masque la barre du bas (la recherche garde toute la place) ;
   - tout est en `sp` / `dp` flexibles : les grandes tailles de texte du système sont respectées.
4. **Écrans** : Bibliothèque (liste des morceaux), Playlists (Favoris épinglés + grille de tuiles pastel), Recherche (champ + résultats), détail d'une playlist et des favoris. **Accueil** n'est qu'un écran provisoire, il arrive au jalon 10.

## Ce qui n'est pas dans ce jalon (prévu ensuite)

| Jalon | Contenu |
|---|---|
| 9 | Premier lancement : Bienvenue, Autorisation, Analyse |
| 10 | Accueil (cassette « Mix du jour », récemment joués, favoris) |
| 11 | Bibliothèque : Albums, Artistes, Dossiers + pages de détail |
| 12 | Écran de lecture refait (maquette) + version paysage/tablette + panneau « File d'attente » |
| 13+ | Paroles, Réglages (thème manuel), égaliseur... |

L'écran de lecture garde donc son ancien design pour l'instant, avec un fond adapté au nouveau thème.

---

## Fichiers concernés

| Fichier | Action |
|---|---|
| `libs.versions.toml` + `app/build.gradle.kts` | dépendance Navigation |
| `res/font/` | 2 fichiers de police |
| `ui/theme/Color.kt`, `Theme.kt`, `Type.kt` | remplacer |
| `ui/app/Destination.kt` | créer (nouveau package `app`) |
| `ui/app/LayoutInfo.kt` | créer |
| `ui/app/MusicPlayerApp.kt` | créer |
| `ui/components/AppLogo.kt` | créer |
| `ui/components/ScreenHeader.kt` | créer |
| `ui/library/MiniPlayer.kt` | remplacer |
| `ui/library/LibraryScreen.kt` | remplacer |
| `ui/home/HomeScreen.kt` | créer (nouveau package `home`) |
| `ui/playlists/PlaylistsScreen.kt` | créer (nouveau package `playlists`) |
| `ui/search/SearchScreen.kt` | créer (nouveau package `search`) |
| `MainActivity.kt` | remplacer |

**Pas besoin de désinstaller l'app** (la base de données ne change pas).

---

## 0. Préparatifs

### Dépendance Navigation

Dans `gradle/libs.versions.toml` :

```toml
[versions]
navigation = "X.Y.Z"       # dernière version stable de Navigation Compose

[libraries]
androidx-navigation-compose = { module = "androidx.navigation:navigation-compose", version.ref = "navigation" }
```

Dans `app/build.gradle.kts` :

```kotlin
implementation(libs.androidx.navigation.compose)
```

Puis **Sync Now**.

### Police Plus Jakarta Sans

La police est embarquée dans l'app (elle ne dépend pas de Google Play Services, absent de certains téléphones, et marche hors ligne).

1. Va sur fonts.google.com, cherche « Plus Jakarta Sans », clique **Download family**. Elle est sous licence libre (OFL).
2. Dans le dossier téléchargé, prends deux fichiers (souvent dans un sous-dossier `static`) : `PlusJakartaSans-Medium.ttf` et `PlusJakartaSans-Bold.ttf`.
3. Renomme-les **en minuscules avec des underscores** (obligatoire pour Android) : `plus_jakarta_sans_medium.ttf` et `plus_jakarta_sans_bold.ttf`.
4. Dans Android Studio : clic droit sur `app/src/main/res` → *New* → *Android Resource Directory* → *Resource type* : `font` → OK. Copie les deux fichiers dans ce dossier `font`.

Si tu veux avancer sans la police pour l'instant, remplace dans `Type.kt` la définition de `PlusJakartaSans` par `val PlusJakartaSans = FontFamily.Default` et supprime les imports `Font` et `R`.

---

## 1. `ui/theme/Color.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.ui.theme

import androidx.compose.ui.graphics.Color

/** Orange de la marque. Sur fond clair on utilise une version plus foncée (voir Theme.kt) pour garder un bon contraste. */
val BrandOrange = Color(0xFFFB8A3C)

/** Couleurs pastel des tuiles de playlists. */
val PastelPalette = listOf(
    Color(0xFF7FCBBE),   // menthe
    Color(0xFFFF9E5E),   // orange
    Color(0xFFB7A3F4),   // violet
    Color(0xFFCDB873),   // moutarde
    Color(0xFFF9B8CE),   // rose
    Color(0xFF5CC9B9)    // turquoise
)
```

## 2. `ui/theme/Type.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.stevendevlife.musicplayer.R

val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold)
)

private val base = Typography()

val AppTypography = Typography(
    displayLarge = base.displayLarge.copy(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold),
    displayMedium = base.displayMedium.copy(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold),
    displaySmall = base.displaySmall.copy(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold),
    headlineLarge = base.headlineLarge.copy(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold),
    headlineMedium = base.headlineMedium.copy(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold),
    titleSmall = base.titleSmall.copy(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold),
    bodyLarge = base.bodyLarge.copy(fontFamily = PlusJakartaSans),
    bodyMedium = base.bodyMedium.copy(fontFamily = PlusJakartaSans),
    bodySmall = base.bodySmall.copy(fontFamily = PlusJakartaSans),
    labelLarge = base.labelLarge.copy(fontFamily = PlusJakartaSans, fontWeight = FontWeight.Bold),
    labelMedium = base.labelMedium.copy(fontFamily = PlusJakartaSans),
    labelSmall = base.labelSmall.copy(fontFamily = PlusJakartaSans)
)
```

## 3. `ui/theme/Theme.kt` (remplace le fichier)

```kotlin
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
```

Le thème n'utilise plus les couleurs dynamiques d'Android 12 : l'identité visuelle de l'app reste la même sur tous les téléphones.

---

## 4. `ui/app/Destination.kt` (nouveau package `app`)

```kotlin
package com.stevendevlife.musicplayer.ui.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.ui.graphics.vector.ImageVector

/** Les 4 onglets de la barre de navigation. */
enum class Destination(val route: String, val label: String, val icon: ImageVector) {
    Home("home", "Accueil", Icons.Rounded.Home),
    Library("library", "Bibliothèque", Icons.Rounded.LibraryMusic),
    Playlists("playlists", "Playlists", Icons.AutoMirrored.Rounded.QueueMusic),
    Search("search", "Recherche", Icons.Rounded.Search)
}

// Pages de détail (ouvertes par-dessus un onglet)
const val ROUTE_FAVORITES = "favorites"
const val ROUTE_PLAYLIST = "playlist/{id}"
fun playlistRoute(id: Long) = "playlist/$id"
```

## 5. `ui/app/LayoutInfo.kt`

```kotlin
package com.stevendevlife.musicplayer.ui.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration

enum class WidthClass { Compact, Medium, Expanded }

@Immutable
data class LayoutInfo(
    val widthClass: WidthClass,
    /** true : barre de navigation sur le côté (tablette, pliable, téléphone en paysage). */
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
            // Un téléphone en paysage est large mais bas : la barre du bas prendrait trop de place
            useRail = width >= 600 || height < 480
        )
    }
}
```

## 6. `ui/components/AppLogo.kt`

```kotlin
package com.stevendevlife.musicplayer.ui.components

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
```

## 7. `ui/components/ScreenHeader.kt`

```kotlin
package com.stevendevlife.musicplayer.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** En-tête commun des écrans d'onglet : grand titre, sous-titre optionnel, action à droite. */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        trailing()
    }
}
```

## 8. `ui/library/MiniPlayer.kt` (remplace le fichier)

Carte arrondie qui flotte au-dessus de la barre, teintée par la couleur de la pochette (comme dans la maquette). Le bouton « précédent » disparaît ici, comme dans la maquette : il reste dans l'écran de lecture.

```kotlin
package com.stevendevlife.musicplayer.ui.library

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.stevendevlife.musicplayer.player.PlayerUiState
import com.stevendevlife.musicplayer.ui.components.ArtworkImage
import com.stevendevlife.musicplayer.ui.components.rememberAccentColor
import com.stevendevlife.musicplayer.ui.components.rememberArtwork

@Composable
fun MiniPlayer(
    state: PlayerUiState,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val artwork = rememberArtwork(state.mediaId?.toLongOrNull(), state.albumId, sizePx = 128)
    val accent = rememberAccentColor(artwork, MaterialTheme.colorScheme.primary)
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val container by animateColorAsState(
        targetValue = accent.copy(alpha = 0.35f).compositeOver(base),
        animationSpec = tween(500),
        label = "miniPlayerColor"
    )

    Surface(
        color = container,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 60.dp)
                .padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onOpen)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ArtworkImage(bitmap = artwork, modifier = Modifier.size(44.dp))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title ?: "",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = state.artist ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onPlayPause) {
                Icon(
                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Lecture",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = onNext) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Suivant",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
```

## 9. `ui/library/LibraryScreen.kt` (remplace le fichier)

L'écran Bibliothèque ne contient plus que la liste des morceaux. Les permissions, la navigation, les dialogues et le mini-player sont maintenant gérés par la coque de l'app (étape 13). Les chips Albums, Artistes et Dossiers viendront au jalon 11.

```kotlin
package com.stevendevlife.musicplayer.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.components.ScreenHeader

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Bibliothèque",
            subtitle = if (songs.size <= 1) "${songs.size} morceau" else "${songs.size} morceaux"
        )
        if (viewModel.isScanning) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        SongList(
            songs = songs,
            currentMediaId = playerState.mediaId,
            favoriteIds = favoriteIds,
            emptyMessage = if (viewModel.isScanning) "Analyse en cours…"
                           else "Aucune musique trouvée sur cet appareil",
            onPlay = { viewModel.playFrom(songs, it) },
            onToggleFavorite = viewModel::toggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            modifier = Modifier.weight(1f)
        )
    }
}
```

## 10. `ui/home/HomeScreen.kt` (nouveau package `home`, écran provisoire)

```kotlin
package com.stevendevlife.musicplayer.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.stevendevlife.musicplayer.ui.components.AppLogo

@Composable
fun HomeScreen(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            AppLogo()
            Spacer(Modifier.width(10.dp))
            Text("MusicPlayer", style = MaterialTheme.typography.titleLarge)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "L'accueil arrive au prochain jalon.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}
```

## 11. `ui/playlists/PlaylistsScreen.kt` (nouveau package `playlists`)

Contient 3 écrans : la liste des playlists, les favoris, et le détail d'une playlist.

```kotlin
package com.stevendevlife.musicplayer.ui.playlists

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.local.PlaylistWithCount
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.components.ScreenHeader
import com.stevendevlife.musicplayer.ui.library.LibraryViewModel
import com.stevendevlife.musicplayer.ui.library.SongList
import com.stevendevlife.musicplayer.ui.theme.PastelPalette

// ---------------------------------------------------------------------------
// Onglet Playlists
// ---------------------------------------------------------------------------

@Composable
fun PlaylistsScreen(
    viewModel: LibraryViewModel,
    onOpenPlaylist: (Long) -> Unit,
    onOpenFavorites: () -> Unit,
    onCreatePlaylist: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val favorites by viewModel.favoriteSongs.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Playlists",
            trailing = {
                FilledTonalButton(onClick = onCreatePlaylist) { Text("Nouvelle") }
            }
        )

        // Le nombre de colonnes s'adapte à la largeur : 2 sur téléphone, plus sur tablette
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.weight(1f)
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                FavoritesRow(count = favorites.size, onClick = onOpenFavorites)
            }

            if (playlists.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = "Aucune playlist pour l'instant. Crée-en une avec le bouton « Nouvelle ».",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
            }

            items(playlists, key = { it.id }) { playlist ->
                PlaylistTile(
                    playlist = playlist,
                    color = PastelPalette[(playlist.id % PastelPalette.size).toInt()],
                    onClick = { onOpenPlaylist(playlist.id) }
                )
            }
        }
    }
}

@Composable
private fun FavoritesRow(count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(Color(0xFFF9B8CE), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Favorite, contentDescription = null, tint = Color(0xFF5A1A35))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text("Favoris", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Liste automatique · " + if (count <= 1) "$count morceau" else "$count morceaux",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PlaylistTile(playlist: PlaylistWithCount, color: Color, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(color)
        ) {
            // Motif « disque » de la maquette
            drawCircle(Color.White.copy(alpha = 0.35f), radius = size.minDimension * 0.28f)
            drawCircle(Color.White, radius = size.minDimension * 0.05f)
        }
        Text(
            text = playlist.name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp)
        )
        Text(
            text = if (playlist.songCount <= 1) "${playlist.songCount} morceau"
                   else "${playlist.songCount} morceaux",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ---------------------------------------------------------------------------
// Détail : favoris
// ---------------------------------------------------------------------------

@Composable
fun FavoritesScreen(
    viewModel: LibraryViewModel,
    onBack: () -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val songs by viewModel.favoriteSongs.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        DetailHeader(
            title = "Favoris",
            subtitle = if (songs.size <= 1) "${songs.size} morceau" else "${songs.size} morceaux",
            onBack = onBack
        )
        SongList(
            songs = songs,
            currentMediaId = playerState.mediaId,
            favoriteIds = favoriteIds,
            emptyMessage = "Aucun favori. Touche le cœur d'un morceau pour l'ajouter ici.",
            onPlay = { viewModel.playFrom(songs, it) },
            onToggleFavorite = viewModel::toggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            modifier = Modifier.weight(1f)
        )
    }
}

// ---------------------------------------------------------------------------
// Détail : une playlist
// ---------------------------------------------------------------------------

@Composable
fun PlaylistDetailScreen(
    viewModel: LibraryViewModel,
    playlistId: Long,
    onBack: () -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val songs by remember(playlistId) { viewModel.observePlaylistSongs(playlistId) }
        .collectAsStateWithLifecycle(initialValue = emptyList())

    val playlist = playlists.firstOrNull { it.id == playlistId }
    var confirmDelete by remember { mutableStateOf(false) }

    // Si la playlist disparaît (suppression), on revient en arrière.
    // « seen » évite de repartir à l'ouverture, avant que la liste soit chargée.
    var seen by remember { mutableStateOf(false) }
    LaunchedEffect(playlist) {
        if (playlist != null) seen = true else if (seen) onBack()
    }

    Column(modifier = modifier.fillMaxSize()) {
        DetailHeader(
            title = playlist?.name ?: "",
            subtitle = if (songs.size <= 1) "${songs.size} morceau" else "${songs.size} morceaux",
            onBack = onBack,
            trailing = {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Supprimer la playlist")
                }
            }
        )
        SongList(
            songs = songs,
            currentMediaId = playerState.mediaId,
            favoriteIds = favoriteIds,
            emptyMessage = "Cette playlist est vide. Utilise le menu ⋮ d'un morceau pour l'y ajouter.",
            onPlay = { viewModel.playFrom(songs, it) },
            onToggleFavorite = viewModel::toggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            onRemoveFromPlaylist = { viewModel.removeFromPlaylist(playlistId, it.id) },
            modifier = Modifier.weight(1f)
        )
    }

    if (confirmDelete && playlist != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer la playlist ?") },
            text = { Text("« ${playlist.name} » sera supprimée. Tes morceaux ne sont pas effacés.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deletePlaylist(playlistId)
                    confirmDelete = false
                }) { Text("Supprimer") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Annuler") }
            }
        )
    }
}

@Composable
private fun DetailHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    trailing: @Composable () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        trailing()
    }
}
```

## 12. `ui/search/SearchScreen.kt` (nouveau package `search`)

```kotlin
package com.stevendevlife.musicplayer.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.library.LibraryViewModel
import com.stevendevlife.musicplayer.ui.library.SearchField
import com.stevendevlife.musicplayer.ui.library.SongList

@Composable
fun SearchScreen(
    viewModel: LibraryViewModel,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val searchResult by viewModel.searchResult.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val query = viewModel.searchQuery

    Column(modifier = modifier.fillMaxSize()) {
        SearchField(
            value = query,
            onValueChange = viewModel::onSearchQueryChange,
            modifier = Modifier.padding(top = 8.dp)
        )

        if (query.isBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Cherche par titre, artiste, album ou dossier.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            val ready = searchResult.query == query
            if (ready && searchResult.songs.isNotEmpty()) {
                Text(
                    text = "${searchResult.songs.size} résultat(s)",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }
            SongList(
                songs = searchResult.songs,
                currentMediaId = playerState.mediaId,
                favoriteIds = favoriteIds,
                showFolder = true,
                emptyMessage = if (ready) "Aucun résultat pour « ${query.trim()} »" else "Recherche…",
                onPlay = {
                    focusManager.clearFocus()
                    viewModel.playFrom(searchResult.songs, it)
                },
                onToggleFavorite = viewModel::toggleFavorite,
                onAddToPlaylist = onAddToPlaylist,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
```

## 13. `ui/app/MusicPlayerApp.kt` : la coque de l'app

C'est le fichier central : permissions, navigation, barre du bas ou rail, mini-player, dialogues de playlist, et superposition de l'écran de lecture.

```kotlin
package com.stevendevlife.musicplayer.ui.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.getBottom
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.stevendevlife.musicplayer.ui.components.AppLogo
import com.stevendevlife.musicplayer.ui.home.HomeScreen
import com.stevendevlife.musicplayer.ui.library.AddToPlaylistDialog
import com.stevendevlife.musicplayer.ui.library.LibraryScreen
import com.stevendevlife.musicplayer.ui.library.LibraryViewModel
import com.stevendevlife.musicplayer.ui.library.MiniPlayer
import com.stevendevlife.musicplayer.ui.library.NewPlaylistDialog
import com.stevendevlife.musicplayer.ui.nowplaying.NowPlayingScreen
import com.stevendevlife.musicplayer.ui.playlists.FavoritesScreen
import com.stevendevlife.musicplayer.ui.playlists.PlaylistDetailScreen
import com.stevendevlife.musicplayer.ui.playlists.PlaylistsScreen
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.search.SearchScreen

private val audioPermission =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

/** Largeur maximale du contenu : au-delà, les listes seraient trop étirées sur tablette. */
private val MaxContentWidth = 840.dp

@Composable
fun MusicPlayerApp() {
    val context = LocalContext.current
    // Un seul ViewModel pour toute l'app (lié à l'activité, pas à un onglet)
    val libraryVm: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory)
    val playerState by libraryVm.playerState.collectAsStateWithLifecycle()
    val playlists by libraryVm.playlists.collectAsStateWithLifecycle()
    val layout = rememberLayoutInfo()

    // --- Permissions (écran de premier lancement : jalon 9) ---
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, audioPermission) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }
    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }
    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* rien à faire */ }

    LaunchedEffect(Unit) {
        if (!hasPermission) audioLauncher.launch(audioPermission)
    }
    LaunchedEffect(hasPermission) {
        if (hasPermission) {
            libraryVm.refresh()
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    if (!hasPermission) {
        PermissionScreen(onRequest = { audioLauncher.launch(audioPermission) })
        return
    }

    // --- État partagé : écran de lecture et dialogues de playlist ---
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var songToAdd by remember { mutableStateOf<SongEntity?>(null) }
    var showNewPlaylistDialog by remember { mutableStateOf(false) }
    var songForNewPlaylist by remember { mutableStateOf<Long?>(null) }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val selectedTab: Destination? = when (backStackEntry?.destination?.route) {
        Destination.Home.route -> Destination.Home
        Destination.Library.route -> Destination.Library
        Destination.Playlists.route, ROUTE_PLAYLIST, ROUTE_FAVORITES -> Destination.Playlists
        Destination.Search.route -> Destination.Search
        else -> null
    }

    val hasTrack = playerState.mediaId != null
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    val miniPlayer: @Composable (Modifier) -> Unit = { modifier ->
        MiniPlayer(
            state = playerState,
            onOpen = { showNowPlaying = true },
            onPlayPause = libraryVm::togglePlayPause,
            onNext = libraryVm::next,
            modifier = modifier
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {

        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                // Téléphone en portrait : mini-player + barre en bas (masqués quand le clavier est ouvert)
                if (!layout.useRail && !imeVisible) {
                    Column {
                        if (hasTrack) miniPlayer(Modifier)
                        AppNavigationBar(
                            selected = selectedTab,
                            onSelect = { navController.navigateToTab(it.route) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // Tablette, pliable, paysage : barre latérale
                if (layout.useRail) {
                    AppNavigationRail(
                        selected = selectedTab,
                        onSelect = { navController.navigateToTab(it.route) }
                    )
                }

                Column(modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = Destination.Home.route,
                            modifier = Modifier
                                .fillMaxHeight()
                                .widthIn(max = MaxContentWidth)
                                .fillMaxWidth()
                        ) {
                            composable(Destination.Home.route) { HomeScreen() }

                            composable(Destination.Library.route) {
                                LibraryScreen(
                                    viewModel = libraryVm,
                                    onAddToPlaylist = { songToAdd = it }
                                )
                            }

                            composable(Destination.Playlists.route) {
                                PlaylistsScreen(
                                    viewModel = libraryVm,
                                    onOpenPlaylist = { navController.navigate(playlistRoute(it)) },
                                    onOpenFavorites = { navController.navigate(ROUTE_FAVORITES) },
                                    onCreatePlaylist = {
                                        songForNewPlaylist = null
                                        showNewPlaylistDialog = true
                                    }
                                )
                            }

                            composable(
                                route = ROUTE_PLAYLIST,
                                arguments = listOf(navArgument("id") { type = NavType.LongType })
                            ) { entry ->
                                PlaylistDetailScreen(
                                    viewModel = libraryVm,
                                    playlistId = entry.arguments?.getLong("id") ?: 0L,
                                    onBack = { navController.popBackStack() },
                                    onAddToPlaylist = { songToAdd = it }
                                )
                            }

                            composable(ROUTE_FAVORITES) {
                                FavoritesScreen(
                                    viewModel = libraryVm,
                                    onBack = { navController.popBackStack() },
                                    onAddToPlaylist = { songToAdd = it }
                                )
                            }

                            composable(Destination.Search.route) {
                                SearchScreen(
                                    viewModel = libraryVm,
                                    onAddToPlaylist = { songToAdd = it }
                                )
                            }
                        }
                    }

                    // Avec la barre latérale, le mini-player se place en bas du contenu
                    if (layout.useRail && hasTrack && !imeVisible) {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            miniPlayer(Modifier.widthIn(max = MaxContentWidth))
                        }
                    }
                }
            }
        }

        // Écran de lecture par-dessus tout (design refait au jalon 12)
        if (showNowPlaying && hasTrack) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                NowPlayingScreen(
                    onClose = { showNowPlaying = false },
                    modifier = Modifier.safeDrawingPadding()
                )
            }
        }
    }

    // --- Dialogues de playlist (partagés par tous les écrans) ---
    songToAdd?.let { song ->
        AddToPlaylistDialog(
            playlists = playlists,
            onPick = { playlistId ->
                libraryVm.addToPlaylist(playlistId, song.id)
                songToAdd = null
            },
            onNewPlaylist = {
                songForNewPlaylist = song.id
                songToAdd = null
                showNewPlaylistDialog = true
            },
            onDismiss = { songToAdd = null }
        )
    }

    if (showNewPlaylistDialog) {
        NewPlaylistDialog(
            onDismiss = { showNewPlaylistDialog = false },
            onCreate = { name ->
                libraryVm.createPlaylist(name, songForNewPlaylist)
                showNewPlaylistDialog = false
                songForNewPlaylist = null
            }
        )
    }
}

// ---------------------------------------------------------------------------
// Navigation
// ---------------------------------------------------------------------------

/** Change d'onglet en gardant l'état de chaque onglet (position de défilement, etc.). */
private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun AppNavigationBar(selected: Destination?, onSelect: (Destination) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Destination.entries.forEach { destination ->
            NavigationBarItem(
                selected = destination == selected,
                onClick = { onSelect(destination) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = {
                    Text(destination.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                alwaysShowLabel = true,
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = Color.Transparent,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

@Composable
private fun AppNavigationRail(selected: Destination?, onSelect: (Destination) -> Unit) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        windowInsets = WindowInsets(0, 0, 0, 0),      // déjà gérés par le Scaffold
        header = { AppLogo(modifier = Modifier.padding(vertical = 12.dp)) }
    ) {
        Destination.entries.forEach { destination ->
            NavigationRailItem(
                selected = destination == selected,
                onClick = { onSelect(destination) },
                icon = { Icon(destination.icon, contentDescription = null) },
                label = { Text(destination.label, maxLines = 1) },
                alwaysShowLabel = true,
                colors = NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = Color.Transparent,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Écran de permission provisoire (remplacé par le parcours de premier lancement au jalon 9)
// ---------------------------------------------------------------------------

@Composable
private fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "L'application a besoin d'accéder à tes fichiers audio pour afficher ta musique.",
            style = MaterialTheme.typography.bodyLarge
        )
        Button(onClick = onRequest, modifier = Modifier.padding(top = 16.dp)) {
            Text("Autoriser l'accès")
        }
    }
}
```

## 14. `MainActivity.kt` (remplace le fichier)

```kotlin
package com.stevendevlife.musicplayer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.stevendevlife.musicplayer.ui.app.MusicPlayerApp
import com.stevendevlife.musicplayer.ui.theme.MusicPlayerTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MusicPlayerTheme {
                MusicPlayerApp()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as MusicApp).playerConnection.connect()
    }

    override fun onStop() {
        (application as MusicApp).playerConnection.disconnect()
        super.onStop()
    }
}
```

## 15. Ménage (optionnel)

Dans `ui/library/PlaylistsUi.kt`, les composables `PlaylistsTab` et `PlaylistDetail` ne sont plus utilisés : tu peux les supprimer. Garde `NewPlaylistDialog` et `AddToPlaylistDialog`, qui servent toujours.

---

## Test

1. **Run** (sans désinstaller). L'app s'ouvre sur **Accueil** (provisoire) avec la barre du bas à 4 onglets.
2. **Bibliothèque** : liste des morceaux avec pochettes. **Recherche** : le champ et les résultats fonctionnent comme avant, et la recherche garde son texte quand tu changes d'onglet.
3. **Playlists** : ligne « Favoris » épinglée en haut, puis la grille de tuiles pastel. Crée une playlist avec « Nouvelle », ouvre-la, ajoute et retire des morceaux, supprime-la (tu reviens à la liste automatiquement). Le bouton Retour revient à l'onglet Playlists.
4. **Mini-player** : lance un morceau, il apparaît au-dessus de la barre, teinté par la couleur de la pochette. Touche-le pour ouvrir l'écran de lecture.
5. **Mode sombre / clair** : change le thème du téléphone (Paramètres → Affichage → Mode sombre). L'app suit, avec la palette chaude en mode clair.
6. **Responsive** :
   - tourne le téléphone en **paysage** : la barre passe sur le côté et le mini-player en bas du contenu ;
   - augmente la **taille du texte** dans les paramètres du téléphone : rien ne doit être coupé ou chevauché ;
   - si tu as un émulateur « tablette » ou « pliable » (Android Studio → Device Manager → *Resizable*), vérifie que le contenu reste centré avec une largeur limitée, et que la grille des playlists affiche plus de colonnes ;
   - ouvre le clavier dans Recherche : la barre du bas se masque pour laisser la place.
7. **Police** : les titres doivent être en gras arrondi (Plus Jakarta Sans), pas dans la police système.

## Si ça ne marche pas

- **`Unresolved reference: R.font...`** : les polices ne sont pas dans `res/font`, ou leurs noms ne sont pas exactement `plus_jakarta_sans_medium` et `plus_jakarta_sans_bold` (minuscules, underscores). Voir l'étape 0.
- **`Unresolved reference` sur `navigation`** : la dépendance n'est pas passée : vérifie le Sync.
- **Erreur sur `surfaceContainerHigh`, `surfaceContainerLowest`...** : ta version de Material 3 est ancienne : mets à jour la version du BOM Compose.
- **Erreur sur `WindowInsets(0, 0, 0, 0)` ou `getBottom`** : vérifie les imports `androidx.compose.foundation.layout.WindowInsets` et `androidx.compose.foundation.layout.getBottom`.
- **Une barre d'état ou de navigation recouvre le contenu** : dis-moi sur quel écran et quel Android, avec une capture si possible.
- **`Conflicting overloads` ou `Redeclaration`** : un ancien fichier définit encore la même fonction. Vérifie que tu as bien remplacé `LibraryScreen.kt` et `MiniPlayer.kt`.
- **L'écran de lecture s'affiche avec un fond de la mauvaise couleur** : normal en partie, son design est refait au jalon 12.
- **Autre erreur** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté.

## Après le test

```
git add .
git commit -m "Jalon 8 : thème sombre/clair, navigation à 4 onglets, bases responsive"
git tag v0.8
git push --tags
git push
```
