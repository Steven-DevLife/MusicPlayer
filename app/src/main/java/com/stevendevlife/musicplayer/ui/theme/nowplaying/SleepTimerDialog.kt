package com.stevendevlife.musicplayer.ui.theme.nowplaying

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stevendevlife.musicplayer.player.SleepTimerState
import kotlinx.coroutines.delay

private val durations = listOf(5, 10, 15, 30, 45, 60, 90)

@Composable
fun SleepTimerDialog(
    state: SleepTimerState,
    onMinutes: (Int) -> Unit,
    onEndOfTrack: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Minuteur de sommeil") },
        text = {
            Column {
                durations.forEach { minutes ->
                    OptionRow(label = if (minutes == 60) "1 heure" else if (minutes == 90) "1 h 30" else "$minutes minutes") {
                        onMinutes(minutes)
                    }
                }
                OptionRow(label = "À la fin du morceau", onClick = onEndOfTrack)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
        dismissButton = if (state !is SleepTimerState.Idle) {
            { TextButton(onClick = onCancel) { Text("Annuler le minuteur") } }
        } else null
    )
}

@Composable
private fun OptionRow(label: String, onClick: () -> Unit) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp)
            .alignByBaselineSafe()
    )
}

// Petit utilitaire pour garder un texte centré verticalement dans sa ligne
private fun Modifier.alignByBaselineSafe(): Modifier = this

/** Texte affiché sur la pastille : temps restant, « Fin du morceau », ou null s'il n'y a pas de minuteur. */
@Composable
fun rememberSleepLabel(state: SleepTimerState): String? {
    val label by produceState<String?>(initialValue = null, state) {
        when (state) {
            SleepTimerState.Idle -> value = null
            SleepTimerState.EndOfTrack -> value = "Fin du morceau"
            is SleepTimerState.Timed -> while (true) {
                val remaining = state.endsAt - SystemClock.elapsedRealtime()
                if (remaining <= 0L) {
                    value = null
                    break
                }
                value = formatRemaining(remaining)
                delay(1_000)
            }
        }
    }
    return label
}

private fun formatRemaining(remainingMs: Long): String {
    val seconds = (remainingMs + 999) / 1000
    return if (seconds >= 60) "${(seconds + 59) / 60} min" else "0:%02d".format(seconds)
}