package com.stevendevlife.musicplayer.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { System, Light, Dark }

enum class LyricsOnlineMode { Off, WifiOnly, Always }

class AppPreferences(context: Context) {

    private val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    /** Vrai une fois le parcours de premier lancement terminé (ou passé). */
    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    /** Vrai dès qu'on a demandé la permission de notification. */
    var notificationsAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS_ASKED, value).apply()

    /** Jour (numéro de jour depuis 1970) pour lequel le mix mémorisé a été composé. */
    var dailyMixDay: Long
        get() = prefs.getLong(KEY_MIX_DAY, -1L)
        set(value) = prefs.edit().putLong(KEY_MIX_DAY, value).apply()

    /** Identifiants des morceaux du mix du jour, séparés par des virgules. */
    var dailyMixIds: String
        get() = prefs.getString(KEY_MIX_IDS, "") ?: ""
        set(value) = prefs.edit().putString(KEY_MIX_IDS, value).apply()

    /** Change à chaque « Régénérer le mix » : modifie la graine du mélange. */
    var mixSalt: Int
        get() = prefs.getInt(KEY_MIX_SALT, 0)
        set(value) = prefs.edit().putInt(KEY_MIX_SALT, value).apply()

    // --- Thème ---

    private val _themeMode = MutableStateFlow(readEnum(KEY_THEME, ThemeMode.System))
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _themeMode.value = mode
    }

    // --- Paroles en ligne (désactivées par défaut) ---

    private val _lyricsOnlineMode = MutableStateFlow(readEnum(KEY_LYRICS_ONLINE, LyricsOnlineMode.Off))
    val lyricsOnlineMode: StateFlow<LyricsOnlineMode> = _lyricsOnlineMode.asStateFlow()

    fun setLyricsOnlineMode(mode: LyricsOnlineMode) {
        prefs.edit().putString(KEY_LYRICS_ONLINE, mode.name).apply()
        _lyricsOnlineMode.value = mode
    }

    // --- Régénérer le mix du jour ---

    private val _mixVersion = MutableStateFlow(0)
    val mixVersion: StateFlow<Int> = _mixVersion.asStateFlow()

    fun regenerateMix() {
        mixSalt += 1
        dailyMixDay = -1L              // force un nouveau calcul
        _mixVersion.value += 1         // prévient l'écran d'accueil
    }

    private inline fun <reified T : Enum<T>> readEnum(key: String, default: T): T =
        runCatching { enumValueOf<T>(prefs.getString(key, default.name) ?: default.name) }
            .getOrDefault(default)

    private companion object {
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"
        const val KEY_MIX_DAY = "daily_mix_day"
        const val KEY_MIX_IDS = "daily_mix_ids"
        const val KEY_MIX_SALT = "daily_mix_salt"
        const val KEY_THEME = "theme_mode"
        const val KEY_LYRICS_ONLINE = "lyrics_online_mode"
    }
}