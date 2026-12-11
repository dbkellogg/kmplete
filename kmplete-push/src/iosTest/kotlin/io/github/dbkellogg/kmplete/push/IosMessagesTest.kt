package io.github.dbkellogg.kmplete.push

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class IosMessagesTest {
    @Test
    fun `the token is lowercase hex two digits a byte`() {
        assertEquals("00ff7f80", IosMessages.hex(byteArrayOf(0, -1, 127, -128)))
    }

    @Test
    fun `an alert with a title and body and the app's data`() {
        val userInfo: Map<Any?, *> =
            mapOf(
                "aps" to mapOf("alert" to mapOf("title" to "Hello", "body" to "World"), "sound" to "default"),
                "note" to "42",
                "count" to 3,
            )
        assertEquals(
            PushMessage("Hello", "World", mapOf("note" to "42", "count" to "3"), id = "req-1"),
            IosMessages.fromUserInfo(userInfo, "req-1"),
        )
    }

    @Test
    fun `an alert that is just a string is the body`() {
        val message = IosMessages.fromUserInfo(mapOf("aps" to mapOf("alert" to "Just text")), null)
        assertEquals(null, message.title)
        assertEquals("Just text", message.body)
    }

    @Test
    fun `a push Firebase sent keeps Firebase's id not in the data`() {
        val userInfo: Map<Any?, *> = mapOf("aps" to mapOf("content-available" to 1), "gcm.message_id" to "fcm-1", "note" to "n")
        val message = IosMessages.fromUserInfo(userInfo, "req-1")
        assertEquals("fcm-1", message.id)
        assertEquals(mapOf("note" to "n"), message.data)
        assertEquals("fcm-1", IosMessages.sameAsKey(userInfo))
    }

    @Test
    fun `the same payload in another key order is the same push`() {
        val a: Map<Any?, *> = mapOf("aps" to mapOf("alert" to "x", "content-available" to 1), "n" to "1")
        val b: Map<Any?, *> = mapOf("n" to "1", "aps" to mapOf("content-available" to 1, "alert" to "x"))
        assertEquals(IosMessages.sameAsKey(a), IosMessages.sameAsKey(b))
        assertFalse(IosMessages.sameAsKey(a) == IosMessages.sameAsKey(b + ("n" to "2")))
    }

    @Test
    fun `a missing entitlement is a setup mistake other failures are failures`() {
        val noEntitlement = IosMessages.registrationFailure("no valid “aps-environment” entitlement string found for application")
        assertIs<TokenResult.NotConfigured>(noEntitlement)
        assertTrue("kmplete { push() }" in noEntitlement.message)
        assertIs<TokenResult.Failed>(IosMessages.registrationFailure("The operation couldn’t be completed."))
    }

    @Test
    fun `no answer from iOS names the app delegate hand-off`() =
        runTest {
            val result = IosMessages.awaitRegistration(CompletableDeferred(), useFirebase = false, timeout = 1.seconds)
            assertIs<TokenResult.NotConfigured>(result)
            assertTrue("didRegisterForRemoteNotificationsWithDeviceToken" in result.message)
        }
}
