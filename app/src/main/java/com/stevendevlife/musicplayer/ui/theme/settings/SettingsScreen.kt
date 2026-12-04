package com.stevendevlife.musicplayer.ui.theme.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stevendevlife.musicplayer.data.LyricsOnlineMode
import com.stevendevlife.musicplayer.data.ThemeMode

private enum class Confirm { History, Lyrics }

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenEqualizer: () -> Unit,                     // <-- nouveau
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
) {
    val context = LocalContext.current
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val lyricsMode by viewModel.lyricsOnlineMode.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
            .getOrNull() ?: "?"
    }

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    Column(modifier = modifier.fillMaxSize()) {
        // Barre du haut
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Retour")
            }
            Text("Réglages", style = MaterialTheme.typography.titleLarge)
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            SectionHeader("Apparence")
            ChoiceGroup(
                options = listOf(
                    ThemeMode.System to "Automatique (suit le téléphone)",
                    ThemeMode.Light to "Clair",
                    ThemeMode.Dark to "Sombre"
                ),
                selected = themeMode,
                onSelect = viewModel::setThemeMode
            )

            SectionHeader("Audio")
            ActionRow(
                title = "Égaliseur",
                subtitle = "Préréglages, bandes de fréquences et renforcement des basses",
                onClick = onOpenEqualizer
            )

            SectionHeader("Paroles")
            ChoiceGroup(
                options = listOf(
                    LyricsOnlineMode.Off to "Recherche en ligne désactivée",
                    LyricsOnlineMode.WifiOnly to "Chercher en ligne en Wi-Fi uniquement",
                    LyricsOnlineMode.Always to "Chercher en ligne en Wi-Fi et données mobiles"
                ),
                selected = lyricsMode,
                onSelect = viewModel::setLyricsOnlineMode
            )
            Text(
                text = "La recherche en ligne utilise LRCLIB (lrclib.net) et envoie le titre, l'artiste, " +
                        "l'album et la durée du morceau. Le bouton « Chercher en ligne » du panneau de paroles " +
                        "fonctionne toujours, à ta demande. Les paroles trouvées sont mémorisées.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )

            SectionHeader("Bibliothèque")
            ActionRow(
                title = "Relancer l'analyse",
                subtitle = if (viewModel.isScanning) "Analyse en cours…"
                else "Cherche les nouveaux morceaux sur le téléphone",
                enabled = !viewModel.isScanning,
                onClick = viewModel::rescan
            )
            ActionRow(
                title = "Régénérer le mix du jour",
                subtitle = "Compose un nouveau mix tout de suite",
                onClick = {
                    viewModel.regenerateMix()
                    toast("Nouveau mix composé")
                }
            )

            SectionHeader("Données")
            ActionRow(
                title = "Effacer l'historique d'écoute",
                subtitle = "Vide « Récemment joués » et « Les plus écoutés »",
                onClick = { confirm = Confirm.History }
            )
            ActionRow(
                title = "Vider les paroles mémorisées",
                subtitle = "Elles seront cherchées de nouveau à la prochaine ouverture",
                onClick = { confirm = Confirm.Lyrics }
            )

            SectionHeader("À propos")
            Text(
                text = "MusicPlayer · version $version",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
            Text(
                text = "Lecteur de musique hors ligne pour Android. Paroles en ligne : LRCLIB (lrclib.net).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }
    }

    // Confirmations des actions destructives
    when (confirm) {
        Confirm.History -> ConfirmDialog(
            title = "Effacer l'historique ?",
            message = "« Récemment joués » et « Les plus écoutés » seront vidés. Tes playlists et tes favoris ne changent pas.",
            onConfirm = {
                viewModel.clearHistory()
                confirm = null
                toast("Historique effacé")
            },
            onDismiss = { confirm = null }
        )

        Confirm.Lyrics -> ConfirmDialog(
            title = "Vider les paroles mémorisées ?",
            message = "Toutes les paroles enregistrées (y compris celles que tu as importées ou collées) seront supprimées.",
            onConfirm = {
                viewModel.clearLyricsCache()
                confirm = null
                toast("Paroles supprimées")
            },
            onDismiss = { confirm = null }
        )

        null -> Unit
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 4.dp)
    )
}

@Composable
private fun <T> ChoiceGroup(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column(modifier = Modifier.selectableGroup()) {
        options.forEach { (value, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .selectable(
                        selected = value == selected,
                        onClick = { onSelect(value) },
                        role = Role.RadioButton
                    )
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = value == selected, onClick = null)
                Spacer(Modifier.width(16.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, onClick: () -> Unit, enabled: Boolean = true) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ConfirmDialog(title: String, message: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Confirmer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}