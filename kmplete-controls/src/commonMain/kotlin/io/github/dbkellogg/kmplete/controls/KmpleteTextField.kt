package io.github.dbkellogg.kmplete.controls

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation

/** How a [KmpleteTextField] looks. */
public enum class TextFieldStyle {
    /**
     * The platform's own control. On iOS that's a real UITextField, with the
     * iOS edit menu, AutoFill and the floating cursor. On Android it's the
     * Material field, which is Android's own look.
     */
    Native,

    /**
     * Compose's Material field on both platforms, following your MaterialTheme.
     * It's the same field you'd get from OutlinedTextField: this style only adds
     * the [TextKind] settings, so a screen can switch styles with one argument.
     */
    Themed,
}

/**
 * A text field. [kind] sets the keyboard, AutoFill and hiding of the text;
 * [style] picks the platform's own control or Compose's themed one.
 *
 * One line by default. With [maxLines] above 1 it grows with the text from
 * [minLines] to [maxLines] lines, then scrolls; on iOS the native style is
 * then a UITextView. Passwords are one line only.
 *
 * [imeAction] picks the Return key. On more than one line, Return adds a line
 * unless [imeAction] is set to something other than Default. When [onImeAction] is null, Next and
 * Previous move focus and the others close the keyboard, as in Compose.
 * It fills the width unless [modifier] sets one, in both styles.
 * Focus works through the usual modifiers, such as `Modifier.focusRequester`,
 * in both styles.
 */
@Composable
public fun KmpleteTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    kind: TextKind = TextKind.Text,
    placeholder: String? = null,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Default,
    onImeAction: (() -> Unit)? = null,
    style: TextFieldStyle = TextFieldStyle.Native,
    minLines: Int = 1,
    maxLines: Int = 1,
) {
    checkLines(kind, minLines, maxLines)
    when (style) {
        TextFieldStyle.Native -> PlatformTextField(value, onValueChange, modifier, kind, placeholder, enabled, imeAction, onImeAction, minLines, maxLines)
        TextFieldStyle.Themed -> ThemedTextField(value, onValueChange, modifier, kind, placeholder, enabled, imeAction, onImeAction, minLines, maxLines)
    }
}

internal fun checkLines(
    kind: TextKind,
    minLines: Int,
    maxLines: Int,
) {
    require(minLines >= 1 && maxLines >= minLines) { "Lines must be 1 <= minLines <= maxLines; got $minLines and $maxLines" }
    require(maxLines == 1 || !kind.traits.secure) { "A $kind field is one line only; got maxLines = $maxLines" }
}

/** The platform's own control; Android's is the Material field. */
@Composable
internal expect fun PlatformTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    kind: TextKind,
    placeholder: String?,
    enabled: Boolean,
    imeAction: ImeAction,
    onImeAction: (() -> Unit)?,
    minLines: Int,
    maxLines: Int,
)

@Composable
internal fun ThemedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    kind: TextKind,
    placeholder: String?,
    enabled: Boolean,
    imeAction: ImeAction,
    onImeAction: (() -> Unit)?,
    minLines: Int,
    maxLines: Int,
) {
    val traits = kind.traits
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = (traits.contentType?.let { type -> modifier.semantics { contentType = type } } ?: modifier).fillMaxWidth(),
        enabled = enabled,
        placeholder = placeholder?.let { { Text(it) } },
        visualTransformation = if (traits.secure) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions =
            KeyboardOptions(
                capitalization = traits.capitalization,
                autoCorrectEnabled = traits.autoCorrect,
                keyboardType = traits.keyboardType,
                imeAction = imeAction,
            ),
        keyboardActions = onImeAction?.let { action -> KeyboardActions(onAny = { action() }) } ?: KeyboardActions.Default,
        singleLine = maxLines == 1,
        minLines = minLines,
        maxLines = maxLines,
    )
}
