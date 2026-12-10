package io.github.dbkellogg.kmplete.controls

import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIView
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Joins a UIKit text view to Compose's focus, so focus modifiers, Next and
 * Previous work across Kmplete and Compose fields. UIKit's first responder and
 * Compose's focus follow each other: the view's delegate calls [onBegin],
 * [onEnd] and [onReturn], and [modifier] goes on the view's UIKitView.
 */
internal class FocusLink(
    private val view: UIView,
    private val focusManager: FocusManager,
) {
    private val requester = FocusRequester()

    /** Whether Compose's focus is on this view; not state, as nothing draws from it. */
    private var focused = false

    /** When a tap last gave this view the keyboard, in seconds; see [CLAIM_SECONDS]. */
    private var claimedAt = 0.0

    /** The view became first responder, usually from a tap: bring Compose's focus here. */
    fun onBegin() {
        if (!focused) {
            claimedAt = now()
            runCatching { requester.requestFocus() }
        }
    }

    /** The view gave up the keyboard: let Compose's focus go too. */
    fun onEnd() {
        if (focused) focusManager.clearFocus()
    }

    /** Return was pressed with [imeAction]: run [onImeAction], or do what Compose does. */
    fun onReturn(
        imeAction: ImeAction,
        onImeAction: (() -> Unit)?,
    ) {
        claimedAt = 0.0
        when {
            onImeAction != null -> onImeAction()
            imeAction == ImeAction.Next -> focusManager.moveFocus(FocusDirection.Next)
            imeAction == ImeAction.Previous -> focusManager.moveFocus(FocusDirection.Previous)
            else -> focusManager.clearFocus()
        }
    }

    fun modifier(enabled: Boolean): Modifier =
        Modifier
            .focusRequester(requester)
            .onFocusChanged { state ->
                focused = state.isFocused
                if (state.isFocused && !view.isFirstResponder()) {
                    view.becomeFirstResponder()
                } else if (!state.isFocused && view.isFirstResponder()) {
                    if (now() - claimedAt < CLAIM_SECONDS) {
                        // A tap gave this view the keyboard, and Compose then cleared
                        // focus as the Compose field it came from let go. Keep the
                        // keyboard and take Compose's focus back, once.
                        claimedAt = 0.0
                        dispatch_async(dispatch_get_main_queue()) {
                            if (view.isFirstResponder()) runCatching { requester.requestFocus() }
                        }
                    } else {
                        view.resignFirstResponder()
                    }
                }
            }.focusable(enabled)
}

@Composable
internal fun rememberFocusLink(view: UIView): FocusLink {
    val focusManager = LocalFocusManager.current
    return remember(view, focusManager) { FocusLink(view, focusManager) }
}

/** How long after a tap a loss of Compose focus is taken back rather than obeyed. */
private const val CLAIM_SECONDS = 0.5

private fun now(): Double = NSDate().timeIntervalSince1970
