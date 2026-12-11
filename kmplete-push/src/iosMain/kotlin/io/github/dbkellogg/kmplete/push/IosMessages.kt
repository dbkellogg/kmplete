package io.github.dbkellogg.kmplete.push

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Turning what iOS hands over into Kmplete's types. Plain values in and out, so the rules are tests. */
internal object IosMessages {
    fun hex(bytes: ByteArray): String = bytes.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    /**
     * A push's `userInfo`: the text from `aps.alert` (a string is the body), and
     * every other top-level key as the app's data.
     */
    fun fromUserInfo(
        userInfo: Map<Any?, *>,
        id: String?,
    ): PushMessage {
        val aps = userInfo["aps"] as? Map<*, *>
        val alert = aps?.get("alert")
        val (title, body) =
            when (alert) {
                is String -> null to alert
                is Map<*, *> -> alert["title"] as? String to alert["body"] as? String
                else -> null to null
            }
        val data =
            userInfo
                .filterKeys { it is String && it != "aps" }
                .mapNotNull { (k, v) -> v?.let { k as String to it.toString() } }
                .toMap()
        // Firebase's id when it sent the push; otherwise iOS's id for the notification.
        return PushMessage(title, body, data - "gcm.message_id", data["gcm.message_id"] ?: id)
    }

    /**
     * What makes two reports of a push the same push: Firebase's id when it has
     * one, otherwise the whole payload (sorted, so key order doesn't matter).
     */
    fun sameAsKey(userInfo: Map<Any?, *>): String = (userInfo["gcm.message_id"] as? String) ?: canonical(userInfo)

    private fun canonical(value: Any?): String =
        when (value) {
            is Map<*, *> -> value.entries.map { (k, v) -> "$k=${canonical(v)}" }.sorted().joinToString(",", "{", "}")
            is List<*> -> value.joinToString(",", "[", "]") { canonical(it) }
            else -> value.toString()
        }

    /** iOS's error without the entitlement, as `didFailToRegister` reports it. */
    fun registrationFailure(description: String): TokenResult =
        if ("aps-environment" in description) {
            TokenResult.NotConfigured(
                "The app has no aps-environment entitlement: add kmplete { push() } and " +
                    "ios { entitlements = file(...) } to the Gradle build, and sign the app with a team that has push. ($description)",
            )
        } else {
            TokenResult.Failed(description)
        }

    /**
     * Waits for iOS's answer. iOS always answers through the app delegate; with no
     * answer, the delegate isn't handing it over.
     */
    suspend fun awaitRegistration(
        pending: CompletableDeferred<TokenResult>,
        useFirebase: Boolean,
        timeout: Duration = 30.seconds,
    ): TokenResult =
        withTimeoutOrNull(timeout) { pending.await() } ?: TokenResult.NotConfigured(
            if (useFirebase) {
                "No FCM token after $timeout: pass the token from Firebase's MessagingDelegate to KmpletePush.shared.firebaseToken(_:)."
            } else {
                "No answer from iOS after $timeout: the app delegate must pass " +
                    "application(_:didRegisterForRemoteNotificationsWithDeviceToken:) and didFailToRegister... to KmpletePush."
            },
        )
}
