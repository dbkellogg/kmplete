package io.github.dbkellogg.kmplete.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.runBlocking

/**
 * Where FCM delivers. Declared in this module's manifest, so an app gets it by
 * depending on kmplete-push. An app with its own FirebaseMessagingService keeps
 * only one of them: Android sends each push to a single service.
 */
public class KmpletePushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        hub.newToken(PushToken(token, PushService.Fcm))
    }

    /**
     * FCM calls this on a background thread for every data push, and for a push
     * with a notification while the app is in front (the system shows it otherwise).
     * The app has about 20 seconds before Android may stop it.
     */
    override fun onMessageReceived(remote: RemoteMessage) {
        val message = messageOf(remote)
        if (remote.notification != null && hub.showInForeground) {
            ForegroundNotifications.show(applicationContext, message, remote.notification?.channelId)
        }
        runBlocking { hub.received(message) }
    }

    internal companion object {
        fun messageOf(remote: RemoteMessage): PushMessage =
            PushMessage(
                title = remote.notification?.title,
                body = remote.notification?.body,
                data = remote.data.toMap(),
                id = remote.messageId,
            )
    }
}
