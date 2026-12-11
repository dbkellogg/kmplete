package io.github.dbkellogg.kmplete.push

import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration

/**
 * A [Push] for tests and previews: [token] answers with whatever you set, and
 * [receive] and [tap] act as if a push arrived or a notification was tapped.
 */
public class FakePush(
    public var tokenResult: TokenResult = TokenResult.Token(PushToken("fake-token", PushService.Fcm)),
) : Push {
    private val hub = PushHub()

    override suspend fun token(): TokenResult = tokenResult.also { if (it is TokenResult.Token) hub.newToken(it.token) }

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

    /** iOS's limit, the longer of the two. */
    override val maxHandlerTime: Duration get() = hub.maxHandlerTime

    /** As if the push service replaced the token. */
    public fun newToken(token: PushToken): Unit = hub.newToken(token)

    /** As if [message] reached the app: it goes to [messages], and the handler runs before this returns. */
    public suspend fun receive(message: PushMessage): Unit = hub.received(message)

    /** As if the user tapped a notification for [message]. */
    public fun tap(message: PushMessage): Unit = hub.tapped(message)
}
