package com.stevendevlife.musicplayer.ui.theme.onboarding

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private val AUDIO_PERMISSION =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

@Stable
class Permissions(private val context: Context) {

    /** Accès aux fichiers audio accordé ? (observable par l'interface) */
    var hasAudio by mutableStateOf(isAudioGranted())
        private set

    /** Vrai après un refus : le bouton propose alors d'ouvrir les réglages. */
    var audioDenied by mutableStateOf(false)
        private set

    internal var audioLauncher: ManagedActivityResultLauncher<String, Boolean>? = null
    internal var notificationLauncher: ManagedActivityResultLauncher<String, Boolean>? = null
    private var afterNotifications: (() -> Unit)? = null

    private fun isAudioGranted() =
        ContextCompat.checkSelfPermission(context, AUDIO_PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** À rappeler au retour des réglages système. */
    fun refresh() {
        hasAudio = isAudioGranted()
        if (hasAudio) audioDenied = false
    }

    fun requestAudio() {
        audioLauncher?.launch(AUDIO_PERMISSION)
    }

    internal fun onAudioResult(granted: Boolean) {
        hasAudio = granted
        audioDenied = !granted
    }

    /** Demande la permission de notification si nécessaire (Android 13+), puis appelle [onDone]. */
    fun requestNotificationsIfNeeded(onDone: () -> Unit) {
        val needed = Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        val launcher = notificationLauncher
        if (!needed || launcher == null) {
            onDone()
            return
        }
        afterNotifications = onDone
        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    internal fun onNotificationResult() {
        val callback = afterNotifications
        afterNotifications = null
        callback?.invoke()
    }

    fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

@Composable
fun rememberPermissions(): Permissions {
    val context = LocalContext.current
    val permissions = remember { Permissions(context) }

    val audioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> permissions.onAudioResult(granted) }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permissions.onNotificationResult() }

    permissions.audioLauncher = audioLauncher
    permissions.notificationLauncher = notificationLauncher

    // Au retour des réglages (ou de n'importe quelle autre app), on revérifie l'accès
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permissions.refresh() }

    return permissions
}