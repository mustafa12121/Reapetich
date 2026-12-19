package com.example.notifications

import android.util.Log
import com.example.R
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class RepeateckMessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val loc = com.example.i18n.LanguageManager.localizedContext(applicationContext)
        val title = remoteMessage.notification?.title
            ?: remoteMessage.data["title"]
            ?: loc.getString(R.string.notification_fallback_title)
        val body = remoteMessage.notification?.body
            ?: remoteMessage.data["body"]
            ?: loc.getString(R.string.notification_fallback_body)
        val isUrgent = remoteMessage.data["priority"] == "urgent"

        NotificationHelper(applicationContext).postUpdateNotification(
            notificationId = (remoteMessage.messageId ?: System.currentTimeMillis().toString()).hashCode(),
            title = title,
            body = body,
            isUrgent = isUrgent
        )
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d("RepeateckMessaging", "Refreshed FCM token")
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val databaseId = applicationContext.getString(R.string.firestore_database_id)
        val db = FirebaseFirestore.getInstance(databaseId)
        db.collection("users").document(uid)
            .update(
                mapOf(
                    "fcmToken" to token,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            .addOnFailureListener { err ->
                Log.w("RepeateckMessaging", "Failed to sync FCM token: ${err.message}")
            }
    }
}
