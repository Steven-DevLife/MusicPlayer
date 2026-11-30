package com.stevendevlife.musicplayer.data

import android.content.Context

class AppPreferences(context: Context) {

    private val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    /** Vrai une fois le parcours de premier lancement terminé (ou passé). */
    var onboardingDone: Boolean
        get() = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
        set(value) = prefs.edit().putBoolean(KEY_ONBOARDING_DONE, value).apply()

    /** Vrai dès qu'on a demandé la permission de notification (pour ne pas la redemander à chaque lancement). */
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

    private companion object {
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"
        const val KEY_MIX_DAY = "daily_mix_day"
        const val KEY_MIX_IDS = "daily_mix_ids"
    }
}