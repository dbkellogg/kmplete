@file:OptIn(ExperimentalForeignApi::class)

package io.github.dbkellogg.kmplete.controls

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSNotificationCenter
import platform.UIKit.UIFont
import platform.UIKit.UIFontTextStyleBody
import platform.UIKit.UITextBorderStyle
import platform.UIKit.UITextField
import platform.UIKit.UITextFieldDelegateProtocol
import platform.UIKit.UITextFieldTextDidChangeNotification
import platform.darwin.NSObject
import kotlin.math.max

// The space a rounded-rect UITextField keeps around its text, and the height
// Apple's guidelines give a touch target.
private const val VERTICAL_PADDING = 14.0
internal const val MIN_HEIGHT = 44.0

/** A UITextField for one line, a UITextView for more. Both join Compose's focus through [FocusLink]. */
@Composable
internal actual fun PlatformTextField(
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
    if (maxLines > 1) {
        MultiLineTextField(value, onValueChange, modifier, kind, placeholder, enabled, imeAction, onImeAction, minLines, maxLines)
    } else {
        SingleLineTextField(value, onValueChange, modifier, kind, placeholder, enabled, imeAction, onImeAction)
    }
}

@Composable
private fun SingleLineTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    kind: TextKind,
    placeholder: String?,
    enabled: Boolean,
    imeAction: ImeAction,
    onImeAction: (() -> Unit)?,
) {
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnImeAction by rememberUpdatedState(onImeAction)
    val currentImeAction by rememberUpdatedState(imeAction)
    // Bumped on every edit. Reading it here recomposes after each edit, with the
    // caller's new [value] by then, so the SideEffect below can put the text back
    // when the caller turned the edit down by not changing [value].
    val edits = remember { mutableIntStateOf(0) }
    edits.intValue

    val field =
        remember {
            UITextField().apply {
                borderStyle = UITextBorderStyle.UITextBorderStyleRoundedRect
                adjustsFontForContentSizeCategory = true
            }
        }
    val link = rememberFocusLink(field)
    val delegate =
        remember(link) {
            FieldDelegate(link) { link.onReturn(currentImeAction, currentOnImeAction) }
                .also { field.delegate = it } // UIKit holds delegates weakly; this one is remembered.
        }
    DisposableEffect(field) {
        val token =
            NSNotificationCenter.defaultCenter.addObserverForName(UITextFieldTextDidChangeNotification, field, null) {
                edits.intValue++
                currentOnValueChange(field.text.orEmpty())
            }
        onDispose { NSNotificationCenter.defaultCenter.removeObserver(token) }
    }

    // Compose's font scale follows the iOS text size setting, so it's the key
    // for the field's height; the font itself follows the setting on its own.
    val fontScale = LocalDensity.current.fontScale
    val font = remember(fontScale) { UIFont.preferredFontForTextStyle(UIFontTextStyleBody) }
    val height = max(MIN_HEIGHT, font.lineHeight + VERTICAL_PADDING)

    UIKitView(
        factory = { field },
        modifier =
            modifier
                .then(link.modifier(enabled))
                .fillMaxWidth()
                .height(height.dp),
        update = {
            it.font = font
            it.configure(kind, imeAction)
            it.placeholder = placeholder
            it.enabled = enabled
        },
        properties = UIKitInteropProperties(isNativeAccessibilityEnabled = true),
    )
    SideEffect {
        delegate // keep it reachable from the composition
        if (field.text.orEmpty() != value) field.text = value
    }
}

private class FieldDelegate(
    val link: FocusLink,
    val onReturn: () -> Unit,
) : NSObject(),
    UITextFieldDelegateProtocol {
    override fun textFieldDidBeginEditing(textField: UITextField) = link.onBegin()

    override fun textFieldDidEndEditing(textField: UITextField) = link.onEnd()

    override fun textFieldShouldReturn(textField: UITextField): Boolean {
        onReturn()
        return false
    }
}
