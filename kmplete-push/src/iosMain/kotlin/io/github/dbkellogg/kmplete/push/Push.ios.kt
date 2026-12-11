package io.github.dbkellogg.kmplete.push

import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal actual fun platformPush(): Push = IosPush

/** Shared by the API and [KmpletePush]. */
internal val iosHub = PushHub(maxHandlerTime = 29.seconds)

internal object IosPush : Push {
    override suspend fun token(): TokenResult = KmpletePush.register()

    override val tokens: Flow<PushToken> get() = iosHub.tokens
    override val messages: Flow<PushMessage> get() = iosHub.messages
    override val opened: Flow<PushMessage> get() = iosHub.opened

    override var showInForeground: Boolean
        get() = iosHub.showInForeground
        set(value) {
            iosHub.showInForeground = value
        }

    override fun handleMessages(
        timeout: Duration,
        handler: (suspend (PushMessage) -> Unit)?,
    ): Unit = iosHub.handleMessages(timeout, handler)

    override val maxHandlerTime: Duration get() = iosHub.maxHandlerTime
}
