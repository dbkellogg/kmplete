package io.github.dbkellogg.kmplete.storage

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The real Keychain, on the simulator. */
class KeychainStorageTest : SecureStorageContract() {
    override fun newStorage(): SecureStorage = SecureStorage("ios-test")

    @Test
    fun aNewInstanceReadsWhatAnotherWrote() = runTest {
        storage.putString("token", "abc")
        assertEquals("abc", SecureStorage("ios-test").getString("token"))
    }

    @Test
    fun storesAreSeparate() = runTest {
        val other = SecureStorage("ios-test-other")
        other.clear()
        storage.putString("token", "mine")
        assertNull(other.getString("token"))
        other.clear()
    }
}
