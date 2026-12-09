package io.github.dbkellogg.kmplete.biometrics

/**
 * A [Biometrics] for tests and previews: it answers with whatever you set, and
 * remembers the prompts it was asked to show.
 */
public class FakeBiometrics(
    public var availability: Availability = Availability.Available(BiometricKind.Fingerprint),
    public var result: AuthResult = AuthResult.Success,
) : Biometrics {
    private val shown = mutableListOf<Prompt>()

    /** Every prompt [authenticate] was called with, oldest first. */
    public val prompts: List<Prompt> get() = shown.toList()

    override suspend fun availability(allowDevicePasscode: Boolean): Availability = availability

    override suspend fun authenticate(prompt: Prompt, allowDevicePasscode: Boolean): AuthResult {
        shown += prompt
        return result
    }
}
