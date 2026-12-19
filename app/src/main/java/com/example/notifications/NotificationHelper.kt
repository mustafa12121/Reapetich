package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

class NotificationHelper(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences("coursevault_notif_prefs", Context.MODE_PRIVATE)
    }

    fun ensureChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val loc = com.example.i18n.LanguageManager.localizedContext(context)
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val updatesChannel = NotificationChannel(
                UPDATES_CHANNEL_ID,
                loc.getString(R.string.updates_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = loc.getString(R.string.updates_channel_desc)
            }

            val downloadsChannel = NotificationChannel(
                DOWNLOADS_CHANNEL_ID,
                loc.getString(R.string.vault_download_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = loc.getString(R.string.vault_download_channel_desc)
            }

            manager.createNotificationChannel(updatesChannel)
            manager.createNotificationChannel(downloadsChannel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showAnnouncementIfNew(
        announcementId: String,
        title: String,
        message: String,
        courseTitle: String? = null,
        isUrgent: Boolean = false,
    ) {
        val seenIds = prefs.getStringSet(KEY_SEEN_IDS, emptySet()) ?: emptySet()
        if (announcementId in seenIds) return

        val updatedSet = seenIds.toMutableSet().apply { add(announcementId) }
        prefs.edit().putStringSet(KEY_SEEN_IDS, updatedSet).apply()

        val loc = com.example.i18n.LanguageManager.localizedContext(context)
        postUpdateNotification(
            notificationId = announcementId.hashCode(),
            title = if (!courseTitle.isNullOrBlank()) {
                loc.getString(R.string.notif_course_prefix, courseTitle, title)
            } else {
                title
            },
            body = message,
            isUrgent = isUrgent
        )
    }

    fun seedSeenIds(ids: Collection<String>) {
        val seenIds = prefs.getStringSet(KEY_SEEN_IDS, emptySet()) ?: emptySet()
        if (seenIds.isEmpty() && ids.isNotEmpty()) {
            prefs.edit().putStringSet(KEY_SEEN_IDS, ids.toSet()).apply()
        }
    }

    fun postUpdateNotification(
        notificationId: Int,
        title: String,
        body: String,
        isUrgent: Boolean = false,
    ) {
        ensureChannels()
        if (!hasNotificationPermission()) return

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, UPDATES_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_repeateck)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(
                if (isUrgent) NotificationCompat.PRIORITY_HIGH
                else NotificationCompat.PRIORITY_DEFAULT
            )
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)

        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        }
    }

    companion object {
        const val UPDATES_CHANNEL_ID = "repeateck_updates"
        const val DOWNLOADS_CHANNEL_ID = "repeateck_downloads"
        private const val KEY_SEEN_IDS = "seen_announcement_ids"
    }
}
