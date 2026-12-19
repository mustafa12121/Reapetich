package com.example

import android.app.Application
import com.example.i18n.LanguageManager
import com.example.media.OfflineVideoManager
import com.example.notifications.NotificationHelper
import com.example.security.DeviceSecurityManager
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class RepeateckApp : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val offlineVideoManager: OfflineVideoManager by lazy {
        OfflineVideoManager(this)
    }

    val notificationHelper: NotificationHelper by lazy {
        NotificationHelper(this)
    }

    val deviceSecurityManager: DeviceSecurityManager by lazy {
        DeviceSecurityManager(this)
    }

    override fun onCreate() {
        super.onCreate()
        LanguageManager.init(this)
        appScope.launch {
            runCatching {
                FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
            }
            notificationHelper.ensureChannels()
            offlineVideoManager.downloads
        }
    }
}
