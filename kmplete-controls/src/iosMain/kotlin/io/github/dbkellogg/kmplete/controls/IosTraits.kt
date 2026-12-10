package io.github.dbkellogg.kmplete.controls

import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import platform.UIKit.UIKeyboardType
import platform.UIKit.UIKeyboardTypeASCIICapable
import platform.UIKit.UIKeyboardTypeDecimalPad
import platform.UIKit.UIKeyboardTypeDefault
import platform.UIKit.UIKeyboardTypeEmailAddress
import platform.UIKit.UIKeyboardTypeNumberPad
import platform.UIKit.UIKeyboardTypePhonePad
import platform.UIKit.UIKeyboardTypeURL
import platform.UIKit.UIReturnKeyType
import platform.UIKit.UITextAutocapitalizationType
import platform.UIKit.UITextAutocorrectionType
import platform.UIKit.UITextContentType
import platform.UIKit.UITextContentTypeEmailAddress
import platform.UIKit.UITextContentTypeName
import platform.UIKit.UITextContentTypeNewPassword
import platform.UIKit.UITextContentTypeOneTimeCode
import platform.UIKit.UITextContentTypePassword
import platform.UIKit.UITextContentTypeTelephoneNumber
import platform.UIKit.UITextContentTypeURL
import platform.UIKit.UITextContentTypeUsername
import platform.UIKit.UIResponder
import platform.UIKit.UITextInputTraitsProtocol
import platform.UIKit.UITextSpellCheckingType
import platform.UIKit.reloadInputViews

/** What a [TextKind] sets on a UITextField. Built from the shared [KindTraits], so the two styles agree. */
internal class IosTraits(
    val keyboardType: UIKeyboardType,
    val autocapitalization: UITextAutocapitalizationType,
    val autocorrection: UITextAutocorrectionType,
    val secure: Boolean,
    val contentType: UITextContentType?,
)

internal val TextKind.iosTraits: IosTraits
    get() {
        val shared = traits
        return IosTraits(
            keyboardType = shared.keyboardType.uiKeyboardType,
            autocapitalization = shared.capitalization.uiAutocapitalization,
            autocorrection =
                if (shared.autoCorrect) {
                    UITextAutocorrectionType.UITextAutocorrectionTypeYes
                } else {
                    UITextAutocorrectionType.UITextAutocorrectionTypeNo
                },
            secure = shared.secure,
            contentType = uiContentType,
        )
    }

private val TextKind.uiContentType: UITextContentType?
    get() =
        when (this) {
            TextKind.Text, TextKind.Number, TextKind.Decimal -> null
            TextKind.Name -> UITextContentTypeName
            TextKind.Email -> UITextContentTypeEmailAddress
            TextKind.Username -> UITextContentTypeUsername
            TextKind.Password -> UITextContentTypePassword
            TextKind.NewPassword -> UITextContentTypeNewPassword
            TextKind.OneTimeCode -> UITextContentTypeOneTimeCode
            TextKind.Phone -> UITextContentTypeTelephoneNumber
            TextKind.Url -> UITextContentTypeURL
        }

internal val KeyboardType.uiKeyboardType: UIKeyboardType
    get() =
        when (this) {
            KeyboardType.Email -> UIKeyboardTypeEmailAddress
            KeyboardType.Number, KeyboardType.NumberPassword -> UIKeyboardTypeNumberPad
            KeyboardType.Decimal -> UIKeyboardTypeDecimalPad
            KeyboardType.Phone -> UIKeyboardTypePhonePad
            KeyboardType.Uri -> UIKeyboardTypeURL
            KeyboardType.Ascii -> UIKeyboardTypeASCIICapable
            else -> UIKeyboardTypeDefault
        }

private val KeyboardCapitalization.uiAutocapitalization: UITextAutocapitalizationType
    get() =
        when (this) {
            KeyboardCapitalization.Characters -> UITextAutocapitalizationType.UITextAutocapitalizationTypeAllCharacters
            KeyboardCapitalization.Words -> UITextAutocapitalizationType.UITextAutocapitalizationTypeWords
            KeyboardCapitalization.Sentences -> UITextAutocapitalizationType.UITextAutocapitalizationTypeSentences
            else -> UITextAutocapitalizationType.UITextAutocapitalizationTypeNone
        }

internal val ImeAction.uiReturnKeyType: UIReturnKeyType
    get() =
        when (this) {
            ImeAction.Done -> UIReturnKeyType.UIReturnKeyDone
            ImeAction.Next -> UIReturnKeyType.UIReturnKeyNext
            ImeAction.Go -> UIReturnKeyType.UIReturnKeyGo
            ImeAction.Search -> UIReturnKeyType.UIReturnKeySearch
            ImeAction.Send -> UIReturnKeyType.UIReturnKeySend
            else -> UIReturnKeyType.UIReturnKeyDefault
        }

/**
 * Sets the keyboard and AutoFill for [kind], and the Return key for [imeAction].
 * Only what changed is set: setting secureTextEntry again would clear the text.
 * Works on a UITextField and a UITextView alike.
 */
internal fun <T> T.configure(
    kind: TextKind,
    imeAction: ImeAction,
) where T : UIResponder, T : UITextInputTraitsProtocol {
    val t = kind.iosTraits
    val returnKey = imeAction.uiReturnKeyType
    var keyboardChanged = false
    if (keyboardType != t.keyboardType) {
        keyboardType = t.keyboardType
        keyboardChanged = true
    }
    if (returnKeyType != returnKey) {
        returnKeyType = returnKey
        keyboardChanged = true
    }
    if (autocapitalizationType != t.autocapitalization) autocapitalizationType = t.autocapitalization
    if (autocorrectionType != t.autocorrection) autocorrectionType = t.autocorrection
    val spelling = if (t.autocorrection == UITextAutocorrectionType.UITextAutocorrectionTypeYes) UITextSpellCheckingType.UITextSpellCheckingTypeDefault else UITextSpellCheckingType.UITextSpellCheckingTypeNo
    if (spellCheckingType != spelling) spellCheckingType = spelling
    if (secureTextEntry != t.secure) secureTextEntry = t.secure
    if (textContentType != t.contentType) textContentType = t.contentType
    // A keyboard that's already showing only picks up a new layout when asked.
    if (keyboardChanged && isFirstResponder()) reloadInputViews()
}
