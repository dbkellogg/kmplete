package io.github.dbkellogg.kmplete.storage

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A [SecureStorage] that keeps values in memory, for tests and previews. Nothing
 * is encrypted and nothing outlives the object.
 */
public class InMemorySecureStorage : SecureStorage {
    private val mutex = Mutex()
    private val values = mutableMapOf<String, ByteArray>()

    override suspend fun getBytes(key: String): ByteArray? = mutex.withLock { values[key]?.copyOf() }

    override suspend fun putBytes(key: String, value: ByteArray): Unit = mutex.withLock { values[key] = value.copyOf() }

    override suspend fun remove(key: String): Unit = mutex.withLock { values.remove(key) }

    override suspend fun keys(): Set<String> = mutex.withLock { values.keys.toSet() }

    override suspend fun clear(): Unit = mutex.withLock { values.clear() }
}
