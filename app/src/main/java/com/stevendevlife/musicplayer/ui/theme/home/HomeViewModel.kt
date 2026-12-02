package com.stevendevlife.musicplayer.ui.theme.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.data.AppPreferences
import com.stevendevlife.musicplayer.data.local.SongEntity
import com.stevendevlife.musicplayer.data.mix.DailyMix
import com.stevendevlife.musicplayer.data.repository.HistoryRepository
import com.stevendevlife.musicplayer.data.repository.PlaylistRepository
import com.stevendevlife.musicplayer.data.repository.SongRepository
import com.stevendevlife.musicplayer.player.PlayerConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

class HomeViewModel(
    songRepository: SongRepository,
    playlistRepository: PlaylistRepository,
    historyRepository: HistoryRepository,
    private val prefs: AppPreferences,
    private val player: PlayerConnection
) : ViewModel() {

    private fun <T> Flow<T>.asState(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val songCount = songRepository.songs.map { it.size }.asState(0)
    val favoriteCount = playlistRepository.favoriteSongs.map { it.size }.asState(0)
    val recentlyPlayed = historyRepository.recentlyPlayed(20).asState(emptyList())
    val mostPlayed = historyRepository.mostPlayed(20).asState(emptyList())

    val dailyMix: StateFlow<List<SongEntity>> = combine(
        songRepository.songs,
        playlistRepository.favoriteSongs,
        historyRepository.mostPlayed(30),
        historyRepository.recentlyPlayed(50),
        prefs.mixVersion
    ) { all, favorites, top, recent, _ -> resolveMix(all, favorites, top, recent) }
        .flowOn(Dispatchers.Default)
        .asState(emptyList())

    /**
     * Le mix est composé une fois par jour puis mémorisé : il ne change pas pendant que
     * l'historique et les favoris évoluent, et il reste le même après un redémarrage.
     */
    private fun resolveMix(
        all: List<SongEntity>,
        favorites: List<SongEntity>,
        top: List<SongEntity>,
        recent: List<SongEntity>
    ): List<SongEntity> {
        if (all.isEmpty()) return emptyList()
        val today = LocalDate.now().toEpochDay()

        if (prefs.dailyMixDay == today) {
            val byId = all.associateBy { it.id }
            val saved = prefs.dailyMixIds.split(',')
                .mapNotNull { it.toLongOrNull() }
                .mapNotNull { byId[it] }               // ignore les fichiers disparus depuis
            if (saved.isNotEmpty()) return saved
        }

        val mix = DailyMix.build(all, favorites, top, recent, seed = today * 31 + prefs.mixSalt)
        prefs.dailyMixDay = today
        prefs.dailyMixIds = mix.joinToString(",") { it.id.toString() }
        return mix
    }

    fun playMix() = playFrom(dailyMix.value, 0)

    fun playFrom(list: List<SongEntity>, index: Int) {
        if (index !in list.indices) return
        player.playQueue(list.map { it.id }, index)
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                HomeViewModel(
                    app.songRepository,
                    app.playlistRepository,
                    app.historyRepository,
                    app.appPreferences,
                    app.playerConnection
                )
            }
        }
    }
}