package io.github.dbkellogg.kmplete.storage

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import java.security.KeyStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The real thing on a device: the Android Keystore and SharedPreferences. */
@RunWith(AndroidJUnit4::class)
class KeystoreSecureStorageTest : SecureStorageContract() {
    override fun newStorage(): SecureStorage = SecureStorage("device-test")

    @Test
    fun aNewInstanceReadsWhatAnotherWrote() = runTest {
        storage.putString("token", "abc")
        assertEquals("abc", SecureStorage("device-test").getString("token"))
    }

    @Test
    fun storesAreSeparate() = runTest {
        val other = SecureStorage("device-test-other")
        other.clear()
        storage.putString("token", "mine")
        assertNull(other.getString("token"))
        other.putString("token", "theirs")
        assertEquals("mine", storage.getString("token"))
        other.clear()
    }

    @Test
    fun lostKeysStartAnEmptyStore() = runTest {
        storage.putString("token", "abc")
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry("kmplete.storage.device-test.aes")

        val afterLoss = SecureStorage("device-test")
        assertNull(afterLoss.getString("token"))
        assertEquals(emptySet(), afterLoss.keys())
        afterLoss.putString("token", "new")
        assertEquals("new", afterLoss.getString("token"))
    }
}
