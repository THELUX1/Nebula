package com.nebula.reader.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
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

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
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
