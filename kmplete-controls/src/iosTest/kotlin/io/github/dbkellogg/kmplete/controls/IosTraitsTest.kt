package io.github.dbkellogg.kmplete.controls

import androidx.compose.ui.text.input.ImeAction
import platform.UIKit.UIKeyboardTypeDecimalPad
import platform.UIKit.UIKeyboardTypeDefault
import platform.UIKit.UIKeyboardTypeEmailAddress
import platform.UIKit.UIKeyboardTypeNumberPad
import platform.UIKit.UIKeyboardTypePhonePad
import platform.UIKit.UIKeyboardTypeURL
import platform.UIKit.UIReturnKeyType
import platform.UIKit.UITextAutocapitalizationType
import platform.UIKit.UITextAutocorrectionType
import platform.UIKit.UITextContentTypeEmailAddress
import platform.UIKit.UITextContentTypeNewPassword
import platform.UIKit.UITextContentTypeOneTimeCode
import platform.UIKit.UITextContentTypePassword
import platform.UIKit.UITextContentTypeUsername
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IosTraitsTest {
    @Test
    fun keyboards() {
        assertEquals(UIKeyboardTypeDefault, TextKind.Text.iosTraits.keyboardType)
        assertEquals(UIKeyboardTypeEmailAddress, TextKind.Email.iosTraits.keyboardType)
        assertEquals(UIKeyboardTypeDefault, TextKind.Password.iosTraits.keyboardType)
        assertEquals(UIKeyboardTypeNumberPad, TextKind.OneTimeCode.iosTraits.keyboardType)
        assertEquals(UIKeyboardTypePhonePad, TextKind.Phone.iosTraits.keyboardType)
        assertEquals(UIKeyboardTypeNumberPad, TextKind.Number.iosTraits.keyboardType)
        assertEquals(UIKeyboardTypeDecimalPad, TextKind.Decimal.iosTraits.keyboardType)
        assertEquals(UIKeyboardTypeURL, TextKind.Url.iosTraits.keyboardType)
    }

    @Test
    fun autofill() {
        assertEquals(UITextContentTypePassword, TextKind.Password.iosTraits.contentType)
        assertEquals(UITextContentTypeNewPassword, TextKind.NewPassword.iosTraits.contentType)
        assertEquals(UITextContentTypeUsername, TextKind.Username.iosTraits.contentType)
        assertEquals(UITextContentTypeEmailAddress, TextKind.Email.iosTraits.contentType)
        assertEquals(UITextContentTypeOneTimeCode, TextKind.OneTimeCode.iosTraits.contentType)
        assertNull(TextKind.Text.iosTraits.contentType)
    }

    @Test
    fun followsTheSharedTraits() {
        TextKind.entries.forEach {
            assertEquals(it.traits.secure, it.iosTraits.secure, "$it")
            val corrected = it.iosTraits.autocorrection == UITextAutocorrectionType.UITextAutocorrectionTypeYes
            assertEquals(it.traits.autoCorrect, corrected, "$it")
        }
        assertEquals(UITextAutocapitalizationType.UITextAutocapitalizationTypeWords, TextKind.Name.iosTraits.autocapitalization)
        assertEquals(UITextAutocapitalizationType.UITextAutocapitalizationTypeNone, TextKind.Email.iosTraits.autocapitalization)
        assertTrue(TextKind.NewPassword.iosTraits.secure)
    }

    @Test
    fun returnKeys() {
        assertEquals(UIReturnKeyType.UIReturnKeyNext, ImeAction.Next.uiReturnKeyType)
        assertEquals(UIReturnKeyType.UIReturnKeyDone, ImeAction.Done.uiReturnKeyType)
        assertEquals(UIReturnKeyType.UIReturnKeySearch, ImeAction.Search.uiReturnKeyType)
        assertEquals(UIReturnKeyType.UIReturnKeyDefault, ImeAction.Default.uiReturnKeyType)
    }
}
