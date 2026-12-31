package com.nebula.reader.notifications

import android.Manifest
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessaging
import com.nebula.reader.data.NebulaPrefs
import com.nebula.reader.data.NebulaRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

object NebulaNotificationHelper {
    const val CHANNEL_ID_NEW_CHAPTERS = "nebula_new_chapters"
    const val CHANNEL_NAME_NEW_CHAPTERS = "Nuevos capítulos"
    const val EXTRA_WORK_ID = "nebula_work_id"
    const val EXTRA_CHAPTER_ID = "nebula_chapter_id"
    const val EXTRA_CHAPTER_NUMBER = "nebula_chapter_number"

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (manager.getNotificationChannel(CHANNEL_ID_NEW_CHAPTERS) != null) return

        val channel = NotificationChannel(
            CHANNEL_ID_NEW_CHAPTERS,
            CHANNEL_NAME_NEW_CHAPTERS,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Avisos cuando se publica un nuevo capítulo en las obras que sigues."
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    /**
     * Comprueba el permiso de ejecución POST_NOTIFICATIONS (Android 13+).
     * En Android 12 o inferior no existe permiso de ejecución, por lo que devuelve true.
     */
    fun hasRuntimeNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Comprueba si la app realmente puede mostrar notificaciones en esta versión de Android:
     * - Android 13+: permiso POST_NOTIFICATIONS concedido Y notificaciones activas en ajustes del sistema.
     * - Android 12 o inferior: notificaciones activas en ajustes del sistema.
     */
    fun hasNotificationPermission(context: Context): Boolean {
        if (!hasRuntimeNotificationPermission(context)) return false
        return runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(true)
    }

    /**
     * Indica si corresponde lanzar el diálogo nativo POST_NOTIFICATIONS en Android 13+:
     * - Si todavía no se pidió nunca, devuelve true.
     * - Si el usuario lo rechazó pero aún no marcó "No volver a preguntar", devuelve true.
     * - Si está concedido, denegado permanentemente o el dispositivo es Android 12-, devuelve false.
     */
    fun canRequestRuntimePermission(activity: Activity, prefs: NebulaPrefs): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        if (hasRuntimeNotificationPermission(activity)) return false
        return !prefs.notificationPermissionRequestedOnce ||
            ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.POST_NOTIFICATIONS
            )
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    suspend fun fetchCurrentToken(): String? = withContext(Dispatchers.IO) {
        runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    suspend fun syncTokenForUser(
        context: Context,
        repo: NebulaRepository,
        prefs: NebulaPrefs,
        uid: String,
        enabled: Boolean
    ) {
        if (uid.isBlank()) return
        val previousToken = prefs.lastSyncedFcmToken
        if (!enabled || !hasNotificationPermission(context)) {
            if (previousToken.isNotBlank()) {
                runCatching { repo.unregisterFcmToken(uid, previousToken) }
                prefs.lastSyncedFcmToken = ""
            }
            return
        }
        val token = fetchCurrentToken() ?: return
        if (previousToken.isNotBlank() && previousToken != token) {
            runCatching { repo.unregisterFcmToken(uid, previousToken) }
        }
        runCatching {
            repo.registerFcmToken(uid, token)
            prefs.lastSyncedFcmToken = token
        }
    }

    suspend fun unregisterCurrentTokenForUser(
        repo: NebulaRepository,
        prefs: NebulaPrefs,
        uid: String
    ) {
        if (uid.isBlank()) return
        val cached = prefs.lastSyncedFcmToken
        val live = fetchCurrentToken()
        val tokensToRemove = listOf(cached, live.orEmpty()).filter { it.isNotBlank() }.distinct()
        tokensToRemove.forEach { token ->
            runCatching { repo.unregisterFcmToken(uid, token) }
        }
        prefs.lastSyncedFcmToken = ""
    }
}
