package com.stevendevlife.musicplayer.ui.theme.onboarding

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
import com.stevendevlife.musicplayer.ui.theme.components.VinylRecord
import com.stevendevlife.musicplayer.ui.theme.library.LibraryViewModel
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
        // On capture les valeurs ici, avant les scopes imbriqués
        val availableWidth = maxWidth
        val availableHeight = maxHeight
        val wide = availableWidth > availableHeight       // paysage ou tablette

        if (wide) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    VinylRecord(modifier = Modifier.size(minOf(availableHeight * 0.85f, 320.dp)))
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
                    VinylRecord(modifier = Modifier.size(minOf(availableWidth * 0.8f, availableHeight * 0.45f, 320.dp)))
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