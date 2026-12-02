package com.stevendevlife.musicplayer.ui.theme.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.data.AppPreferences
import com.stevendevlife.musicplayer.data.LyricsOnlineMode
import com.stevendevlife.musicplayer.data.ThemeMode
import com.stevendevlife.musicplayer.data.repository.HistoryRepository
import com.stevendevlife.musicplayer.data.repository.LyricsRepository
import com.stevendevlife.musicplayer.data.repository.SongRepository
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val prefs: AppPreferences,
    private val songRepository: SongRepository,
    private val historyRepository: HistoryRepository,
    private val lyricsRepository: LyricsRepository
) : ViewModel() {

    val themeMode = prefs.themeMode
    val lyricsOnlineMode = prefs.lyricsOnlineMode

    var isScanning by mutableStateOf(false)
        private set

    fun setThemeMode(mode: ThemeMode) = prefs.setThemeMode(mode)

    fun setLyricsOnlineMode(mode: LyricsOnlineMode) = prefs.setLyricsOnlineMode(mode)

    fun rescan() {
        if (isScanning) return
        viewModelScope.launch {
            isScanning = true
            try {
                songRepository.refresh()
            } finally {
                isScanning = false
            }
        }
    }

    fun regenerateMix() = prefs.regenerateMix()

    fun clearHistory() {
        viewModelScope.launch { historyRepository.clear() }
    }

    fun clearLyricsCache() {
        viewModelScope.launch { lyricsRepository.clearAll() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                SettingsViewModel(
                    app.appPreferences,
                    app.songRepository,
                    app.historyRepository,
                    app.lyricsRepository
                )
            }
        }
    }
}