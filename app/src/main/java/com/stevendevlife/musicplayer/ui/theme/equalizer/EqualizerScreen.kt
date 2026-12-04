package com.stevendevlife.musicplayer.ui.theme.equalizer

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EqualizerViewModel = viewModel(factory = EqualizerViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val info = state.info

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
            Text("Égaliseur", style = MaterialTheme.typography.titleLarge)
        }

        if (info == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "L'égaliseur n'est pas disponible sur cet appareil, ou le lecteur n'est pas encore prêt. " +
                            "Lance un morceau puis reviens ici.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
            return@Column
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            // Interrupteur
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Activer l'égaliseur",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                Switch(checked = state.enabled, onCheckedChange = viewModel::setEnabled)
            }

            // Préréglages
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PresetChip(
                    label = "Personnalisé",
                    selected = state.preset == -1,
                    enabled = state.enabled,
                    onClick = {}
                )
                info.presets.forEachIndexed { index, name ->
                    PresetChip(
                        label = presetLabel(name),
                        selected = state.preset == index,
                        enabled = state.enabled,
                        onClick = { viewModel.selectPreset(index) }
                    )
                }
            }

            // Bandes de fréquences
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                info.centerFreqsHz.forEachIndexed { band, hz ->
                    val level = state.bandLevels.getOrElse(band) { 0 }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = frequencyLabel(hz),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.width(64.dp)
                        )
                        Slider(
                            value = level.toFloat(),
                            onValueChange = { viewModel.setBandLevel(band, it.roundToInt()) },
                            onValueChangeFinished = viewModel::commit,
                            valueRange = info.minLevelMb.toFloat()..info.maxLevelMb.toFloat(),
                            enabled = state.enabled,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = decibels(level),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(56.dp)
                        )
                    }
                }
            }

            // Renforcement des basses
            if (info.bassBoostSupported) {
                Text(
                    text = "Renforcement des basses",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Slider(
                        value = state.bassStrength.toFloat(),
                        onValueChange = { viewModel.setBass(it.roundToInt()) },
                        valueRange = 0f..1000f,
                        enabled = state.enabled,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${state.bassStrength / 10} %",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(56.dp)
                    )
                }
            }

            Spacer(Modifier.padding(top = 8.dp))
            TextButton(
                onClick = viewModel::reset,
                enabled = state.enabled,
                modifier = Modifier.padding(horizontal = 12.dp)
            ) { Text("Réinitialiser") }
        }
    }
}

@Composable
private fun PresetChip(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHighest
            )
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                selected -> MaterialTheme.colorScheme.onPrimary
                else -> MaterialTheme.colorScheme.onSurface
            }
        )
    }
}

/** Noms des préréglages d'Android, traduits quand on les connaît. */
private fun presetLabel(name: String): String = when (name.lowercase()) {
    "normal" -> "Normal"
    "classical" -> "Classique"
    "dance" -> "Dance"
    "flat" -> "Plat"
    "folk" -> "Folk"
    "heavy metal" -> "Métal"
    "hip hop" -> "Hip-hop"
    "jazz" -> "Jazz"
    "pop" -> "Pop"
    "rock" -> "Rock"
    "latin" -> "Latino"
    else -> name
}

private fun frequencyLabel(hz: Int): String =
    if (hz >= 1000) {
        val khz = hz / 1000f
        if (khz == khz.roundToInt().toFloat()) "${khz.roundToInt()} kHz" else "%.1f kHz".format(khz)
    } else {
        "$hz Hz"
    }

private fun decibels(levelMb: Int): String {
    val db = (levelMb / 100f).roundToInt()
    return if (db > 0) "+$db dB" else "$db dB"
}