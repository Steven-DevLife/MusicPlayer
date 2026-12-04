package com.stevendevlife.musicplayer.ui.theme.equalizer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.stevendevlife.musicplayer.MusicApp
import com.stevendevlife.musicplayer.player.AudioEffectsManager

class EqualizerViewModel(private val effects: AudioEffectsManager) : ViewModel() {

    val state = effects.state

    fun setEnabled(on: Boolean) = effects.setEnabled(on)
    fun selectPreset(index: Int) = effects.selectPreset(index)
    fun setBandLevel(band: Int, levelMb: Int) = effects.setBandLevel(band, levelMb)
    fun commit() = effects.commit()
    fun setBass(strength: Int) = effects.setBass(strength)
    fun reset() = effects.reset()

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MusicApp
                EqualizerViewModel(app.audioEffects)
            }
        }
    }
}