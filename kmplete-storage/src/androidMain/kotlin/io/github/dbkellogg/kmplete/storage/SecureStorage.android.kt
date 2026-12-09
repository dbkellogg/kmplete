package io.github.dbkellogg.kmplete.storage

import android.content.Context
import android.content.SharedPreferences
import io.github.dbkellogg.kmplete.core.Kmplete

internal actual fun platformSecureStorage(name: String): SecureStorage {
    val context = Kmplete.applicationContext
    return EncryptedEntryStorage(
        file = SharedPreferencesFile(context.getSharedPreferences("kmplete_storage_$name", Context.MODE_PRIVATE)),
        openCrypto = { keystoreCrypto("kmplete.storage.$name") },
    )
}

private class SharedPreferencesFile(private val prefs: SharedPreferences) : EntryFile {
    override fun read(id: String): String? = prefs.getString(id, null)

    override fun readAll(): Map<String, String> =
        buildMap { prefs.all.forEach { (id, value) -> if (value is String) put(id, value) } }

    override fun write(id: String, value: String) = save { putString(id, value) }

    override fun delete(id: String) = save { remove(id) }

    override fun deleteAll() = save { clear() }

    // commit, not apply: callers are already off the main thread, and a caller that
    // was told a value is stored should be able to count on it.
    private fun save(change: SharedPreferences.Editor.() -> Unit) {
        if (!prefs.edit().apply(change).commit()) {
            throw SecureStorageException("Couldn't write the secure store's file.")
        }
    }
}
