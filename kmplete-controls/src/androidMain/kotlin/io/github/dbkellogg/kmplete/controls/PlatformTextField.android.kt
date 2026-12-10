package io.github.dbkellogg.kmplete.controls

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction

// Material is Android's own look, so the native style is the Material field.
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
): Unit = ThemedTextField(value, onValueChange, modifier, kind, placeholder, enabled, imeAction, onImeAction, minLines, maxLines)
