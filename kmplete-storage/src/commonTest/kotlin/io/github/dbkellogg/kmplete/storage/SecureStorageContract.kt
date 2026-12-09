package io.github.dbkellogg.kmplete.storage

import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What every [SecureStorage] does. Each implementation's tests extend this. */
abstract class SecureStorageContract {
    /** A store with nothing in it. */
    abstract fun newStorage(): SecureStorage

    lateinit var storage: SecureStorage

    @BeforeTest
    fun open() = runTest {
        storage = newStorage()
        storage.clear()
    }

    @AfterTest
    fun close() = runTest { storage.clear() }

    @Test
    fun missingKeyReadsNull() = runTest {
        assertNull(storage.getString("missing"))
        assertFalse(storage.contains("missing"))
    }

    @Test
    fun storesAndReadsAString() = runTest {
        storage.putString("token", "abc123")
        assertEquals("abc123", storage.getString("token"))
        assertTrue(storage.contains("token"))
    }

    @Test
    fun storesBytesExactly() = runTest {
        val bytes = ByteArray(256) { it.toByte() }
        storage.putBytes("bytes", bytes)
        assertContentEquals(bytes, storage.getBytes("bytes"))
    }

    @Test
    fun storesAnEmptyValue() = runTest {
        storage.putString("empty", "")
        assertEquals("", storage.getString("empty"))
        assertTrue(storage.contains("empty"))
    }

    @Test
    fun keepsUnicodeKeysAndValues() = runTest {
        storage.putString("clé 🔑", "valeur ✓")
        assertEquals("valeur ✓", storage.getString("clé 🔑"))
        assertEquals(setOf("clé 🔑"), storage.keys())
    }

    @Test
    fun replacesAValue() = runTest {
        storage.putString("token", "old")
        storage.putString("token", "new")
        assertEquals("new", storage.getString("token"))
        assertEquals(setOf("token"), storage.keys())
    }

    @Test
    fun removesAValue() = runTest {
        storage.putString("a", "1")
        storage.putString("b", "2")
        storage.remove("a")
        assertNull(storage.getString("a"))
        assertEquals("2", storage.getString("b"))
        storage.remove("never stored")
    }

    @Test
    fun listsKeys() = runTest {
        storage.putString("a", "1")
        storage.putString("b", "2")
        storage.putString("c", "3")
        assertEquals(setOf("a", "b", "c"), storage.keys())
    }

    @Test
    fun clearsEverything() = runTest {
        storage.putString("a", "1")
        storage.putString("b", "2")
        storage.clear()
        assertEquals(emptySet(), storage.keys())
        assertNull(storage.getString("a"))
    }

    @Test
    fun returnedBytesAreACopy() = runTest {
        storage.putBytes("bytes", byteArrayOf(1, 2, 3))
        storage.getBytes("bytes")!![0] = 9
        assertContentEquals(byteArrayOf(1, 2, 3), storage.getBytes("bytes"))
    }
}
