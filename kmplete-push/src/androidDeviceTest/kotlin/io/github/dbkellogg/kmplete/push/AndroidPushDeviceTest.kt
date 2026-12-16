package io.github.dbkellogg.kmplete.push

import android.Manifest
import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.messaging.RemoteMessage
import io.github.dbkellogg.kmplete.core.Kmplete
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** On a real Android, with no Firebase project: what works without one. */
@RunWith(AndroidJUnit4::class)
class AndroidPushDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext.also { Kmplete.init(it) }

    @Test
    fun withoutFirebaseConfigTheTokenNamesTheFix() =
        runTest {
            val result = Push().token()
            assertIs<TokenResult.NotConfigured>(result)
            assertTrue("google-services.json" in result.message)
        }

    @Test
    fun aRemoteMessageBecomesAPushMessage() {
        val remote =
            RemoteMessage
                .Builder("123@fcm.googleapis.com")
                .setMessageId("m1")
                .addData("note", "42")
                .build()
        assertEquals(PushMessage(null, null, mapOf("note" to "42"), id = "m1"), KmpletePushService.messageOf(remote))
    }

    @Test
    fun aPushInTheForegroundIsShownOnFcmsChannel() {
        InstrumentationRegistry
            .getInstrumentation()
            .uiAutomation
            .grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        val id = ForegroundNotifications.show(context, PushMessage("Hello", "World", emptyMap(), id = "device-test"), channelId = null)
        assertNotNull(id)

        val system = context.getSystemService(NotificationManager::class.java)
        // The notification service registers it asynchronously: on a slow emulator it isn't listed at once.
        val deadline = System.currentTimeMillis() + 5_000
        var shown = system.activeNotifications.singleOrNull { it.id == id }
        while (shown == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(100)
            shown = system.activeNotifications.singleOrNull { it.id == id }
        }
        assertNotNull(shown, "The notification never appeared")
        assertEquals("Hello", shown.notification.extras.getString("android.title"))
        assertEquals("fcm_fallback_notification_channel", shown.notification.channelId)
        system.cancel(id)
    }
}
