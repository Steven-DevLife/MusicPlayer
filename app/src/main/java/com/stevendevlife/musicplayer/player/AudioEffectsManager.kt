package com.stevendevlife.musicplayer.player

import android.content.Context
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Ce que l'appareil sait faire. */
data class EqualizerInfo(
    val centerFreqsHz: List<Int>,
    val minLevelMb: Int,                // niveaux en millibels (100 mB = 1 dB)
    val maxLevelMb: Int,
    val presets: List<String>,
    val bassBoostSupported: Boolean
) {
    val bandCount: Int get() = centerFreqsHz.size
}

data class EffectsState(
    val info: EqualizerInfo? = null,    // null : égaliseur indisponible (ou lecteur pas encore prêt)
    val enabled: Boolean = false,
    val preset: Int = -1,               // -1 : réglage personnalisé
    val bandLevels: List<Int> = emptyList(),
    val bassStrength: Int = 0           // 0..1000
)

/**
 * Égaliseur et renforcement des basses, attachés à la session audio du lecteur.
 * Le service appelle [attach] ; l'interface modifie les réglages. Tout est mémorisé.
 */
class AudioEffectsManager(context: Context) {

    private val prefs = context.getSharedPreferences("audio_effects", Context.MODE_PRIVATE)

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var info: EqualizerInfo? = null

    private var enabled = prefs.getBoolean(KEY_ENABLED, false)
    private var preset = prefs.getInt(KEY_PRESET, -1)
    private var savedBands = prefs.getString(KEY_BANDS, "").orEmpty()
        .split(',').mapNotNull { it.toIntOrNull() }
    private var bass = prefs.getInt(KEY_BASS, 0)

    private val _state = MutableStateFlow(EffectsState(enabled = enabled, bassStrength = bass))
    val state: StateFlow<EffectsState> = _state.asStateFlow()

    /** Appelé par le service avec l'identifiant de session audio du lecteur. */
    fun attach(audioSessionId: Int) {
        release()
        if (audioSessionId <= 0) return

        var bassSupported = false
        try {
            val eq = Equalizer(0, audioSessionId)
            val bands = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val min = range[0].toInt()
            val max = range[1].toInt()
            val presets = List(eq.numberOfPresets.toInt()) { eq.getPresetName(it.toShort()) }

            if (preset in presets.indices) {
                eq.usePreset(preset.toShort())
            } else if (savedBands.size == bands) {
                savedBands.forEachIndexed { index, level ->
                    eq.setBandLevel(index.toShort(), level.coerceIn(min, max).toShort())
                }
            }
            eq.setEnabled(enabled)
            equalizer = eq

            // Le renforcement des basses n'existe pas sur tous les téléphones
            try {
                val boost = BassBoost(0, audioSessionId)
                if (boost.strengthSupported) {
                    boost.setStrength(bass.toShort())
                    boost.setEnabled(enabled && bass > 0)
                    bassBoost = boost
                    bassSupported = true
                } else {
                    boost.release()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Renforcement des basses indisponible", e)
            }

            info = EqualizerInfo(
                centerFreqsHz = List(bands) { eq.getCenterFreq(it.toShort()) / 1000 },
                minLevelMb = min,
                maxLevelMb = max,
                presets = presets,
                bassBoostSupported = bassSupported
            )
        } catch (e: Exception) {
            Log.w(TAG, "Égaliseur indisponible", e)
            equalizer = null
            info = null
        }
        publish()
    }

    fun release() {
        try { equalizer?.release() } catch (e: Exception) { /* déjà libéré */ }
        try { bassBoost?.release() } catch (e: Exception) { /* déjà libéré */ }
        equalizer = null
        bassBoost = null
        info = null
        publish()
    }

    // --- Réglages de l'utilisateur ---

    fun setEnabled(on: Boolean) {
        enabled = on
        equalizer?.setEnabled(on)
        bassBoost?.setEnabled(on && bass > 0)
        prefs.edit().putBoolean(KEY_ENABLED, on).apply()
        publish()
    }

    fun selectPreset(index: Int) {
        val eq = equalizer ?: return
        if (index !in (info?.presets?.indices ?: return)) return
        preset = index
        eq.usePreset(index.toShort())
        saveBands(readBands(eq))
        prefs.edit().putInt(KEY_PRESET, index).apply()
        publish()
    }

    /** Modification d'une bande pendant le glissement : appliquée tout de suite, mémorisée par [commit]. */
    fun setBandLevel(band: Int, levelMb: Int) {
        val eq = equalizer ?: return
        val range = info ?: return
        preset = -1
        eq.setBandLevel(band.toShort(), levelMb.coerceIn(range.minLevelMb, range.maxLevelMb).toShort())
        publish()
    }

    /** À appeler quand l'utilisateur lâche une barre : mémorise les réglages. */
    fun commit() {
        val eq = equalizer ?: return
        saveBands(readBands(eq))
        prefs.edit().putInt(KEY_PRESET, preset).apply()
    }

    fun setBass(strength: Int) {
        bass = strength.coerceIn(0, 1000)
        bassBoost?.apply {
            setStrength(bass.toShort())
            setEnabled(enabled && bass > 0)
        }
        prefs.edit().putInt(KEY_BASS, bass).apply()
        publish()
    }

    fun reset() {
        val eq = equalizer
        if (eq != null) {
            repeat(info?.bandCount ?: 0) { eq.setBandLevel(it.toShort(), 0) }
            saveBands(readBands(eq))
        }
        preset = -1
        prefs.edit().putInt(KEY_PRESET, -1).apply()
        setBass(0)
    }

    // ------------------------------------------------------------------

    private fun readBands(eq: Equalizer): List<Int> =
        List(eq.numberOfBands.toInt()) { eq.getBandLevel(it.toShort()).toInt() }

    private fun saveBands(levels: List<Int>) {
        savedBands = levels
        prefs.edit().putString(KEY_BANDS, levels.joinToString(",")).apply()
    }

    private fun publish() {
        val eq = equalizer
        val details = info
        _state.value = if (eq != null && details != null) {
            try {
                EffectsState(
                    info = details,
                    enabled = enabled,
                    preset = preset,
                    bandLevels = readBands(eq),
                    bassStrength = bass
                )
            } catch (e: Exception) {
                EffectsState(enabled = enabled, bassStrength = bass)
            }
        } else {
            EffectsState(enabled = enabled, bassStrength = bass)
        }
    }

    private companion object {
        const val TAG = "AudioEffects"
        const val KEY_ENABLED = "enabled"
        const val KEY_PRESET = "preset"
        const val KEY_BANDS = "bands"
        const val KEY_BASS = "bass"
    }
}