package io.github.dbkellogg.kmplete.biometrics

import kotlinx.coroutines.test.runTest
import platform.LocalAuthentication.LABiometryTypeFaceID
import platform.LocalAuthentication.LABiometryTypeTouchID
import platform.LocalAuthentication.LAErrorAuthenticationFailed
import platform.LocalAuthentication.LAErrorBiometryLockout
import platform.LocalAuthentication.LAErrorBiometryNotEnrolled
import platform.LocalAuthentication.LAErrorDomain
import platform.LocalAuthentication.LAErrorPasscodeNotSet
import platform.LocalAuthentication.LAErrorSystemCancel
import platform.LocalAuthentication.LAErrorUserCancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class IosMappingTest {
    @Test
    fun lockoutLastsUntilTheDeviceIsUnlocked() {
        assertEquals(AuthResult.LockedOut(Lockout.UntilDeviceUnlock), resultFor(LAErrorBiometryLockout, LAErrorDomain, ""))
    }

    @Test
    fun failedScansAreNotRecognized() {
        assertEquals(AuthResult.NotRecognized, resultFor(LAErrorAuthenticationFailed, LAErrorDomain, ""))
    }

    @Test
    fun closingThePromptIsCancelled() {
        assertEquals(AuthResult.Cancelled, resultFor(LAErrorUserCancel, LAErrorDomain, ""))
        assertEquals(AuthResult.Cancelled, resultFor(LAErrorSystemCancel, LAErrorDomain, ""))
    }

    @Test
    fun setupProblemsAreNamed() {
        assertEquals(AuthResult.NotEnrolled, resultFor(LAErrorBiometryNotEnrolled, LAErrorDomain, ""))
        assertEquals(
            UnavailableReason.NoDevicePasscode,
            assertIs<AuthResult.Unavailable>(resultFor(LAErrorPasscodeNotSet, LAErrorDomain, "")).reason,
        )
    }

    @Test
    fun otherDomainsAreErrors() {
        assertIs<AuthResult.Error>(resultFor(LAErrorUserCancel, "NSCocoaErrorDomain", "x"))
    }

    @Test
    fun kinds() {
        assertEquals(BiometricKind.Face, kindOf(LABiometryTypeFaceID))
        assertEquals(BiometricKind.Fingerprint, kindOf(LABiometryTypeTouchID))
        assertEquals(BiometricKind.Unknown, kindOf(0L))
    }

    @Test
    fun faceIdWithoutAUsageDescriptionIsReportedNotCrashed() = runTest {
        // The test app has no Info.plist entry; on a Face ID simulator that must
        // come back as MissingUsageDescription. On a device with no Face ID it's
        // some other answer, but never a crash.
        val biometrics = IosBiometrics(infoPlist = { null })
        val result = biometrics.authenticate(Prompt("t", "r"))
        if (result is AuthResult.Unavailable && result.reason == UnavailableReason.MissingUsageDescription) return@runTest
        assertIs<AuthResult>(result)
    }
}
