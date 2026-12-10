@file:OptIn(ExperimentalForeignApi::class)

package io.github.dbkellogg.kmplete.controls

import androidx.compose.foundation.focusable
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDate
import platform.Foundation.NSNotificationCenter
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIFont
import platform.UIKit.UIFontTextStyleBody
import platform.UIKit.UITextBorderStyle
import platform.UIKit.UITextField
import platform.UIKit.UITextFieldDelegateProtocol
import platform.UIKit.UITextFieldTextDidChangeNotification
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.math.max

// The space a rounded-rect UITextField keeps around its text, and the height
// Apple's guidelines give a touch target.
private const val VERTICAL_PADDING = 14.0
private const val MIN_HEIGHT = 44.0

/** A real UITextField, joined to Compose's focus so focus modifiers and Next work across both. */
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
) {
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnImeAction by rememberUpdatedState(onImeAction)
    val currentImeAction by rememberUpdatedState(imeAction)
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val focus = remember { FocusFlag() }
    // Bumped on every edit. Reading it here recomposes after each edit, with the
    // caller's new [value] by then, so the SideEffect below can put the text back
    // when the caller turned the edit down by not changing [value].
    val edits = remember { mutableIntStateOf(0) }
    edits.intValue

    val delegate =
        remember {
            FieldDelegate(
                onBegin = {
                    if (!focus.focused) {
                        focus.claimedAt = now()
                        runCatching { focusRequester.requestFocus() }
                    }
                },
                onEnd = { if (focus.focused) focusManager.clearFocus() },
                onReturn = {
                    focus.claimedAt = 0.0
                    val action = currentOnImeAction
                    when {
                        action != null -> action()
                        currentImeAction == ImeAction.Next -> focusManager.moveFocus(FocusDirection.Next)
                        currentImeAction == ImeAction.Previous -> focusManager.moveFocus(FocusDirection.Previous)
                        else -> focusManager.clearFocus()
                    }
                },
            )
        }
    val field =
        remember {
            UITextField().apply {
                borderStyle = UITextBorderStyle.UITextBorderStyleRoundedRect
                adjustsFontForContentSizeCategory = true
                this.delegate = delegate // UIKit holds delegates weakly; `delegate` is remembered above.
            }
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
                .focusRequester(focusRequester)
                .onFocusChanged { state ->
                    focus.focused = state.isFocused
                    if (state.isFocused && !field.isFirstResponder()) {
                        field.becomeFirstResponder()
                    } else if (!state.isFocused && field.isFirstResponder()) {
                        if (now() - focus.claimedAt < CLAIM_SECONDS) {
                            // A tap gave this field the keyboard, and Compose then cleared
                            // focus as the Compose field it came from let go. Keep the
                            // keyboard and take Compose's focus back, once.
                            focus.claimedAt = 0.0
                            dispatch_async(dispatch_get_main_queue()) {
                                if (field.isFirstResponder()) runCatching { focusRequester.requestFocus() }
                            }
                        } else {
                            field.resignFirstResponder()
                        }
                    }
                }.focusable(enabled)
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
    SideEffect { if (field.text.orEmpty() != value) field.text = value }
}

/** Whether Compose's focus is on this field; not state, as nothing draws from it. */
private class FocusFlag {
    var focused = false

    /** When a tap last gave this field the keyboard, in seconds; see [CLAIM_SECONDS]. */
    var claimedAt = 0.0
}

/** How long after a tap a loss of Compose focus is taken back rather than obeyed. */
private const val CLAIM_SECONDS = 0.5

private fun now(): Double = NSDate().timeIntervalSince1970

private class FieldDelegate(
    val onBegin: () -> Unit,
    val onEnd: () -> Unit,
    val onReturn: () -> Unit,
) : NSObject(),
    UITextFieldDelegateProtocol {
    override fun textFieldDidBeginEditing(textField: UITextField) = onBegin()

    override fun textFieldDidEndEditing(textField: UITextField) = onEnd()

    override fun textFieldShouldReturn(textField: UITextField): Boolean {
        onReturn()
        return false
    }
}
