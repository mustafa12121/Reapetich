package com.example.media

import android.app.Notification
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import com.example.R
import com.example.RepeateckApp
import com.example.notifications.NotificationHelper

@OptIn(UnstableApi::class)
class LessonDownloadService : DownloadService(
    FOREGROUND_NOTIFICATION_ID,
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    NotificationHelper.DOWNLOADS_CHANNEL_ID,
    R.string.vault_download_channel_name,
    R.string.vault_download_channel_desc
) {
    override fun getDownloadManager(): DownloadManager {
        return (application as RepeateckApp).offlineVideoManager.downloadManager
    }

    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification {
        val helper = (application as RepeateckApp).offlineVideoManager.downloadNotificationHelper
        val loc = com.example.i18n.LanguageManager.localizedContext(this)
        return helper.buildProgressNotification(
            loc,
            R.drawable.ic_notification_repeateck,
            null,
            loc.getString(R.string.notification_download_foreground),
            downloads,
            notMetRequirements
        )
    }

    companion object {
        private const val FOREGROUND_NOTIFICATION_ID = 4201
    }
}
