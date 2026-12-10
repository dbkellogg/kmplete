package io.github.dbkellogg.kmplete.controls

import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType

/**
 * What a text field holds. One kind sets the keyboard, capitalisation,
 * autocorrection, hiding of the text and the AutoFill hint together, the same
 * way on both platforms and in both [TextFieldStyle]s.
 */
public enum class TextKind {
    /** Free text: sentence capitals and autocorrection. */
    Text,

    /** A person's full name: word capitals, no autocorrection. */
    Name,

    Email,

    /** A sign-in name for an existing account. */
    Username,

    /** An existing account's password: hidden, offered from saved passwords. */
    Password,

    /** A password being chosen: hidden, and the system may suggest a strong one. */
    NewPassword,

    /** A code sent by text message; the system may offer it from Messages. */
    OneTimeCode,

    Phone,

    /** Whole numbers. On iPhone the number pad has no Return key. */
    Number,

    /** Numbers with a decimal point. On iPhone the decimal pad has no Return key. */
    Decimal,

    Url,
}

/** Everything a [TextKind] decides, in Compose's terms. */
internal class KindTraits(
    val keyboardType: KeyboardType,
    val capitalization: KeyboardCapitalization,
    val autoCorrect: Boolean,
    val secure: Boolean,
    val contentType: ContentType?,
)

internal val TextKind.traits: KindTraits
    get() =
        when (this) {
            TextKind.Text -> KindTraits(KeyboardType.Text, KeyboardCapitalization.Sentences, autoCorrect = true, secure = false, contentType = null)
            TextKind.Name -> KindTraits(KeyboardType.Text, KeyboardCapitalization.Words, autoCorrect = false, secure = false, contentType = ContentType.PersonFullName)
            TextKind.Email -> plain(KeyboardType.Email, ContentType.EmailAddress)
            TextKind.Username -> plain(KeyboardType.Text, ContentType.Username)
            TextKind.Password -> KindTraits(KeyboardType.Password, KeyboardCapitalization.None, autoCorrect = false, secure = true, contentType = ContentType.Password)
            TextKind.NewPassword -> KindTraits(KeyboardType.Password, KeyboardCapitalization.None, autoCorrect = false, secure = true, contentType = ContentType.NewPassword)
            TextKind.OneTimeCode -> plain(KeyboardType.Number, ContentType.SmsOtpCode)
            TextKind.Phone -> plain(KeyboardType.Phone, ContentType.PhoneNumber)
            TextKind.Number -> plain(KeyboardType.Number, null)
            TextKind.Decimal -> plain(KeyboardType.Decimal, null)
            TextKind.Url -> plain(KeyboardType.Uri, null)
        }

/** No capitals, no autocorrection, shown. */
private fun plain(
    keyboardType: KeyboardType,
    contentType: ContentType?,
) = KindTraits(keyboardType, KeyboardCapitalization.None, autoCorrect = false, secure = false, contentType = contentType)
