@file:OptIn(ExperimentalForeignApi::class, ExperimentalFoundationApi::class)

package io.github.dbkellogg.kmplete.controls

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.CValue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSRange
import platform.UIKit.NSLayoutConstraint
import platform.UIKit.UIColor
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIFont
import platform.UIKit.UIFontTextStyleBody
import platform.UIKit.UILabel
import platform.UIKit.UIScreen
import platform.UIKit.UITextView
import platform.UIKit.UITextViewDelegateProtocol
import platform.UIKit.UITraitCollection
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.accessibilityLabel
import platform.UIKit.isAccessibilityElement
import platform.UIKit.labelColor
import platform.UIKit.placeholderTextColor
import platform.UIKit.secondaryLabelColor
import platform.UIKit.setAccessibilityLabel
import platform.UIKit.setIsAccessibilityElement
import platform.UIKit.systemBackgroundColor
import platform.UIKit.resolvedColorWithTraitCollection
import platform.UIKit.systemGray4Color
import platform.darwin.NSObject
import kotlin.math.max

// Insets that put the text where a rounded-rect UITextField puts it, so one-line
// and multi-line fields line up in a form. The text view adds its own 5 points
// of line padding to the left and right.
private const val INSET_TOP = 11.0
private const val INSET_BOTTOM = 11.0
private const val INSET_SIDE = 2.0
private const val LINE_PADDING = 5.0
private const val CORNER_RADIUS = 5.0

/**
 * The field's height for text that needs [contentHeight] points: at least
 * [minLines] lines (and a touch target), at most [maxLines], after which the
 * text scrolls.
 */
internal fun multiLineHeight(
    contentHeight: Double,
    lineHeight: Double,
    minLines: Int,
    maxLines: Int,
): Double {
    val insets = INSET_TOP + INSET_BOTTOM
    val least = max(MIN_HEIGHT, lineHeight * minLines + insets)
    val most = max(least, lineHeight * maxLines + insets)
    return contentHeight.coerceIn(least, most)
}

/** A UITextView that looks like the one-line field, with a placeholder, growing from [minLines] to [maxLines]. */
@Composable
internal fun MultiLineTextField(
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
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnImeAction by rememberUpdatedState(onImeAction)
    val currentImeAction by rememberUpdatedState(imeAction)
    // As in the one-line field: recompose after each edit, so a turned-down edit is put back.
    val edits = remember { mutableIntStateOf(0) }
    edits.intValue

    val box = remember { TextViewBox() }
    val view = box.view
    val link = rememberFocusLink(view)
    val width = remember { mutableDoubleStateOf(0.0) }
    val content = remember { mutableDoubleStateOf(0.0) }
    val measure = {
        if (width.doubleValue > 0) {
            val fits = view.sizeThatFits(CGSizeMake(width.doubleValue, 1.0e6)).useContents { height }
            if (fits != content.doubleValue) content.doubleValue = fits
        }
    }
    val delegate =
        remember(link) {
            ViewDelegate(
                link = link,
                onChange = {
                    edits.intValue++
                    box.showPlaceholder()
                    measure()
                    currentOnValueChange(view.text.orEmpty())
                },
                // Compose's rule for a multi-line field: Return adds a line unless
                // an action is set, and then it runs the action instead.
                onReturn = {
                    val action = currentImeAction
                    if (action == ImeAction.Default || action == ImeAction.None) {
                        false
                    } else {
                        link.onReturn(action, currentOnImeAction)
                        true
                    }
                },
            ).also { view.delegate = it } // UIKit holds delegates weakly; this one is remembered.
        }

    val density = LocalDensity.current
    val font = remember(density.fontScale) { UIFont.preferredFontForTextStyle(UIFontTextStyleBody) }
    val dark = isSystemInDarkTheme()
    val height = multiLineHeight(content.doubleValue, font.lineHeight, minLines, maxLines)
    // Compose keeps the focused field above the keyboard, but only works the
    // offset out again on a new layout pass, which its own fields ask for as
    // they grow. This one asks the same way.
    val bring = remember { BringIntoViewRequester() }
    LaunchedEffect(height) { if (view.isFirstResponder()) bring.bringIntoView() }

    UIKitView(
        factory = { view },
        modifier =
            modifier
                .then(link.modifier(enabled))
                .fillMaxWidth()
                .height(height.dp)
                .bringIntoViewRequester(bring)
                .onSizeChanged {
                    width.doubleValue = it.width / density.density.toDouble()
                    measure()
                },
        update = {
            box.style(font, dark, enabled)
            it.configure(kind, imeAction)
            box.placeholder.text = placeholder
            it.accessibilityLabel = placeholder
            measure()
        },
        properties = UIKitInteropProperties(isNativeAccessibilityEnabled = true),
    )
    SideEffect {
        delegate // keep it reachable from the composition
        if (view.text.orEmpty() != value) {
            view.text = value
            box.showPlaceholder()
            measure()
        }
    }
}

/** The text view and its placeholder label. */
private class TextViewBox {
    val view = UITextView()
    val placeholder = UILabel()

    init {
        view.textContainerInset = UIEdgeInsetsMake(INSET_TOP, INSET_SIDE, INSET_BOTTOM, INSET_SIDE)
        view.adjustsFontForContentSizeCategory = true
        view.layer.cornerRadius = CORNER_RADIUS
        view.layer.borderWidth = 1.0 / UIScreen.mainScreen.scale
        placeholder.numberOfLines = 0
        placeholder.adjustsFontForContentSizeCategory = true
        placeholder.textColor = UIColor.placeholderTextColor
        placeholder.isAccessibilityElement = false
        placeholder.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(placeholder)
        val guide = view.frameLayoutGuide
        NSLayoutConstraint.activateConstraints(
            listOf(
                placeholder.leadingAnchor.constraintEqualToAnchor(guide.leadingAnchor, INSET_SIDE + LINE_PADDING),
                placeholder.trailingAnchor.constraintLessThanOrEqualToAnchor(guide.trailingAnchor, -(INSET_SIDE + LINE_PADDING)),
                placeholder.topAnchor.constraintEqualToAnchor(guide.topAnchor, INSET_TOP),
            ),
        )
    }

    fun showPlaceholder() {
        placeholder.hidden = view.text.orEmpty().isNotEmpty()
    }

    /** Colours like a rounded-rect UITextField's. A layer's border colour is fixed, so it's set again for dark mode. */
    fun style(
        font: UIFont,
        dark: Boolean,
        enabled: Boolean,
    ) {
        view.font = font
        placeholder.font = font
        view.backgroundColor = UIColor.systemBackgroundColor
        val traits =
            UITraitCollection.traitCollectionWithUserInterfaceStyle(
                if (dark) UIUserInterfaceStyle.UIUserInterfaceStyleDark else UIUserInterfaceStyle.UIUserInterfaceStyleLight,
            )
        view.layer.borderColor = UIColor.systemGray4Color.resolvedColorWithTraitCollection(traits).CGColor
        view.setEditable(enabled)
        view.textColor = if (enabled) UIColor.labelColor else UIColor.secondaryLabelColor
        showPlaceholder()
    }
}

private class ViewDelegate(
    val link: FocusLink,
    val onChange: () -> Unit,
    /** Return was pressed; true if it ran an action instead of adding a line. */
    val onReturn: () -> Boolean,
) : NSObject(),
    UITextViewDelegateProtocol {
    override fun textViewDidBeginEditing(textView: UITextView) = link.onBegin()

    override fun textViewDidEndEditing(textView: UITextView) = link.onEnd()

    override fun textViewDidChange(textView: UITextView) = onChange()

    override fun textView(
        textView: UITextView,
        shouldChangeTextInRange: CValue<NSRange>,
        replacementText: String,
    ): Boolean = !(replacementText == "\n" && onReturn())
}
