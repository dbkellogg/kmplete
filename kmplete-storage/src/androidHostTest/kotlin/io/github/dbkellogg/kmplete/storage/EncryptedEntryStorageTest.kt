package io.github.dbkellogg.kmplete.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import javax.crypto.KeyGenerator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Android store's logic and crypto, on the JVM, with software keys in place of the Keystore. */
class EncryptedEntryStorageTest : SecureStorageContract() {
    private val file = MapFile()
    private var crypto = softwareCrypto(keysAreNew = false)

    override fun newStorage(): SecureStorage = EncryptedEntryStorage(file, { crypto }, Dispatchers.Unconfined)

    @Test
    fun theFileDoesNotShowKeyNamesOrValues() = runTest {
        storage.putString("refresh-token", "s3cret-value")
        val everything = file.entries.entries.joinToString { "${it.key}=${it.value}" }
        assertFalse("refresh-token" in everything)
        assertFalse("s3cret-value" in everything)
    }

    @Test
    fun aChangedValueReadsNullAndIsDeleted() = runTest {
        storage.putString("token", "abc")
        val id = file.entries.keys.single()
        val stored = file.entries.getValue(id)
        // Flip a character in the middle of the Base64.
        val i = stored.length / 2
        file.entries[id] = stored.substring(0, i) + (if (stored[i] == 'A') 'B' else 'A') + stored.substring(i + 1)

        assertNull(storage.getString("token"))
        assertTrue(file.entries.isEmpty())
    }

    @Test
    fun aValueMovedToAnotherKeysSlotReadsNull() = runTest {
        storage.putString("a", "for a")
        storage.putString("b", "for b")
        val ids = file.entries.keys.toList()
        val first = file.entries.getValue(ids[0])
        file.entries[ids[0]] = file.entries.getValue(ids[1])
        file.entries[ids[1]] = first

        assertNull(storage.getString("a"))
        assertNull(storage.getString("b"))
    }

    @Test
    fun garbageInTheFileIsDroppedFromKeys() = runTest {
        storage.putString("good", "1")
        file.entries["junk"] = "not base64 at all!"
        assertEquals(setOf("good"), storage.keys())
        assertFalse("junk" in file.entries)
    }

    @Test
    fun newKeysStartAnEmptyStore() = runTest {
        storage.putString("token", "abc")
        // As after restoring a backup onto a new phone: the file came along, the keys didn't.
        crypto = softwareCrypto(keysAreNew = true)
        val restored = newStorage()

        assertNull(restored.getString("token"))
        assertTrue(file.entries.isEmpty())
    }

    private fun softwareCrypto(keysAreNew: Boolean) =
        JcaEntryCrypto(
            aesKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey(),
            macKey = KeyGenerator.getInstance("HmacSHA256").generateKey(),
            keysAreNew = keysAreNew,
        )
}

class MapFile : EntryFile {
    val entries = mutableMapOf<String, String>()

    override fun read(id: String) = entries[id]

    override fun readAll() = entries.toMap()

    override fun write(id: String, value: String) {
        entries[id] = value
    }

    override fun delete(id: String) {
        entries.remove(id)
    }

    override fun deleteAll() = entries.clear()
}
