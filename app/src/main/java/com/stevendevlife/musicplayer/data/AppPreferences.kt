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

    private companion object {
        const val KEY_ONBOARDING_DONE = "onboarding_done"
        const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"
    }
}