package com.stevendevlife.musicplayer.ui.theme.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.stevendevlife.musicplayer.player.QueueEntry
import com.stevendevlife.musicplayer.ui.theme.components.Artwork

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    viewModel: PlayerViewModel,
    currentMediaId: String?,
    shuffleEnabled: Boolean,
    onDismiss: () -> Unit
) {
    val queueVersion by viewModel.queueVersion.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    // Copie locale de la file : le glisser-déposer la modifie tout de suite,
    // et le vrai lecteur est mis à jour une seule fois, au moment où on lâche.
    val items = remember { mutableStateListOf<QueueEntry>() }
    val dragState = remember {
        DragDropState(listState, items) { from, to -> viewModel.moveQueueItem(from, to) }
    }

    // Recharge depuis le lecteur à chaque changement de la file (sauf pendant un glissement)
    LaunchedEffect(queueVersion) {
        if (dragState.draggedKey == null) {
            items.clear()
            items.addAll(viewModel.readQueue())
        }
    }

    // À l'ouverture, on se place sur le morceau en cours
    var scrolled by remember { mutableStateOf(false) }
    LaunchedEffect(items.size) {
        if (!scrolled && items.isNotEmpty()) {
            scrolled = true
            val current = items.indexOfFirst { it.mediaId == currentMediaId }
            if (current > 2) listState.scrollToItem(current - 2)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("File d'attente", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = if (items.size <= 1) "${items.size} morceau" else "${items.size} morceaux",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (shuffleEnabled) {
                Text(
                    text = "Lecture aléatoire : l'ordre de lecture diffère de cet affichage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
            ) {
                itemsIndexed(items, key = { _, entry -> entry.mediaId }) { index, entry ->
                    QueueRow(
                        entry = entry,
                        index = index,
                        isCurrent = entry.mediaId == currentMediaId,
                        dragState = dragState,
                        onClick = { viewModel.playQueueItem(index) },
                        onRemove = {
                            val position = items.indexOfFirst { it.mediaId == entry.mediaId }
                            if (position >= 0) {
                                items.removeAt(position)
                                viewModel.removeQueueItem(position)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LazyItemScope.QueueRow(
    entry: QueueEntry,
    index: Int,
    isCurrent: Boolean,
    dragState: DragDropState,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val dragging = dragState.draggedKey == entry.mediaId
    val currentIndex by rememberUpdatedState(index)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (dragging) Modifier
                    .zIndex(1f)
                    .graphicsLayer { translationY = dragState.offsetY }
                else Modifier.animateItem()
            )
            .background(
                if (dragging) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Poignée de déplacement
        Box(
            modifier = Modifier
                .size(48.dp)
                .pointerInput(entry.mediaId) {
                    detectDragGestures(
                        onDragStart = { dragState.start(currentIndex) },
                        onDrag = { change, amount ->
                            change.consume()
                            dragState.drag(amount.y)
                        },
                        onDragEnd = { dragState.end() },
                        onDragCancel = { dragState.end() }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = "Déplacer",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Artwork(
            songId = entry.mediaId.toLongOrNull(),
            albumId = entry.albumId,
            sizePx = 128,
            modifier = Modifier.size(44.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = if (isCurrent) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.artist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Retirer de la file",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Gère le glisser-déposer : l'élément suit le doigt, et quand son centre passe sur un voisin,
 * ils s'échangent (dans la copie locale). Le lecteur n'est prévenu qu'au relâchement.
 */
private class DragDropState(
    private val listState: LazyListState,
    private val items: SnapshotStateList<QueueEntry>,
    private val onCommit: (from: Int, to: Int) -> Unit
) {
    var draggedKey by mutableStateOf<String?>(null)
        private set
    var offsetY by mutableFloatStateOf(0f)
        private set

    private var startIndex = -1

    fun start(index: Int) {
        if (index !in items.indices) return
        startIndex = index
        draggedKey = items[index].mediaId
        offsetY = 0f
    }

    fun drag(deltaY: Float) {
        val key = draggedKey ?: return
        offsetY += deltaY

        val visible = listState.layoutInfo.visibleItemsInfo
        val current = visible.firstOrNull { it.key == key } ?: return
        // La mise en page n'a pas encore pris en compte le dernier échange : on attend
        if (current.index != items.indexOfFirst { it.mediaId == key }) return

        val center = current.offset + current.size / 2f + offsetY
        val target = visible.firstOrNull {
            it.index != current.index && center >= it.offset && center <= it.offset + it.size
        } ?: return

        // Échange local, puis recalage pour que l'élément ne « saute » pas sous le doigt
        items.add(target.index, items.removeAt(current.index))
        offsetY += (current.offset - target.offset)
    }

    fun end() {
        val key = draggedKey ?: return
        val finalIndex = items.indexOfFirst { it.mediaId == key }
        draggedKey = null
        offsetY = 0f
        if (finalIndex >= 0 && finalIndex != startIndex) onCommit(startIndex, finalIndex)
    }
}