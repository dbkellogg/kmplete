package io.github.dbkellogg.kmplete.biometrics

/**
 * Face ID, Touch ID and Android biometrics.
 *
 * [authenticate] asks the user to confirm it's them and reports what happened.
 * It's a check, not protection: on a rooted or jailbroken phone the answer can be
 * faked. To protect data, use biometric-protected secure storage instead, where
 * the data can only be decrypted after a real scan.
 *
 * On iOS, Face ID needs `NSFaceIDUsageDescription` in the app's Info.plist.
 * Without it, iOS would end the app; Kmplete reports
 * [UnavailableReason.MissingUsageDescription] instead.
 */
public interface Biometrics {
    /**
     * Whether [authenticate] can work right now.
     *
     * Android doesn't report a lockout here, only from [authenticate].
     */
    public suspend fun availability(allowDevicePasscode: Boolean = false): Availability

    /**
     * Shows the system prompt and waits for the user.
     *
     * With [allowDevicePasscode], the prompt also offers the device's passcode
     * (PIN, pattern or password on Android), so lockouts mostly resolve inside
     * the prompt.
     *
     * Cancelling the calling coroutine closes the prompt.
     */
    public suspend fun authenticate(prompt: Prompt, allowDevicePasscode: Boolean = false): AuthResult
}

/** Biometrics on this device. */
public fun Biometrics(): Biometrics = platformBiometrics()

internal expect fun platformBiometrics(): Biometrics

/**
 * What the prompt says.
 *
 * Android shows [title] with [reason] beneath it. iOS shows only [reason] (under
 * the app's name), so [reason] should make sense on its own.
 */
public data class Prompt(
    val title: String,
    val reason: String,
    val cancelLabel: String = "Cancel",
)

/** The kind of biometric the device has. Android doesn't always say. */
public enum class BiometricKind { Face, Fingerprint, Iris, Unknown }

/** How long a lockout lasts. */
public enum class Lockout {
    /** Android only: biometrics come back by themselves, after about 30 seconds. */
    Temporary,

    /** Biometrics stay off until the user enters the device's passcode (PIN, pattern or password). */
    UntilDeviceUnlock,
}

/** Why biometrics can't be used. */
public enum class UnavailableReason {
    /** The device has no passcode, which biometrics (and the passcode fallback) need. */
    NoDevicePasscode,

    /** iOS: Info.plist has no `NSFaceIDUsageDescription`. A mistake in the app, not something the user can fix. */
    MissingUsageDescription,

    /** Android: no activity is in front of the user to show the prompt over. */
    NoActivity,

    /** Android: the sensor has a known security problem and needs a system update. */
    SecurityUpdateRequired,

    /** The hardware is there but busy or not working right now. */
    HardwareUnavailable,

    /** Something else the platform didn't explain. */
    Other,
}

public sealed interface Availability {
    public data class Available(val kind: BiometricKind) : Availability

    /** The device can do it, but the user hasn't set up a face or fingerprint. */
    public data object NotEnrolled : Availability

    /** The device has no biometric hardware. */
    public data object NoHardware : Availability

    public data class LockedOut(val until: Lockout) : Availability

    public data class Unavailable(val reason: UnavailableReason, val message: String) : Availability
}

public sealed interface AuthResult {
    /** The user confirmed it's them. */
    public data object Success : AuthResult

    /** The user closed the prompt, or the app or system did. Usually nothing to say. */
    public data object Cancelled : AuthResult

    /**
     * iOS: the system ended the prompt because scans didn't match. Usually iOS
     * keeps offering "Try Again" until the user cancels or is locked out; Android
     * always keeps the prompt open.
     */
    public data object NotRecognized : AuthResult

    public data class LockedOut(val until: Lockout) : AuthResult

    /** The user hasn't set up a face or fingerprint. */
    public data object NotEnrolled : AuthResult

    public data class Unavailable(val reason: UnavailableReason, val message: String) : AuthResult

    /** Anything else; [message] is the platform's, for logs rather than users. */
    public data class Error(val message: String) : AuthResult
}
