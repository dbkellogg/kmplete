package io.github.dbkellogg.kmplete.biometrics

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class FakeBiometricsTest {
    @Test
    fun answersWithWhatItWasGivenAndRecordsPrompts() = runTest {
        val fake = FakeBiometrics(result = AuthResult.LockedOut(Lockout.Temporary))
        val prompt = Prompt("Unlock", "Confirm it's you")

        assertEquals(AuthResult.LockedOut(Lockout.Temporary), fake.authenticate(prompt))
        assertEquals(listOf(prompt), fake.prompts)

        fake.availability = Availability.NotEnrolled
        assertEquals(Availability.NotEnrolled, fake.availability())
    }
}
