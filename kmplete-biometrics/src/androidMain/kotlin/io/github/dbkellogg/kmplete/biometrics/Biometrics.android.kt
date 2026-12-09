package io.github.dbkellogg.kmplete.biometrics

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import io.github.dbkellogg.kmplete.core.Kmplete
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

internal actual fun platformBiometrics(): Biometrics = AndroidBiometrics(Kmplete.applicationContext)

internal class AndroidBiometrics(private val context: Context) : Biometrics {
    override suspend fun availability(allowDevicePasscode: Boolean): Availability {
        val status = BiometricManager.from(context).canAuthenticate(authenticators(allowDevicePasscode))
        return availabilityFor(status, biometricKind(context.packageManager))
    }

    override suspend fun authenticate(prompt: Prompt, allowDevicePasscode: Boolean): AuthResult =
        when (val outcome = showPrompt(prompt, allowDevicePasscode, crypto = null)) {
            is PromptOutcome.Done -> resultFor(outcome.result)
            is PromptOutcome.NotShown -> outcome.result
        }
}

internal sealed interface PromptOutcome {
    class Done(val result: AuthenticationResult) : PromptOutcome

    class NotShown(val result: AuthResult) : PromptOutcome
}

/** Shows the prompt; with [crypto], the scan unlocks it and [AuthenticationResult.Success.crypto] returns it ready to use. */
internal suspend fun showPrompt(prompt: Prompt, allowDevicePasscode: Boolean, crypto: BiometricPrompt.CryptoObject?): PromptOutcome =
        withContext(Dispatchers.Main.immediate) {
            val activity =
                Kmplete.currentActivity
                    ?: return@withContext PromptOutcome.NotShown(
                        AuthResult.Unavailable(UnavailableReason.NoActivity, "No activity is in front of the user."),
                    )
            val launcher =
                PromptLaunchers.launcherFor(activity)
                    ?: return@withContext PromptOutcome.NotShown(
                        AuthResult.Unavailable(
                            UnavailableReason.NoActivity,
                            "The activity in front (${activity.javaClass.name}) isn't a ComponentActivity.",
                        ),
                    )
            val result =
                suspendCancellableCoroutine<AuthenticationResult?> { continuation ->
                    if (!PromptLaunchers.start(continuation)) {
                        continuation.resume(null)
                        return@suspendCancellableCoroutine
                    }
                    continuation.invokeOnCancellation { PromptLaunchers.cancel(launcher) }
                    launcher.launch(request(prompt, allowDevicePasscode, crypto))
                } ?: return@withContext PromptOutcome.NotShown(AuthResult.Error("Another prompt is already showing."))
            PromptOutcome.Done(result)
        }

private fun request(
    prompt: Prompt,
    allowDevicePasscode: Boolean,
    crypto: BiometricPrompt.CryptoObject?,
): AuthenticationRequest {
    val fallback =
        if (allowDevicePasscode) {
            AuthenticationRequest.Biometric.Fallback.DeviceCredential
        } else {
            // The library keeps its plain Cancel button internal; a custom option with
            // the same label does the job, and choosing it reads as Cancelled.
            AuthenticationRequest.Biometric.Fallback.CustomOption(prompt.cancelLabel)
        }
    return AuthenticationRequest.Biometric
        .Builder(prompt.title, fallback)
        .setSubtitle(prompt.reason)
        .setMinStrength(
            if (allowDevicePasscode && weakWithPasscodeOnly()) {
                AuthenticationRequest.Biometric.Strength.Class2
            } else {
                AuthenticationRequest.Biometric.Strength.Class3(crypto)
            },
        ).build()
}

/** Android 9 and 10 don't support a strong biometric together with the device credential. */
private fun weakWithPasscodeOnly() = Build.VERSION.SDK_INT in Build.VERSION_CODES.P..Build.VERSION_CODES.Q

internal fun authenticators(allowDevicePasscode: Boolean): Int =
    when {
        !allowDevicePasscode -> BIOMETRIC_STRONG
        weakWithPasscodeOnly() -> BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        else -> BIOMETRIC_STRONG or DEVICE_CREDENTIAL
    }

internal fun biometricKind(packages: PackageManager): BiometricKind {
    val kinds =
        buildList {
            if (packages.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) add(BiometricKind.Fingerprint)
            if (Build.VERSION.SDK_INT >= 29 && packages.hasSystemFeature(PackageManager.FEATURE_FACE)) add(BiometricKind.Face)
            if (Build.VERSION.SDK_INT >= 29 && packages.hasSystemFeature(PackageManager.FEATURE_IRIS)) add(BiometricKind.Iris)
        }
    // With more than one, Android doesn't say which the prompt will use.
    return kinds.singleOrNull() ?: BiometricKind.Unknown
}

internal fun availabilityFor(status: Int, kind: BiometricKind): Availability =
    when (status) {
        BiometricManager.BIOMETRIC_SUCCESS -> Availability.Available(kind)
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> Availability.NotEnrolled
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> Availability.NoHardware
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
            Availability.Unavailable(UnavailableReason.HardwareUnavailable, "The biometric hardware is unavailable.")
        BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED ->
            Availability.Unavailable(UnavailableReason.SecurityUpdateRequired, "The sensor needs a security update.")
        else -> Availability.Unavailable(UnavailableReason.Other, "Biometrics aren't available (status $status).")
    }

internal fun resultFor(result: AuthenticationResult): AuthResult {
    if (result.isSuccess()) return AuthResult.Success
    if (result.isCustomFallbackSelected()) return AuthResult.Cancelled
    val error = result.error() ?: return AuthResult.Error("Unexpected result: $result")
    return errorFor(error.errorCode, error.errString.toString())
}

internal fun errorFor(code: Int, message: String): AuthResult =
    when (code) {
        BiometricPrompt.ERROR_USER_CANCELED,
        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
        BiometricPrompt.ERROR_CANCELED,
        -> AuthResult.Cancelled
        BiometricPrompt.ERROR_LOCKOUT -> AuthResult.LockedOut(Lockout.Temporary)
        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> AuthResult.LockedOut(Lockout.UntilDeviceUnlock)
        BiometricPrompt.ERROR_NO_BIOMETRICS -> AuthResult.NotEnrolled
        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> AuthResult.Unavailable(UnavailableReason.NoDevicePasscode, message)
        BiometricPrompt.ERROR_HW_NOT_PRESENT,
        BiometricPrompt.ERROR_HW_UNAVAILABLE,
        -> AuthResult.Unavailable(UnavailableReason.HardwareUnavailable, message)
        BiometricPrompt.ERROR_SECURITY_UPDATE_REQUIRED ->
            AuthResult.Unavailable(UnavailableReason.SecurityUpdateRequired, message)
        else -> AuthResult.Error("$message (code $code)")
    }
