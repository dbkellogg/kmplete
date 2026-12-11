package io.github.dbkellogg.kmplete.push

import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Push notifications: Firebase Cloud Messaging (FCM) on Android, Apple's push
 * service (APNs) on iOS.
 *
 * The app sends [token] to its server, which sends pushes to it. Showing them
 * needs the notifications permission (kmplete-permissions'
 * `Permission.Notifications`); getting a token and silent pushes don't.
 *
 * Setup the app does once:
 * - `kmplete { push() }` in the Gradle build: Android's permission and iOS's
 *   `aps-environment` entitlement.
 * - Android: the app's Firebase config (`google-services.json` and the
 *   `com.google.gms.google-services` plugin). Without it, [token] answers
 *   [TokenResult.NotConfigured].
 * - iOS: the app delegate hands Kmplete what only it receives; see `KmpletePush`.
 */
public interface Push {
    /**
     * The token the app's server sends pushes to, registering with the push
     * service the first time. Send it to the server on every launch: the service
     * may replace it (see [tokens]).
     */
    public suspend fun token(): TokenResult

    /** Every token from now on, starting with the current one once there is one. */
    public val tokens: Flow<PushToken>

    /**
     * Pushes that reach the app while it runs: any push while it's in front, and
     * silent pushes (data only) at any time.
     *
     * A push with a notification that arrives while the app is in the background
     * is shown by the system and doesn't come here; if the user taps it, it comes
     * through [opened].
     */
    public val messages: Flow<PushMessage>

    /**
     * Notifications the user tapped, including the one that started the app.
     * Each is delivered once, to one collector, and waits until one collects.
     */
    public val opened: Flow<PushMessage>

    /** Whether a notification that arrives while the app is in front is shown, as it would be in the background. Default true. */
    public var showInForeground: Boolean

    /**
     * Work to finish for each push in [messages] before the system may suspend
     * the app again, such as syncing after a silent push. Set it at startup
     * (Android: `Application.onCreate`; iOS: the app delegate's launch), since a
     * silent push can start the app with no screen.
     *
     * Kmplete waits for [handler] up to [timeout], then cancels it and tells the
     * system the app is done. The system allows only so long, so a longer
     * [timeout] is cut to [maxHandlerTime]. Null removes the handler.
     */
    public fun handleMessages(
        timeout: Duration = DEFAULT_HANDLER_TIME,
        handler: (suspend (PushMessage) -> Unit)?,
    )

    /** The longest [handleMessages] can wait on this platform: 19 seconds on Android (FCM allows 20), 29 on iOS (it allows 30). */
    public val maxHandlerTime: Duration

    public companion object {
        /** How long [handleMessages] waits unless told otherwise: what both platforms allow. */
        public val DEFAULT_HANDLER_TIME: Duration = 19.seconds
    }
}

/** Push notifications on this device. Always the same instance. */
public fun Push(): Push = platformPush()

internal expect fun platformPush(): Push

/** Which service a [PushToken] belongs to: the server sends through that one. */
public enum class PushService {
    /** Firebase Cloud Messaging: Android, and iOS apps that use Firebase (see `KmpletePush.useFirebaseTokens`). */
    Fcm,

    /** Apple's push service, with the token as hex. */
    Apns,
}

public data class PushToken(
    val value: String,
    val service: PushService,
)

public sealed interface TokenResult {
    public data class Token(val token: PushToken) : TokenResult

    /**
     * The app isn't set up for push: on Android, no Firebase config; on iOS, no
     * `aps-environment` entitlement or no app delegate hand-off. A mistake in the
     * app; [message] names the fix.
     */
    public data class NotConfigured(val message: String) : TokenResult

    /** The push service couldn't be reached or refused; [message] is the platform's. Try again later. */
    public data class Failed(val message: String) : TokenResult
}

/**
 * One push.
 *
 * [title] and [body] are the notification's text, when it has one. On Android, a
 * tap on a notification the system showed carries only [data]: the system keeps
 * the text to itself.
 */
public data class PushMessage(
    val title: String?,
    val body: String?,
    /** The app's own key-value pairs from the push. */
    val data: Map<String, String>,
    /** The push service's id for it, when it gives one. */
    val id: String? = null,
)
