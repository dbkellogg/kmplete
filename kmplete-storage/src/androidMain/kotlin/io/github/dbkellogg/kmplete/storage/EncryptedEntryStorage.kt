package io.github.dbkellogg.kmplete.storage

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException
import kotlin.io.encoding.Base64

/**
 * The Android store: each entry is sealed by [EntryCrypto] and kept in an [EntryFile].
 *
 * An entry's id is an HMAC of its key, so the file doesn't show the key names. The
 * sealed value holds the key name and the value, and is bound to its id (as GCM
 * associated data), so an entry can't be moved to another key's slot.
 */
internal class EncryptedEntryStorage(
    private val file: EntryFile,
    private val openCrypto: () -> EntryCrypto,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SecureStorage {
    private val mutex = Mutex()
    private var crypto: EntryCrypto? = null

    override suspend fun getBytes(key: String): ByteArray? =
        locked { crypto ->
            val id = crypto.entryId(key)
            val stored = file.read(id) ?: return@locked null
            val entry = unseal(crypto, id, stored)
            if (entry == null || entry.key != key) {
                file.delete(id)
                null
            } else {
                entry.value
            }
        }

    override suspend fun putBytes(key: String, value: ByteArray) {
        locked { crypto ->
            val id = crypto.entryId(key)
            val sealed = crypto.seal(Entry(key, value).encode(), id.encodeToByteArray())
            file.write(id, Base64.encode(sealed))
        }
    }

    override suspend fun remove(key: String) {
        locked { crypto -> file.delete(crypto.entryId(key)) }
    }

    override suspend fun keys(): Set<String> =
        locked { crypto ->
            buildSet {
                for ((id, stored) in file.readAll()) {
                    val entry = unseal(crypto, id, stored)
                    if (entry == null || crypto.entryId(entry.key) != id) file.delete(id) else add(entry.key)
                }
            }
        }

    override suspend fun clear() {
        locked { file.deleteAll() }
    }

    private suspend fun <T> locked(block: (EntryCrypto) -> T): T =
        withContext(io) {
            mutex.withLock {
                try {
                    block(crypto())
                } catch (e: SecureStorageException) {
                    throw e
                } catch (e: GeneralSecurityException) {
                    throw SecureStorageException("The Android Keystore failed.", e)
                }
            }
        }

    private fun crypto(): EntryCrypto =
        crypto ?: openCrypto().also {
            // New keys can't read anything sealed under the old ones.
            if (it.keysAreNew) file.deleteAll()
            crypto = it
        }

    /** The entry, or `null` if [stored] is damaged or was sealed for another id. */
    private fun unseal(crypto: EntryCrypto, id: String, stored: String): Entry? =
        try {
            Entry.decode(crypto.open(Base64.decode(stored), id.encodeToByteArray()))
        } catch (_: AEADBadTagException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
}

/** What one stored value holds. */
internal class Entry(val key: String, val value: ByteArray) {
    fun encode(): ByteArray {
        val name = key.encodeToByteArray()
        val out = ByteArray(HEADER + name.size + value.size)
        out[0] = VERSION
        out[1] = (name.size ushr 24).toByte()
        out[2] = (name.size ushr 16).toByte()
        out[3] = (name.size ushr 8).toByte()
        out[4] = name.size.toByte()
        name.copyInto(out, HEADER)
        value.copyInto(out, HEADER + name.size)
        return out
    }

    companion object {
        private const val VERSION: Byte = 1
        private const val HEADER = 5

        /** @throws IllegalArgumentException if [bytes] isn't an encoded entry. */
        fun decode(bytes: ByteArray): Entry {
            require(bytes.size >= HEADER && bytes[0] == VERSION) { "Not an entry" }
            val length =
                (bytes[1].toInt() and 0xff shl 24) or (bytes[2].toInt() and 0xff shl 16) or
                    (bytes[3].toInt() and 0xff shl 8) or (bytes[4].toInt() and 0xff)
            require(length >= 0 && HEADER + length <= bytes.size) { "Not an entry" }
            val key = bytes.decodeToString(HEADER, HEADER + length, throwOnInvalidSequence = true)
            return Entry(key, bytes.copyOfRange(HEADER + length, bytes.size))
        }
    }
}

/** Where sealed entries are kept: id -> Base64 of the sealed bytes. */
internal interface EntryFile {
    fun read(id: String): String?

    fun readAll(): Map<String, String>

    fun write(id: String, value: String)

    fun delete(id: String)

    fun deleteAll()
}
