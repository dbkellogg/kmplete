package io.github.dbkellogg.kmplete.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AndroidMessagesTest {
    /** The extras FCM puts on the launch intent when the user taps a notification the system showed. */
    private val fcmTap =
        mapOf(
            "google.message_id" to "0:1765400000000000%abc",
            "google.sent_time" to 1765400000000L,
            "google.ttl" to 2419200,
            "google.original_priority" to "high",
            "google.delivered_priority" to "high",
            "gcm.n.analytics_data" to "x",
            "from" to "123456789",
            "collapse_key" to "io.github.dbkellogg.kmplete.sample",
            "note" to "42",
            "screen" to "details",
        )

    @Test
    fun `a tap on a notification the system showed gives the app's data and the id, no text`() {
        assertEquals(
            PushMessage(title = null, body = null, data = mapOf("note" to "42", "screen" to "details"), id = "0:1765400000000000%abc"),
            AndroidMessages.fromTapExtras(fcmTap),
        )
    }

    @Test
    fun `a notification Kmplete showed comes back whole when tapped`() {
        val message = PushMessage("Hello", "World", mapOf("note" to "42"), id = "m1")
        assertEquals(message, AndroidMessages.fromTapExtras(AndroidMessages.tapExtras(message)))
    }

    @Test
    fun `an ordinary launch is not a tap`() {
        assertNull(AndroidMessages.fromTapExtras(emptyMap()))
        assertNull(AndroidMessages.fromTapExtras(mapOf("note" to "42", "android.intent.extra.TEXT" to "hi")))
    }

    @Test
    fun `values that aren't strings are left out of the data`() {
        val message = AndroidMessages.fromTapExtras(mapOf("google.message_id" to "x", "count" to 3, "name" to "n"))
        assertEquals(mapOf("name" to "n"), message?.data)
    }
}
