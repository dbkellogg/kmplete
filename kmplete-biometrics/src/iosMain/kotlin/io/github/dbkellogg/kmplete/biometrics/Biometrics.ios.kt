@file:OptIn(ExperimentalForeignApi::class)

package io.github.dbkellogg.kmplete.biometrics

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSBundle
import platform.Foundation.NSError
import platform.LocalAuthentication.LABiometryType
import platform.LocalAuthentication.LABiometryTypeFaceID
import platform.LocalAuthentication.LABiometryTypeOpticID
import platform.LocalAuthentication.LABiometryTypeTouchID
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAErrorAppCancel
import platform.LocalAuthentication.LAErrorAuthenticationFailed
import platform.LocalAuthentication.LAErrorBiometryDisconnected
import platform.LocalAuthentication.LAErrorBiometryLockout
import platform.LocalAuthentication.LAErrorBiometryNotAvailable
import platform.LocalAuthentication.LAErrorBiometryNotEnrolled
import platform.LocalAuthentication.LAErrorBiometryNotPaired
import platform.LocalAuthentication.LAErrorDomain
import platform.LocalAuthentication.LAErrorNotInteractive
import platform.LocalAuthentication.LAErrorPasscodeNotSet
import platform.LocalAuthentication.LAErrorSystemCancel
import platform.LocalAuthentication.LAErrorUserCancel
import platform.LocalAuthentication.LAErrorUserFallback
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthenticationWithBiometrics
import kotlin.coroutines.resume

internal actual fun platformBiometrics(): Biometrics = IosBiometrics()

internal class IosBiometrics(
    private val infoPlist: (String) -> Any? = { NSBundle.mainBundle.objectForInfoDictionaryKey(it) },
) : Biometrics {
    override suspend fun availability(allowDevicePasscode: Boolean): Availability {
        val context = LAContext()
        val error = canEvaluate(context, allowDevicePasscode)
        val kind = kindOf(context.biometryType)
        if (error == null) {
            return missingUsageDescription(context.biometryType)?.let {
                Availability.Unavailable(UnavailableReason.MissingUsageDescription, it)
            } ?: Availability.Available(kind)
        }
        return when (val result = resultFor(error.code, error.domain, error.localizedDescription)) {
            AuthResult.NotEnrolled -> Availability.NotEnrolled
            is AuthResult.LockedOut -> Availability.LockedOut(result.until)
            is AuthResult.Unavailable ->
                if (error.code == LAErrorBiometryNotAvailable && context.biometryType == NONE) {
                    Availability.NoHardware
                } else {
                    Availability.Unavailable(result.reason, result.message)
                }
            else -> Availability.Unavailable(UnavailableReason.Other, error.localizedDescription)
        }
    }

    override suspend fun authenticate(prompt: Prompt, allowDevicePasscode: Boolean): AuthResult {
        val context = LAContext()
        // biometryType is only filled in once a policy has been checked.
        canEvaluate(context, allowDevicePasscode)
        missingUsageDescription(context.biometryType)?.let {
            return AuthResult.Unavailable(UnavailableReason.MissingUsageDescription, it)
        }
        context.localizedCancelTitle = prompt.cancelLabel
        // Biometrics only: hide the "Enter Password" button iOS adds after a failed scan.
        if (!allowDevicePasscode) context.localizedFallbackTitle = ""

        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { context.invalidate() }
            context.evaluatePolicy(policy(allowDevicePasscode), prompt.reason) { success, error ->
                val result =
                    when {
                        success -> AuthResult.Success
                        error != null -> resultFor(error.code, error.domain, error.localizedDescription)
                        else -> AuthResult.Error("Failed with no error")
                    }
                if (continuation.isActive) continuation.resume(result)
            }
        }
    }

    private fun missingUsageDescription(type: LABiometryType): String? =
        if (type == LABiometryTypeFaceID && infoPlist("NSFaceIDUsageDescription") == null) {
            "Info.plist has no NSFaceIDUsageDescription; iOS ends apps that use Face ID without one."
        } else {
            null
        }
}

private const val NONE: LABiometryType = 0L

private fun policy(allowDevicePasscode: Boolean) =
    if (allowDevicePasscode) LAPolicyDeviceOwnerAuthentication else LAPolicyDeviceOwnerAuthenticationWithBiometrics

/** The reason the policy can't be used, or `null` if it can. */
private fun canEvaluate(context: LAContext, allowDevicePasscode: Boolean): NSError? =
    memScoped {
        val error = alloc<ObjCObjectVar<NSError?>>()
        if (context.canEvaluatePolicy(policy(allowDevicePasscode), error.ptr)) null else error.value
    }

internal fun kindOf(type: LABiometryType): BiometricKind =
    when (type) {
        LABiometryTypeFaceID -> BiometricKind.Face
        LABiometryTypeTouchID -> BiometricKind.Fingerprint
        LABiometryTypeOpticID -> BiometricKind.Iris
        else -> BiometricKind.Unknown
    }

internal fun resultFor(code: Long, domain: String?, message: String): AuthResult {
    if (domain != LAErrorDomain) return AuthResult.Error("$message ($domain $code)")
    return when (code) {
        LAErrorUserCancel, LAErrorSystemCancel, LAErrorAppCancel, LAErrorUserFallback -> AuthResult.Cancelled
        LAErrorAuthenticationFailed -> AuthResult.NotRecognized
        LAErrorBiometryLockout -> AuthResult.LockedOut(Lockout.UntilDeviceUnlock)
        LAErrorBiometryNotEnrolled -> AuthResult.NotEnrolled
        LAErrorPasscodeNotSet -> AuthResult.Unavailable(UnavailableReason.NoDevicePasscode, message)
        LAErrorBiometryNotAvailable, LAErrorBiometryNotPaired, LAErrorBiometryDisconnected ->
            AuthResult.Unavailable(UnavailableReason.HardwareUnavailable, message)
        LAErrorNotInteractive -> AuthResult.Unavailable(UnavailableReason.Other, message)
        else -> AuthResult.Error("$message (code $code)")
    }
}
