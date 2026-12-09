package io.github.dbkellogg.kmplete.storage

/**
 * A small encrypted key-value store for secrets: tokens, keys, PINs.
 *
 * - **Android**: values are encrypted with AES-256-GCM under a key held in the
 *   Android Keystore, and stored in a private SharedPreferences file. Key names are
 *   stored as HMACs, so the file doesn't reveal what it holds.
 * - **iOS**: values are Keychain items, readable after the device's first unlock,
 *   never synced or migrated to another device.
 *
 * **Values live as long as the app is installed, on both platforms.** On iOS,
 * Keychain items normally survive an uninstall; Kmplete clears them on the first
 * launch after a reinstall, so both platforms behave the same.
 *
 * **Treat it as a store that can lose data.** If the encryption key is lost
 * (restoring a backup onto a new phone, some lock-screen changes on older Android
 * devices), values that can no longer be read are deleted and read as `null`.
 * Keep anything you can't afford to lose on your server.
 *
 * Every function can throw [SecureStorageException] when the platform's secure
 * storage fails.
 */
public interface SecureStorage {
    /** The value stored under [key], or `null` if there is none. */
    public suspend fun getBytes(key: String): ByteArray?

    /** Stores [value] under [key], replacing any value already there. */
    public suspend fun putBytes(key: String, value: ByteArray)

    /** Deletes the value stored under [key], if there is one. */
    public suspend fun remove(key: String)

    /** Every key that has a value. */
    public suspend fun keys(): Set<String>

    /** Deletes every value in this store. */
    public suspend fun clear()

    /** The string stored under [key] (as UTF-8), or `null` if there is none. */
    public suspend fun getString(key: String): String? = getBytes(key)?.decodeToString()

    /** Stores [value] under [key] as UTF-8, replacing any value already there. */
    public suspend fun putString(key: String, value: String): Unit = putBytes(key, value.encodeToByteArray())

    /** Whether [key] has a value. */
    public suspend fun contains(key: String): Boolean = getBytes(key) != null

    public companion object {
        /** The store [SecureStorage] opens when no name is given. */
        public const val DEFAULT_NAME: String = "default"
    }
}

/**
 * Opens the secure store called [name]. Stores with different names are
 * independent: clearing one leaves the others alone.
 *
 * [name] is 1 to 64 letters, digits, `.`, `_` or `-`.
 */
public fun SecureStorage(name: String = SecureStorage.DEFAULT_NAME): SecureStorage {
    require(NAME.matches(name)) {
        "A store name is 1 to 64 letters, digits, '.', '_' or '-' (got \"$name\")."
    }
    return platformSecureStorage(name)
}

/** Thrown when the platform's secure storage fails. */
public class SecureStorageException(message: String, cause: Throwable? = null) : Exception(message, cause)

private val NAME = Regex("[A-Za-z0-9._-]{1,64}")

internal expect fun platformSecureStorage(name: String): SecureStorage
