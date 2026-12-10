package io.github.dbkellogg.kmplete.controls

import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TextKindTest {
    @Test
    fun onlyPasswordsAreHidden() {
        val hidden = TextKind.entries.filter { it.traits.secure }
        assertEquals(listOf(TextKind.Password, TextKind.NewPassword), hidden)
    }

    @Test
    fun onlyFreeTextIsCorrected() {
        assertEquals(listOf(TextKind.Text), TextKind.entries.filter { it.traits.autoCorrect })
    }

    @Test
    fun capitals() {
        assertEquals(KeyboardCapitalization.Sentences, TextKind.Text.traits.capitalization)
        assertEquals(KeyboardCapitalization.Words, TextKind.Name.traits.capitalization)
        (TextKind.entries - TextKind.Text - TextKind.Name).forEach {
            assertEquals(KeyboardCapitalization.None, it.traits.capitalization, "$it")
        }
    }

    @Test
    fun keyboards() {
        assertEquals(KeyboardType.Email, TextKind.Email.traits.keyboardType)
        assertEquals(KeyboardType.Password, TextKind.Password.traits.keyboardType)
        assertEquals(KeyboardType.Password, TextKind.NewPassword.traits.keyboardType)
        assertEquals(KeyboardType.Number, TextKind.OneTimeCode.traits.keyboardType)
        assertEquals(KeyboardType.Phone, TextKind.Phone.traits.keyboardType)
        assertEquals(KeyboardType.Number, TextKind.Number.traits.keyboardType)
        assertEquals(KeyboardType.Decimal, TextKind.Decimal.traits.keyboardType)
        assertEquals(KeyboardType.Uri, TextKind.Url.traits.keyboardType)
    }

    @Test
    fun autofillHints() {
        assertEquals(ContentType.Password, TextKind.Password.traits.contentType)
        assertEquals(ContentType.NewPassword, TextKind.NewPassword.traits.contentType)
        assertEquals(ContentType.Username, TextKind.Username.traits.contentType)
        assertEquals(ContentType.EmailAddress, TextKind.Email.traits.contentType)
        assertEquals(ContentType.SmsOtpCode, TextKind.OneTimeCode.traits.contentType)
        assertEquals(ContentType.PhoneNumber, TextKind.Phone.traits.contentType)
        assertEquals(ContentType.PersonFullName, TextKind.Name.traits.contentType)
        assertNull(TextKind.Text.traits.contentType)
    }

    @Test
    fun passwordsAreNeverCorrected() {
        listOf(TextKind.Password, TextKind.NewPassword).forEach {
            assertTrue(it.traits.secure)
            assertFalse(it.traits.autoCorrect)
        }
    }
}
