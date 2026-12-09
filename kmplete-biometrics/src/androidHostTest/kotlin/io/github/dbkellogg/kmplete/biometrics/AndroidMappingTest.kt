package io.github.dbkellogg.kmplete.biometrics

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class AndroidMappingTest {
    @Test
    fun lockoutsKeepTheirLength() {
        assertEquals(AuthResult.LockedOut(Lockout.Temporary), errorFor(BiometricPrompt.ERROR_LOCKOUT, ""))
        assertEquals(AuthResult.LockedOut(Lockout.UntilDeviceUnlock), errorFor(BiometricPrompt.ERROR_LOCKOUT_PERMANENT, ""))
    }

    @Test
    fun everyWayOfClosingThePromptIsCancelled() {
        for (code in listOf(BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_CANCELED)) {
            assertEquals(AuthResult.Cancelled, errorFor(code, ""), "code $code")
        }
    }

    @Test
    fun setupProblemsAreNamed() {
        assertEquals(AuthResult.NotEnrolled, errorFor(BiometricPrompt.ERROR_NO_BIOMETRICS, ""))
        assertEquals(
            UnavailableReason.NoDevicePasscode,
            assertIs<AuthResult.Unavailable>(errorFor(BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL, "")).reason,
        )
        assertEquals(
            UnavailableReason.HardwareUnavailable,
            assertIs<AuthResult.Unavailable>(errorFor(BiometricPrompt.ERROR_HW_UNAVAILABLE, "")).reason,
        )
    }

    @Test
    fun anythingElseIsAnErrorWithItsCode() {
        val error = assertIs<AuthResult.Error>(errorFor(BiometricPrompt.ERROR_TIMEOUT, "Timed out"))
        assertEquals("Timed out (code ${BiometricPrompt.ERROR_TIMEOUT})", error.message)
    }

    @Test
    fun availabilityStatuses() {
        assertEquals(
            Availability.Available(BiometricKind.Fingerprint),
            availabilityFor(BiometricManager.BIOMETRIC_SUCCESS, BiometricKind.Fingerprint),
        )
        assertEquals(Availability.NotEnrolled, availabilityFor(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED, BiometricKind.Unknown))
        assertEquals(Availability.NoHardware, availabilityFor(BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE, BiometricKind.Unknown))
        assertEquals(
            UnavailableReason.SecurityUpdateRequired,
            assertIs<Availability.Unavailable>(
                availabilityFor(BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED, BiometricKind.Unknown),
            ).reason,
        )
    }
}
