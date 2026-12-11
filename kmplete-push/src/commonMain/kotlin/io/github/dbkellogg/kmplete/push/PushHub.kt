package io.github.dbkellogg.kmplete.push

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * What both platforms share: the flows, the handler, and the rules for passing
 * on what the platform reports. The platform code only translates.
 */
internal class PushHub(
    /** The platform's limit; see [Push.maxHandlerTime]. */
    val maxHandlerTime: Duration = 29.seconds,
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    private val tokenFlow = MutableSharedFlow<PushToken>(replay = 1, extraBufferCapacity = 8)
    private val messageFlow = MutableSharedFlow<PushMessage>(extraBufferCapacity = 64)
    private val taps = Channel<PushMessage>(Channel.UNLIMITED)
    private val tappedIds = ArrayDeque<String>()
    private var handler: (suspend (PushMessage) -> Unit)? = null
    private var handlerTimeout: Duration = Push.DEFAULT_HANDLER_TIME
    private val recent = ArrayDeque<Pair<String, TimeMark>>()

    var showInForeground: Boolean = true

    val tokens: Flow<PushToken> = tokenFlow.distinctUntilChanged()
    val messages: Flow<PushMessage> = messageFlow
    val opened: Flow<PushMessage> = taps.receiveAsFlow()

    val currentToken: PushToken? get() = tokenFlow.replayCache.firstOrNull()

    fun handleMessages(
        timeout: Duration = Push.DEFAULT_HANDLER_TIME,
        handler: (suspend (PushMessage) -> Unit)?,
    ) {
        require(timeout.isPositive()) { "handleMessages: the timeout must be more than zero, not $timeout" }
        this.handlerTimeout = timeout.coerceAtMost(maxHandlerTime)
        this.handler = handler
    }

    fun newToken(token: PushToken) {
        tokenFlow.tryEmit(token)
    }

    /**
     * A push reached the app. Returns once the handler is done, or was cancelled
     * at its timeout: the platform then tells the system the app is done.
     *
     * iOS can report one push twice (an alert that also wakes the app, while it's
     * in front). The platform passes the same [sameAs] key both times, and the
     * second within [REPEAT_WINDOW] is dropped.
     */
    suspend fun received(
        message: PushMessage,
        sameAs: String? = null,
    ) {
        if (sameAs != null && isRepeat(sameAs)) return
        messageFlow.tryEmit(message)
        val handler = handler ?: return
        withTimeoutOrNull(handlerTimeout) {
            runCatching { handler(message) }
        }
    }

    private fun isRepeat(key: String): Boolean {
        val now = clock.markNow()
        while (recent.isNotEmpty() && recent.first().second.elapsedNow() > REPEAT_WINDOW) recent.removeFirst()
        if (recent.any { it.first == key }) return true
        recent.addLast(key to now)
        return false
    }

    /**
     * The user tapped a notification. The same tap can be reported twice (an
     * Android activity created again, say); one with an id seen before is dropped.
     */
    fun tapped(message: PushMessage) {
        val id = message.id
        if (id != null) {
            if (id in tappedIds) return
            tappedIds.addLast(id)
            if (tappedIds.size > 50) tappedIds.removeFirst()
        }
        taps.trySend(message)
    }

    companion object {
        val REPEAT_WINDOW: Duration = 10.seconds
    }
}
