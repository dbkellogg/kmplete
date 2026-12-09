package io.github.dbkellogg.kmplete.biometrics

/**
 * Secrets that can only be read after a successful biometric scan.
 *
 * Unlike [Biometrics.authenticate], this is enforced by the device's secure
 * hardware, not by the app: the secret can't be decrypted without a real scan,
 * even on a rooted or jailbroken phone.
 *
 * - **Saving needs no prompt; reading does.**
 * - **Android**: each value is encrypted with a fresh AES key, which is wrapped
 *   by an RSA key pair in the Android Keystore. Anyone can wrap with the public
 *   key; the private key only unwraps after a strong (Class 3) biometric scan.
 * - **iOS**: each value is a Keychain item whose access control requires biometry.
 *
 * With [invalidateOnNewEnrollment] (the default), adding a fingerprint or
 * re-enrolling Face ID makes existing secrets unreadable: someone who knows the
 * passcode can't add their own face and then read them. Reading one then gives
 * [SecretResult.Invalidated] and deletes it.
 */
public interface BiometricSecrets {
    /** Stores [value] under [key], replacing any value already there. No prompt. */
    public suspend fun put(key: String, value: ByteArray)

    /** Shows [prompt] and, after a successful scan, returns the value. */
    public suspend fun get(key: String, prompt: Prompt): SecretResult

    /** Whether a secret is stored under [key]. No prompt; doesn't say whether it's still readable. */
    public suspend fun contains(key: String): Boolean

    public suspend fun remove(key: String)

    public suspend fun clear()

    public suspend fun putString(key: String, value: String): Unit = put(key, value.encodeToByteArray())
}

/**
 * Opens the biometric-protected store called [name] (1 to 64 letters, digits,
 * `.`, `_` or `-`).
 */
public fun BiometricSecrets(
    name: String = "default",
    invalidateOnNewEnrollment: Boolean = true,
): BiometricSecrets {
    require(Regex("[A-Za-z0-9._-]{1,64}").matches(name)) {
        "A store name is 1 to 64 letters, digits, '.', '_' or '-' (got \"$name\")."
    }
    return platformBiometricSecrets(name, invalidateOnNewEnrollment)
}

internal expect fun platformBiometricSecrets(name: String, invalidateOnNewEnrollment: Boolean): BiometricSecrets

public sealed interface SecretResult {
    public class Found(public val value: ByteArray) : SecretResult {
        public val string: String get() = value.decodeToString()

        override fun toString(): String = "Found(${value.size} bytes)"
    }

    /** Nothing is stored under the key. No prompt was shown. */
    public data object NotFound : SecretResult

    /** Biometrics changed since the secret was saved, so it can't be read; it has been deleted. */
    public data object Invalidated : SecretResult

    /** The scan didn't succeed: cancelled, locked out, not enrolled, and so on. */
    public data class NotAuthenticated(val result: AuthResult) : SecretResult
}
