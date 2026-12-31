package com.nebula.reader.notifications

import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.nebula.reader.MainActivity
import com.nebula.reader.R
import com.nebula.reader.data.NebulaPrefs
import com.nebula.reader.data.NebulaRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NebulaMessagingService : FirebaseMessagingService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val cleanToken = token.trim()
        if (cleanToken.isEmpty()) return

        val prefs = NebulaPrefs(applicationContext)
        val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        if (uid.isNullOrBlank()) return

        if (!prefs.notificationsEnabled || !NebulaNotificationHelper.hasNotificationPermission(applicationContext)) {
            return
        }

        val repo = NebulaRepository(prefs)
        serviceScope.launch {
            val prev = prefs.lastSyncedFcmToken
            if (prev.isNotBlank() && prev != cleanToken) {
                runCatching { repo.unregisterFcmToken(uid, prev) }
            }
            runCatching {
                repo.registerFcmToken(uid, cleanToken)
                prefs.lastSyncedFcmToken = cleanToken
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val prefs = NebulaPrefs(applicationContext)
        if (!prefs.notificationsEnabled) return
        if (!NebulaNotificationHelper.hasNotificationPermission(applicationContext)) return

        val data = message.data
        val workId = data["workId"]?.trim().orEmpty()
        val chapterId = data["chapterId"]?.trim().orEmpty()
        val chapterNumber = data["chapterNumber"]?.trim().orEmpty()
        val workTitle = data["workTitle"]?.trim().orEmpty()

        val title = message.notification?.title?.takeIf { it.isNotBlank() }
            ?: if (workTitle.isNotBlank()) "Nuevo capítulo · $workTitle" else "Nuevo capítulo disponible"

        val body = message.notification?.body?.takeIf { it.isNotBlank() }
            ?: buildString {
                if (workTitle.isNotBlank()) append(workTitle)
                if (chapterNumber.isNotBlank()) {
                    if (isNotEmpty()) append(" — ")
                    append("Capítulo $chapterNumber disponible")
                } else if (isEmpty()) {
                    append("Ya puedes leer el nuevo capítulo en Nébula.")
                }
            }

        NebulaNotificationHelper.ensureNotificationChannel(applicationContext)

        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (workId.isNotBlank()) {
                putExtra(NebulaNotificationHelper.EXTRA_WORK_ID, workId)
            }
            if (chapterId.isNotBlank()) {
                putExtra(NebulaNotificationHelper.EXTRA_CHAPTER_ID, chapterId)
            }
            if (chapterNumber.isNotBlank()) {
                putExtra(NebulaNotificationHelper.EXTRA_CHAPTER_NUMBER, chapterNumber)
            }
        }

        val notificationId = if (workId.isNotBlank() && chapterId.isNotBlank()) {
            "${workId}_$chapterId".hashCode()
        } else {
            (System.currentTimeMillis() and 0x7FFFFFFF).toInt()
        }

        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(
            applicationContext,
            NebulaNotificationHelper.CHANNEL_ID_NEW_CHAPTERS
        )
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(applicationContext).notify(notificationId, notification)
        }
    }
}
