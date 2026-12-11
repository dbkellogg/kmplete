package io.github.dbkellogg.kmplete.push

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class PushHubTest {
    private val hello = PushMessage("Hello", "World", mapOf("note" to "42"), id = "m1")

    @Test
    fun aTapWaitsForACollectorAndIsDeliveredOnce() =
        runTest {
            val hub = PushHub()
            hub.tapped(hello) // The tap that started the app, before the UI collects.
            hub.tapped(hello) // The same tap reported again.
            hub.tapped(hello.copy(id = "m2"))
            assertEquals(listOf("m1", "m2"), hub.opened.take(2).toList().map { it.id })
        }

    @Test
    fun tapsWithoutAnIdAreNeverDroppedAsRepeats() =
        runTest {
            val hub = PushHub()
            hub.tapped(hello.copy(id = null))
            hub.tapped(hello.copy(id = null))
            assertEquals(2, hub.opened.take(2).toList().size)
        }

    @Test
    fun theHandlerRunsBeforeReceivedReturns() =
        runTest {
            val hub = PushHub()
            val handled = mutableListOf<PushMessage>()
            hub.handleMessages { handled += it }
            hub.received(hello)
            assertEquals(listOf(hello), handled)
        }

    @Test
    fun aHandlerThatHangsIsGivenUpOnAndOneThatThrowsDoesntEscape() =
        runTest {
            val hub = PushHub()
            hub.handleMessages(timeout = 5.seconds) { awaitCancellation() }
            val start = testScheduler.currentTime
            hub.received(hello) // Returns after the timeout, in virtual time.
            assertEquals(5_000, testScheduler.currentTime - start)
            hub.handleMessages { error("broken handler") }
            hub.received(hello)
        }

    @Test
    fun theSamePushReportedTwiceIsPassedOnOnceButAgainLater() =
        runTest {
            val clock = TestTimeSource()
            val hub = PushHub(clock = clock)
            val handled = mutableListOf<PushMessage>()
            hub.handleMessages { handled += it }
            hub.received(hello, sameAs = "k")
            hub.received(hello, sameAs = "k") // The second report of one push.
            hub.received(hello.copy(body = "other"), sameAs = "other")
            clock += 11.seconds
            hub.received(hello, sameAs = "k") // The same payload, sent again later.
            hub.received(hello) // No key: always passed on.
            assertEquals(4, handled.size)
        }

    @Test
    fun aTimeoutPastThePlatformsLimitIsCutToIt() =
        runTest {
            val hub = PushHub(maxHandlerTime = 19.seconds)
            hub.handleMessages(timeout = 60.seconds) { awaitCancellation() }
            val start = testScheduler.currentTime
            hub.received(hello)
            assertEquals(19_000, testScheduler.currentTime - start)
            assertFailsWith<IllegalArgumentException> { hub.handleMessages(timeout = Duration.ZERO) {} }
        }

    @Test
    fun messagesGoToCollectorsThatAreListening() =
        runTest(UnconfinedTestDispatcher()) {
            val hub = PushHub()
            val got = async { hub.messages.first() }
            hub.received(hello)
            assertEquals(hello, got.await())
        }

    @Test
    fun tokensReplayTheCurrentOneAndSkipRepeats() =
        runTest(UnconfinedTestDispatcher()) {
            val hub = PushHub()
            val a = PushToken("a", PushService.Apns)
            val b = PushToken("b", PushService.Apns)
            hub.newToken(a)
            val seen = mutableListOf<PushToken>()
            val job = launch { hub.tokens.collect { seen += it } }
            hub.newToken(a)
            hub.newToken(b)
            job.cancel()
            assertEquals(listOf(a, b), seen)
            assertEquals(b, hub.currentToken)
        }

    @Test
    fun theFakeActsLikeTheRealThing() =
        runTest(UnconfinedTestDispatcher()) {
            val push = FakePush()
            assertTrue(push.token() is TokenResult.Token)
            assertEquals("fake-token", push.tokens.first().value)

            val handled = CompletableDeferred<PushMessage>()
            push.handleMessages { handled.complete(it) }
            push.receive(hello)
            assertEquals(hello, handled.await())

            push.tap(hello)
            assertEquals(hello, push.opened.first())

            push.tokenResult = TokenResult.NotConfigured("no Firebase")
            assertEquals(TokenResult.NotConfigured("no Firebase"), push.token())
        }
}
