@file:OptIn(ExperimentalForeignApi::class)

package io.github.dbkellogg.kmplete.biometrics

import io.github.dbkellogg.kmplete.storage.SecureStorage
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.create
import platform.LocalAuthentication.LAContext
import platform.Security.SecAccessControlCreateWithFlags
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecAuthFailed
import platform.Security.errSecInteractionNotAllowed
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.errSecUserCanceled
import platform.Security.kSecAccessControlBiometryAny
import platform.Security.kSecAccessControlBiometryCurrentSet
import platform.Security.kSecAttrAccessControl
import platform.Security.kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecUseAuthenticationContext
import platform.Security.kSecValueData
import platform.darwin.DISPATCH_QUEUE_PRIORITY_DEFAULT
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.posix.memcpy
import kotlin.coroutines.resume

internal actual fun platformBiometricSecrets(name: String, invalidateOnNewEnrollment: Boolean): BiometricSecrets =
    IosBiometricSecrets(name, invalidateOnNewEnrollment)

/**
 * Each value is a Keychain item whose access control requires biometry
 * (the current set of faces or fingers, with [invalidateOnNewEnrollment]).
 *
 * iOS can't tell "never saved" from "no longer readable": an item that new
 * biometrics locked away just isn't found. A plain marker in [SecureStorage]
 * records what was saved, so a missing item with a marker is [SecretResult.Invalidated].
 */
internal class IosBiometricSecrets(
    name: String,
    private val invalidateOnNewEnrollment: Boolean,
) : BiometricSecrets {
    private val service = "kmplete.secrets.$name"
    private val markers = SecureStorage("kmplete.secrets.$name.saved")
    private val biometrics = Biometrics()

    override suspend fun put(key: String, value: ByteArray) {
        withContext(Dispatchers.Default) {
            cf {
                SecItemDelete(query(key))
                val access =
                    SecAccessControlCreateWithFlags(
                        null,
                        kSecAttrAccessibleWhenPasscodeSetThisDeviceOnly,
                        if (invalidateOnNewEnrollment) kSecAccessControlBiometryCurrentSet else kSecAccessControlBiometryAny,
                        null,
                    ) ?: error("Couldn't create the access control.")
                own(access)
                val item = query(key)
                CFDictionaryAddValue(item, kSecAttrAccessControl, access)
                CFDictionaryAddValue(item, kSecValueData, retain(value.toNSData()))
                val status = SecItemAdd(item, null)
                if (status != errSecSuccess) error("The Keychain couldn't save the secret (OSStatus $status).")
            }
        }
        markers.putBytes(key, ByteArray(0))
    }

    override suspend fun get(key: String, prompt: Prompt): SecretResult {
        if (!markers.contains(key)) return SecretResult.NotFound

        // An item that biometry locks away reads as not found; check first that
        // biometrics are usable at all, so "not enrolled" isn't taken for "invalidated".
        when (val availability = biometrics.availability()) {
            is Availability.Available -> Unit
            Availability.NotEnrolled -> return SecretResult.NotAuthenticated(AuthResult.NotEnrolled)
            Availability.NoHardware ->
                return SecretResult.NotAuthenticated(AuthResult.Unavailable(UnavailableReason.HardwareUnavailable, "No biometric hardware."))
            is Availability.LockedOut -> return SecretResult.NotAuthenticated(AuthResult.LockedOut(availability.until))
            is Availability.Unavailable ->
                return SecretResult.NotAuthenticated(AuthResult.Unavailable(availability.reason, availability.message))
        }

        val context =
            LAContext().apply {
                localizedReason = prompt.reason
                localizedCancelTitle = prompt.cancelLabel
                localizedFallbackTitle = ""
            }
        val (status, data) =
            suspendCancellableCoroutine { continuation ->
                continuation.invokeOnCancellation { context.invalidate() }
                // SecItemCopyMatching blocks while the prompt is up.
                dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_DEFAULT.convert(), 0u)) {
                    val read = read(key, context)
                    if (continuation.isActive) continuation.resume(read)
                }
            }
        return when (status) {
            errSecSuccess -> SecretResult.Found(data!!)
            errSecItemNotFound -> {
                remove(key)
                SecretResult.Invalidated
            }
            errSecUserCanceled -> SecretResult.NotAuthenticated(AuthResult.Cancelled)
            errSecAuthFailed -> SecretResult.NotAuthenticated(AuthResult.NotRecognized)
            errSecInteractionNotAllowed ->
                SecretResult.NotAuthenticated(AuthResult.Unavailable(UnavailableReason.Other, "The app can't show a prompt right now."))
            else -> SecretResult.NotAuthenticated(AuthResult.Error("Keychain read failed (OSStatus $status)."))
        }
    }

    override suspend fun contains(key: String): Boolean = markers.contains(key)

    override suspend fun remove(key: String) {
        withContext(Dispatchers.Default) { cf { SecItemDelete(query(key)) } }
        markers.remove(key)
    }

    override suspend fun clear() {
        withContext(Dispatchers.Default) { cf { SecItemDelete(query(key = null)) } }
        markers.clear()
    }

    private fun read(key: String, context: LAContext): Pair<Int, ByteArray?> =
        cf {
            val query = query(key)
            CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
            CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
            CFDictionaryAddValue(query, kSecUseAuthenticationContext, retain(context))
            memScoped {
                val result = alloc<CFTypeRefVar>()
                val status = SecItemCopyMatching(query, result.ptr)
                status to if (status == errSecSuccess) (CFBridgingRelease(result.value) as NSData).toByteArray() else null
            }
        }

    private fun CfScope.query(key: String?): CFMutableDictionaryRef? {
        val query = dictionary()
        CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionaryAddValue(query, kSecAttrService, retain(service))
        if (key != null) CFDictionaryAddValue(query, kSecAttrAccount, retain(key))
        return query
    }
}

/** Collects the Core Foundation objects a block makes, and releases them after it. */
private class CfScope {
    private val owned = mutableListOf<CFTypeRef?>()

    fun dictionary(): CFMutableDictionaryRef? =
        CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
            .also { owned += it }

    fun retain(value: Any): CFTypeRef? = CFBridgingRetain(value).also { owned += it }

    fun own(ref: CFTypeRef?) {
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
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    return ByteArray(size).apply { usePinned { memcpy(it.addressOf(0), bytes, length) } }
}
