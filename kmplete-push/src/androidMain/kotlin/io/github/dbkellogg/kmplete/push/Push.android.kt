package io.github.dbkellogg.kmplete.push

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import io.github.dbkellogg.kmplete.core.Kmplete
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

internal actual fun platformPush(): Push = AndroidPush

/** Shared by the API, [KmpletePushService] and the tap reader in [PushInitializer]. */
internal val hub = PushHub(maxHandlerTime = 19.seconds)

internal object AndroidPush : Push {
    private val context: Context get() = Kmplete.applicationContext

    override suspend fun token(): TokenResult {
        if (FirebaseApp.getApps(context).isEmpty()) {
            return TokenResult.NotConfigured(
                "Firebase isn't set up in this app: add its google-services.json and apply the " +
                    "com.google.gms.google-services Gradle plugin to the app module.",
            )
        }
        return suspendCancellableCoroutine { cont ->
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                val result =
                    if (task.isSuccessful && task.result != null) {
                        val token = PushToken(task.result, PushService.Fcm)
                        hub.newToken(token)
                        TokenResult.Token(token)
                    } else {
                        TokenResult.Failed(task.exception?.message ?: "Firebase gave no token")
                    }
                cont.resume(result)
            }
        }
    }

    override val tokens: Flow<PushToken> get() = hub.tokens
    override val messages: Flow<PushMessage> get() = hub.messages
    override val opened: Flow<PushMessage> get() = hub.opened

    override var showInForeground: Boolean
        get() = hub.showInForeground
        set(value) {
            hub.showInForeground = value
        }

    override fun handleMessages(
        timeout: Duration,
        handler: (suspend (PushMessage) -> Unit)?,
    ): Unit = hub.handleMessages(timeout, handler)

    override val maxHandlerTime: Duration get() = hub.maxHandlerTime
}
