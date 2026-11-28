# Jalon 9 : le premier lancement

Résultat attendu : à la première ouverture après installation, l'utilisateur traverse 3 écrans, comme dans les maquettes :

1. **Bienvenue** : disque vinyle, accroche, bouton « Commencer ».
2. **Autorisation** : explication claire de ce que l'app demande et pourquoi (musique et audio, notifications), puis les demandes système. « Plus tard » permet de passer.
3. **Analyse** : le scan de la bibliothèque avec le compteur de morceaux qui monte, puis les nombres d'albums, d'artistes et de dossiers trouvés, et le bouton « Commencer à écouter ».

Ensuite le parcours ne revient plus : l'app s'ouvre directement sur les onglets.

## Comportements prévus

- **Utilisateurs existants** (toi, qui as déjà donné l'accès) : le parcours est **sauté**, tu arrives directement dans l'app.
- **Autorisation refusée** : l'écran l'explique et le bouton devient « Ouvrir les réglages ». Quand tu reviens des réglages avec l'accès accordé, le parcours continue tout seul.
- **« Plus tard »** : tu entres dans l'app sans accès. L'onglet Bibliothèque affiche alors un message et un bouton « Autoriser l'accès ».
- **Notifications** (Android 13 et plus) : demandées à la suite de l'accès audio, **une seule fois**. L'app ne te le redemande plus ensuite.
- **Responsive** : en paysage ou sur tablette, l'écran de bienvenue passe en deux colonnes (disque à gauche, carte à droite). Les écrans Autorisation et Analyse gardent une largeur lisible (480 dp), défilent si l'écran est trop petit, et gardent leurs boutons toujours visibles en bas.
- **Rotation** : l'étape en cours est conservée.
- **Thèmes** : tout suit le mode clair ou sombre.

Fichiers concernés :

| Fichier | Action |
|---|---|
| `data/AppPreferences.kt` | créer |
| `ui/onboarding/Permissions.kt` | créer (nouveau package `onboarding`) |
| `ui/components/VinylRecord.kt` | créer |
| `ui/onboarding/OnboardingFlow.kt` | créer |
| `ui/library/LibraryScreen.kt` | remplacer |
| `ui/app/MusicPlayerApp.kt` | 3 modifications |

Pas de nouvelle dépendance, pas de changement de base de données, **pas besoin de désinstaller** pour que l'app démarre. Pour voir le parcours, voir « Test » plus bas.

---

## 1. `data/AppPreferences.kt`

Petits réglages de l'app (on y ajoutera le thème au moment des Réglages).

```kotlin
package com.stevendevlife.musicplayer.data

import android.content.Context

class AppPreferences(context: Context) {

    private val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    /** Vrai une fois le parcours de premier lancement terminé (ou passé). */
    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    /** Vrai dès qu'on a demandé la permission de notification (pour ne pas la redemander à chaque lancement). */
    var notificationsAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS_ASKED, value).apply()

    private companion object {
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"
    }
}
```

## 2. `ui/onboarding/Permissions.kt` (nouveau package `onboarding`)

Regroupe toute la gestion des permissions à un seul endroit : état de l'accès audio, demande, refus, ouverture des réglages, notifications.

```kotlin
package com.stevendevlife.musicplayer.ui.onboarding

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private val AUDIO_PERMISSION =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

@Stable
class Permissions(private val context: Context) {

    /** Accès aux fichiers audio accordé ? (observable par l'interface) */
    var hasAudio by mutableStateOf(isAudioGranted())
        private set

    /** Vrai après un refus : le bouton propose alors d'ouvrir les réglages. */
    var audioDenied by mutableStateOf(false)
        private set

    internal var audioLauncher: ManagedActivityResultLauncher<String, Boolean>? = null
    internal var notificationLauncher: ManagedActivityResultLauncher<String, Boolean>? = null
    private var afterNotifications: (() -> Unit)? = null

    private fun isAudioGranted() =
        ContextCompat.checkSelfPermission(context, AUDIO_PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** À rappeler au retour des réglages système. */
    fun refresh() {
        hasAudio = isAudioGranted()
        if (hasAudio) audioDenied = false
    }

    fun requestAudio() {
        audioLauncher?.launch(AUDIO_PERMISSION)
    }

    internal fun onAudioResult(granted: Boolean) {
        hasAudio = granted
        audioDenied = !granted
    }

    /** Demande la permission de notification si nécessaire (Android 13+), puis appelle [onDone]. */
    fun requestNotificationsIfNeeded(onDone: () -> Unit) {
        val needed = Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        val launcher = notificationLauncher
        if (!needed || launcher == null) {
            onDone()
            return
        }
        afterNotifications = onDone
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    internal fun onNotificationResult() {
        val callback = afterNotifications
        afterNotifications = null
        callback?.invoke()
    }

    fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

@Composable
fun rememberPermissions(): Permissions {
    val context = LocalContext.current
    val permissions = remember { Permissions(context) }

    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> permissions.onAudioResult(granted) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissions.onNotificationResult() }

    permissions.audioLauncher = audioLauncher
    permissions.notificationLauncher = notificationLauncher

    // Au retour des réglages (ou de n'importe quelle autre app), on revérifie l'accès
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permissions.refresh() }

    return permissions
}
```

## 3. `ui/components/VinylRecord.kt`

Le disque vinyle de l'écran de bienvenue, dessiné en code (aucune image à ajouter).

```kotlin
package com.stevendevlife.musicplayer.ui.components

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
```

## 4. `ui/onboarding/OnboardingFlow.kt`

```kotlin
package com.stevendevlife.musicplayer.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.ui.components.VinylRecord
import com.stevendevlife.musicplayer.ui.library.LibraryViewModel
import kotlinx.coroutines.delay

private const val STEP_WELCOME = 0
private const val STEP_PERMISSION = 1
private const val STEP_SCAN = 2

@Composable
fun OnboardingFlow(
    permissions: Permissions,
    viewModel: LibraryViewModel,
    onNotificationsAsked: () -> Unit,
    onFinished: () -> Unit
) {
    // Int plutôt qu'un enum : se sauvegarde tout seul à la rotation
    var step by rememberSaveable { mutableIntStateOf(STEP_WELCOME) }

    BackHandler(enabled = step == STEP_PERMISSION) { step = STEP_WELCOME }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(200)) },
            label = "onboardingStep"
        ) { current ->
            when (current) {
                STEP_WELCOME -> WelcomeStep(
                    onStart = { step = if (permissions.hasAudio) STEP_SCAN else STEP_PERMISSION }
                )

                STEP_PERMISSION -> PermissionStep(
                    permissions = permissions,
                    onNotificationsAsked = onNotificationsAsked,
                    onContinue = { step = STEP_SCAN },
                    onSkip = onFinished
                )

                else -> ScanStep(viewModel = viewModel, onFinish = onFinished)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Étape 1 : Bienvenue
// ---------------------------------------------------------------------------

@Composable
private fun WelcomeStep(onStart: () -> Unit) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        val wide = maxWidth > maxHeight       // paysage ou tablette

        if (wide) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    VinylRecord(modifier = Modifier.size(minOf(maxHeight * 0.85f, 320.dp)))
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    WelcomeCard(onStart = onStart, modifier = Modifier.widthIn(max = 420.dp))
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    VinylRecord(modifier = Modifier.size(minOf(maxWidth * 0.8f, maxHeight * 0.45f, 320.dp)))
                }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    WelcomeCard(onStart = onStart, modifier = Modifier.widthIn(max = 480.dp))
                }
            }
        }
    }
}

@Composable
private fun WelcomeCard(onStart: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.padding(12.dp),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            StepDots(current = STEP_WELCOME)
            Spacer(Modifier.height(16.dp))
            Text(
                text = buildAnnotatedString {
                    append("Ta musique, ")
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("hors ligne") }
                    append(", toujours avec toi")
                },
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "Toute ta bibliothèque locale, sans internet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            OnboardingButton(label = "Commencer", onClick = onStart)
        }
    }
}

// ---------------------------------------------------------------------------
// Étape 2 : Autorisation
// ---------------------------------------------------------------------------

@Composable
private fun PermissionStep(
    permissions: Permissions,
    onNotificationsAsked: () -> Unit,
    onContinue: () -> Unit,
    onSkip: () -> Unit
) {
    // Dès que l'accès audio est accordé (par la boîte système ou au retour des réglages) :
    // notification (une fois), puis analyse.
    LaunchedEffect(permissions.hasAudio) {
        if (permissions.hasAudio) {
            onNotificationsAsked()
            permissions.requestNotificationsIfNeeded { onContinue() }
        }
    }

    StepLayout(
        buttons = {
            if (permissions.audioDenied) {
                OnboardingButton(label = "Ouvrir les réglages", onClick = permissions::openAppSettings)
            } else {
                OnboardingButton(label = "Autoriser l'accès", onClick = permissions::requestAudio)
            }
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) { Text("Plus tard") }
        }
    ) {
        StepDots(current = STEP_PERMISSION)
        Spacer(Modifier.height(24.dp))
        IconBadge(icon = Icons.Rounded.MusicNote, size = 72.dp, iconSize = 36.dp)
        Spacer(Modifier.height(24.dp))
        Text(
            text = buildAnnotatedString {
                append("Autorise l'accès à ta ")
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("musique") }
            },
            style = MaterialTheme.typography.headlineMedium
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "L'app lit les fichiers audio de ton téléphone pour construire ta bibliothèque. " +
                    "Tes fichiers restent sur ton appareil.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))
        PermissionCard(Icons.Rounded.MusicNote, "Musique et audio", "Pour trouver tes morceaux")
        Spacer(Modifier.height(12.dp))
        PermissionCard(Icons.Rounded.Notifications, "Notifications", "Pour les contrôles de lecture")

        if (permissions.audioDenied) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = "L'accès a été refusé. Sans lui, l'app ne peut pas lire ta musique. " +
                        "Tu peux l'activer dans les réglages.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun PermissionCard(icon: ImageVector, title: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconBadge(icon = icon, size = 44.dp, iconSize = 24.dp, circle = true)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun IconBadge(icon: ImageVector, size: Dp, iconSize: Dp, circle: Boolean = false) {
    Box(
        modifier = Modifier
            .size(size)
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = if (circle) CircleShape else RoundedCornerShape(24.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(iconSize)
        )
    }
}

// ---------------------------------------------------------------------------
// Étape 3 : Analyse
// ---------------------------------------------------------------------------

@Composable
private fun ScanStep(viewModel: LibraryViewModel, onFinish: () -> Unit) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()

    // Petit délai minimal : évite d'afficher « terminé » une image avant que le scan démarre
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(600)
        settled = true
    }
    val inProgress = viewModel.isScanning || !settled

    val total by animateIntAsState(songs.size, tween(900), label = "total")
    val albums = remember(songs) { songs.asSequence().map { it.albumId }.filter { it > 0 }.distinct().count() }
    val artists = remember(songs) { songs.asSequence().map { it.artist }.distinct().count() }
    val folders = remember(songs) { songs.asSequence().map { it.folder }.filter { it.isNotBlank() }.distinct().count() }

    StepLayout(
        buttons = {
            Text(
                text = when {
                    inProgress -> "Tu peux déjà écouter, l'analyse continue en arrière-plan."
                    songs.isEmpty() -> "Aucune musique trouvée sur ce téléphone pour l'instant."
                    else -> "Ta bibliothèque est prête."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            )
            OnboardingButton(label = "Commencer à écouter", onClick = onFinish)
        }
    ) {
        StepDots(current = STEP_SCAN)
        Spacer(Modifier.height(32.dp))
        Text(
            text = if (inProgress) "ANALYSE EN COURS" else "ANALYSE TERMINÉE",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 1.5.sp
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "$total",
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp),
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = if (songs.size <= 1) "morceau trouvé" else "morceaux trouvés",
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(28.dp))

        if (inProgress) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(progress = { 1f }, modifier = Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(28.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatCard(albums, "Albums", Modifier.weight(1f))
            StatCard(artists, "Artistes", Modifier.weight(1f))
            StatCard(folders, "Dossiers", Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatCard(value: Int, label: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text("$value", style = MaterialTheme.typography.titleLarge)
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Éléments communs
// ---------------------------------------------------------------------------

/**
 * Mise en page des étapes 2 et 3 : contenu défilant en haut, boutons toujours visibles en bas,
 * largeur limitée à 480 dp et centrée (tablettes).
 */
@Composable
private fun StepLayout(
    buttons: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxHeight()
                .padding(horizontal = 24.dp, vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                content()
            }
            Spacer(Modifier.height(12.dp))
            buttons()
        }
    }
}

@Composable
private fun OnboardingButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

/** Indicateur d'étape : la page courante est un trait allongé. */
@Composable
private fun StepDots(current: Int, total: Int = 3) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(total) { index ->
            Box(
                modifier = Modifier
                    .animateContentSize()
                    .height(6.dp)
                    .width(if (index == current) 22.dp else 6.dp)
                    .background(
                        color = if (index == current) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
            )
        }
    }
}
```

## 5. `ui/library/LibraryScreen.kt` (remplace le fichier)

Ajout : un état « accès non accordé » avec un bouton pour le demander (utile si on a choisi « Plus tard »).

```kotlin
package com.stevendevlife.musicplayer.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.components.ScreenHeader

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    hasPermission: Boolean,
    permissionDenied: Boolean,
    onRequestPermission: () -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val favoriteIds by viewModel.favoriteIds.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()

    Column(modifier = modifier.fillMaxSize()) {
        ScreenHeader(
            title = "Bibliothèque",
            subtitle = if (!hasPermission) null
                       else if (songs.size <= 1) "${songs.size} morceau"
                       else "${songs.size} morceaux"
        )

        if (!hasPermission) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Autorise l'accès à tes fichiers audio pour voir ta musique.",
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier.padding(top = 16.dp)
                ) {
                    Text(if (permissionDenied) "Ouvrir les réglages" else "Autoriser l'accès")
                }
            }
            return@Column
        }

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

## 6. `ui/app/MusicPlayerApp.kt` : 3 modifications

**a)** Ajoute ces imports :

```kotlin
import com.stevendevlife.musicplayer.data.AppPreferences
import com.stevendevlife.musicplayer.ui.onboarding.OnboardingFlow
import com.stevendevlife.musicplayer.ui.onboarding.rememberPermissions
```

**b)** Dans `MusicPlayerApp()`, remplace **tout le bloc de permissions** (depuis le commentaire `// --- Permissions ...` jusqu'à l'accolade fermante du `if (!hasPermission) { ... return }`) par :

```kotlin
    // --- Permissions et parcours de premier lancement ---
    val permissions = rememberPermissions()
    val prefs = remember { AppPreferences(context) }

    // Les utilisateurs qui ont déjà donné l'accès (versions précédentes) sautent le parcours
    var onboardingDone by remember { mutableStateOf(prefs.onboardingDone || permissions.hasAudio) }

    // Scan dès que l'accès est accordé
    LaunchedEffect(permissions.hasAudio) {
        if (permissions.hasAudio) libraryVm.refresh()
    }

    // Notification : une seule demande, hors parcours (le parcours la fait lui-même)
    LaunchedEffect(permissions.hasAudio, onboardingDone) {
        if (permissions.hasAudio && onboardingDone && !prefs.notificationsAsked) {
            prefs.notificationsAsked = true
            permissions.requestNotificationsIfNeeded { }
        }
    }

    if (!onboardingDone) {
        OnboardingFlow(
            permissions = permissions,
            viewModel = libraryVm,
            onNotificationsAsked = { prefs.notificationsAsked = true },
            onFinished = {
                prefs.onboardingDone = true
                onboardingDone = true
            }
        )
        return
    }
```

Tu peux aussi supprimer la constante `private val audioPermission = ...` en haut du fichier, devenue inutile.

**c)** Dans le `NavHost`, remplace l'appel à `LibraryScreen(...)` par :

```kotlin
                            composable(Destination.Library.route) {
                                LibraryScreen(
                                    viewModel = libraryVm,
                                    hasPermission = permissions.hasAudio,
                                    permissionDenied = permissions.audioDenied,
                                    onRequestPermission = {
                                        if (permissions.audioDenied) permissions.openAppSettings()
                                        else permissions.requestAudio()
                                    },
                                    onAddToPlaylist = { songToAdd = it }
                                )
                            }
```

Enfin, tout en bas du fichier, **supprime** la fonction `PermissionScreen` (elle est remplacée par le parcours).

---

## Test

Sur ton téléphone, l'app a déjà l'accès : le parcours est donc **sauté**. Pour le voir, il faut repartir d'une installation propre :

- le plus simple : **désinstalle l'app** puis relance **Run** (tu perds tes favoris et playlists de test) ;
- ou, sans désinstaller : *Paramètres → Applications → MusicPlayer → Stockage → Effacer les données*, puis *Autorisations* : retire l'accès à la musique et aux notifications.

Ensuite :

1. **Bienvenue** : disque vinyle, carte en bas, bouton « Commencer ». Tourne le téléphone en **paysage** : deux colonnes. Reviens en portrait.
2. **Autorisation** : appuie sur « Autoriser l'accès », accepte la boîte système. Sur Android 13+, la boîte de notification suit. L'analyse démarre ensuite.
3. **Analyse** : le compteur monte jusqu'au nombre de morceaux, la barre est animée pendant le scan puis pleine, le libellé passe à « ANALYSE TERMINÉE », et les trois cartes affichent albums, artistes et dossiers. Appuie sur « Commencer à écouter » : tu arrives sur Accueil.
4. **Relance** l'app : le parcours ne s'affiche plus.
5. **Refus** : repars d'une installation propre, refuse l'accès. Le texte rouge apparaît et le bouton devient « Ouvrir les réglages ». Active l'accès dans les réglages, reviens : le parcours continue tout seul.
6. **Plus tard** : repars d'une installation propre, appuie sur « Plus tard ». Tu arrives dans l'app, et l'onglet Bibliothèque propose « Autoriser l'accès ». Après l'autorisation, la liste se remplit.
7. **Mode clair et sombre** : change le thème du téléphone et vérifie les trois écrans (le disque reste sombre, le fond et les cartes suivent le thème).

## Si ça ne marche pas

- **Le parcours ne s'affiche pas** : l'accès est encore accordé (ou les données n'ont pas été effacées). Voir les deux méthodes ci-dessus.
- **`Unresolved reference` sur `LifecycleEventEffect`** : ta version de `lifecycle-runtime-compose` est ancienne : mets-la à jour (étape 0 du jalon 1).
- **`Unresolved reference` sur `Icons.Rounded.Notifications`** : vérifie la dépendance `material-icons-extended` (jalon 5).
- **`return@Column` ou erreurs dans `LibraryScreen`** : vérifie que tu as bien remplacé le fichier en entier.
- **Erreur dans `MusicPlayerApp.kt` sur `hasPermission`** : il reste une référence à l'ancienne variable : cherche `hasPermission` dans le fichier et remplace-la par `permissions.hasAudio`.
- **Le compteur reste à 0** : le scan n'a trouvé aucun fichier. Vérifie que le téléphone contient de la musique (Lecteur de fichiers → Music), puis regarde Logcat avec le filtre `package:mine level:error`.
- **L'animation saute ou le texte est coupé en paysage** : dis-moi le modèle ou la taille de l'écran, avec une capture si possible.
- **Autre erreur** : copie-moi le message complet de l'onglet *Build*.

Ce code n'a pas été compilé de mon côté.

## Après le test

```
git add .
git commit -m "Jalon 9 : parcours de premier lancement (bienvenue, autorisation, analyse)"
git tag v0.9
git push --tags
git push
```

## Prochain jalon

Le **jalon 10** est l'Accueil : la cassette « Mix du jour » calculée à partir de ton historique d'écoute, les morceaux récemment joués, et la carte des favoris. Il demande de mémoriser l'historique d'écoute (ce que l'app ne fait pas encore de façon exploitable), donc on commencera par là.
