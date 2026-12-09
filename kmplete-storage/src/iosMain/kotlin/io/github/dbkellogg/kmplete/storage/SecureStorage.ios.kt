@file:OptIn(ExperimentalForeignApi::class)

package io.github.dbkellogg.kmplete.storage

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFArrayGetCount
import platform.CoreFoundation.CFArrayGetValueAtIndex
import platform.CoreFoundation.CFArrayRef
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryGetValue
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanFalse
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecAttrSynchronizable
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitAll
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnAttributes
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.darwin.OSStatus
import platform.posix.memcpy

internal actual fun platformSecureStorage(name: String): SecureStorage = KeychainStorage("kmplete.storage.$name")

/**
 * Each value is a generic-password Keychain item: the service is the store, the
 * account is the key.
 */
internal class KeychainStorage(private val service: String) : SecureStorage {
    private val mutex = Mutex()
    private var checkedInstall = false

    override suspend fun getBytes(key: String): ByteArray? =
        locked {
            cf {
                val query = query(key)
                CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
                CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
                memScoped {
                    val result = alloc<CFTypeRefVar>()
                    when (val status = SecItemCopyMatching(query, result.ptr)) {
                        errSecSuccess -> (CFBridgingRelease(result.value) as NSData).toByteArray()
                        errSecItemNotFound -> null
                        else -> fail("read", status)
                    }
                }
            }
        }

    override suspend fun putBytes(key: String, value: ByteArray) {
        locked {
            cf {
                val query = query(key)
                val data = retain(value.toNSData())
                val update = dictionary()
                CFDictionaryAddValue(update, kSecValueData, data)
                when (val status = SecItemUpdate(query, update)) {
                    errSecSuccess -> Unit
                    errSecItemNotFound -> {
                        CFDictionaryAddValue(query, kSecValueData, data)
                        CFDictionaryAddValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                        val added = SecItemAdd(query, null)
                        if (added != errSecSuccess) fail("write", added)
                    }
                    else -> fail("write", status)
                }
            }
        }
    }

    override suspend fun remove(key: String) {
        locked { cf { delete(query(key)) } }
    }

    override suspend fun keys(): Set<String> =
        locked {
            cf {
                val query = query(key = null)
                CFDictionaryAddValue(query, kSecReturnAttributes, kCFBooleanTrue)
                CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitAll)
                memScoped {
                    val result = alloc<CFTypeRefVar>()
                    when (val status = SecItemCopyMatching(query, result.ptr)) {
                        errSecSuccess -> {
                            val items: CFArrayRef? = result.value?.let { release(it); it.reinterpret() }
                            buildSet {
                                for (i in 0 until CFArrayGetCount(items)) {
                                    val item: CFDictionaryRef? = CFArrayGetValueAtIndex(items, i)?.reinterpret()
                                    val account = CFDictionaryGetValue(item, kSecAttrAccount) ?: continue
                                    add(CFBridgingRelease(CFRetain(account)) as String)
                                }
                            }
                        }
                        errSecItemNotFound -> emptySet()
                        else -> fail("list", status)
                    }
                }
            }
        }

    override suspend fun clear() {
        locked { cf { delete(query(key = null)) } }
    }

    private suspend fun <T> locked(block: () -> T): T =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                clearIfReinstalled()
                block()
            }
        }

    /**
     * Keychain items outlive the app; Android's storage doesn't. A flag in
     * NSUserDefaults (which an uninstall does remove) tells a reinstall from a
     * relaunch, and a reinstall starts with an empty store, as on Android.
     */
    private fun clearIfReinstalled() {
        if (checkedInstall) return
        val defaults = NSUserDefaults.standardUserDefaults
        val flag = "$service.installed"
        if (!defaults.boolForKey(flag)) {
            cf { delete(query(key = null)) }
            defaults.setBool(true, forKey = flag)
        }
        checkedInstall = true
    }

    /** The query for one item ([key]) or for every item in this store (`null`). */
    private fun CfScope.query(key: String?): CFMutableDictionaryRef? {
        val query = dictionary()
        CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionaryAddValue(query, kSecAttrService, retain(service))
        CFDictionaryAddValue(query, kSecAttrSynchronizable, kCFBooleanFalse)
        if (key != null) CFDictionaryAddValue(query, kSecAttrAccount, retain(key))
        return query
    }

    private fun delete(query: CFDictionaryRef?) {
        val status = SecItemDelete(query)
        if (status != errSecSuccess && status != errSecItemNotFound) fail("delete", status)
    }

    private fun fail(action: String, status: OSStatus): Nothing =
        throw SecureStorageException("The Keychain couldn't $action the item (OSStatus $status).")
}

/** Collects the Core Foundation objects a block makes, and releases them after it. */
private class CfScope {
    private val owned = mutableListOf<CFTypeRef?>()

    fun dictionary(): CFMutableDictionaryRef? =
        CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
            .also { owned += it }

    /** A Core Foundation reference to [value] (a String or NSData), released after the block. */
    fun retain(value: Any): CFTypeRef? = CFBridgingRetain(value).also { owned += it }

    fun release(ref: CFTypeRef) {
        owned += ref
    }

    fun close() = owned.forEach { if (it != null) CFRelease(it) }
}

private inline fun <T> cf(block: CfScope.() -> T): T {
    val scope = CfScope()
    try {
        return scope.block()
    } finally {
        scope.close()
    }
}

private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) {
        NSData()
    } else {
        usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }
    }

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    return ByteArray(size).apply { usePinned { memcpy(it.addressOf(0), bytes, length) } }
}
