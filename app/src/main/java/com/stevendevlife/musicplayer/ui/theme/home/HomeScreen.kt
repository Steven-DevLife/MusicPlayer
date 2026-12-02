package com.stevendevlife.musicplayer.ui.theme.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.ui.theme.app.WidthClass
import com.stevendevlife.musicplayer.ui.theme.app.rememberLayoutInfo
import com.stevendevlife.musicplayer.ui.theme.components.AppLogo
import com.stevendevlife.musicplayer.ui.theme.components.Artwork
import com.stevendevlife.musicplayer.ui.theme.components.CassetteMix

@Composable
fun HomeScreen(
    onOpenFavorites: () -> Unit,
    onOpenSettings: () -> Unit,                       // <-- nouveau
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(factory = HomeViewModel.Factory)
) {
    val songCount by viewModel.songCount.collectAsStateWithLifecycle()
    val favoriteCount by viewModel.favoriteCount.collectAsStateWithLifecycle()
    val recent by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val top by viewModel.mostPlayed.collectAsStateWithLifecycle()
    val mix by viewModel.dailyMix.collectAsStateWithLifecycle()

    // Pochettes un peu plus grandes sur tablette
    val cardSize = if (rememberLayoutInfo().widthClass == WidthClass.Compact) 112.dp else 140.dp

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        // En-tête
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppLogo()
            Spacer(Modifier.width(10.dp))
            Text(
                text = "MusicPlayer",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, contentDescription = "Réglages")
            }
        }

        if (songCount == 0) {
            Text(
                text = "Ta bibliothèque est vide pour l'instant. Ajoute de la musique sur ton téléphone : " +
                        "elle apparaîtra ici après l'analyse.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 48.dp)
            )
            return@Column
        }

        // Cassette « Mix du jour »
        val mixDescription = if (mix.isEmpty()) "Mix du jour en préparation"
        else "Mix du jour, ${mix.size} morceaux. Toucher pour écouter."
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            CassetteMix(
                label = "Mix du jour",
                description = mixDescription,
                onClick = viewModel::playMix,
                modifier = Modifier.widthIn(max = 480.dp)
            )
        }
        Text(
            text = if (mix.isEmpty()) "Préparation du mix…" else "${mix.size} morceaux · pour aujourd'hui",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        )

        // Récemment joués / Les plus écoutés
        if (recent.isNotEmpty()) {
            SectionTitle("Récemment joués")
            SongCardsRow(recent, cardSize) { viewModel.playFrom(recent, it) }
        }
        if (top.isNotEmpty()) {
            SectionTitle("Les plus écoutés")
            SongCardsRow(top, cardSize) { viewModel.playFrom(top, it) }
        }
        if (recent.isEmpty()) {
            Text(
                text = "Écoute un morceau : tes récents et tes plus écoutés apparaîtront ici.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp)
            )
        }

        // Favoris
        FavoritesCard(count = favoriteCount, onClick = onOpenFavorites)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 12.dp)
    )
}

@Composable
private fun SongCardsRow(songs: List<SongEntity>, cardSize: Dp, onPlay: (Int) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
            Column(
                modifier = Modifier
                    .width(cardSize)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onPlay(index) }
            ) {
                Artwork(
                    songId = song.id,
                    albumId = song.albumId,
                    sizePx = 300,
                    modifier = Modifier.size(cardSize),
                    cornerRadius = 14.dp
                )
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FavoritesCard(count: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.tertiary)
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Tes favoris",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiary
                )
                Text(
                    text = when (count) {
                        0 -> "Aucun favori pour l'instant"
                        1 -> "1 morceau"
                        else -> "$count morceaux"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiary
                )
            }
            Icon(
                imageVector = Icons.Rounded.Favorite,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiary
            )
        }
    }
}