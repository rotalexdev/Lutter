package dev.rotalex.lutter.editor.ui

import androidx.compose.ui.Modifier

/** Touch has no hover pointer: the palette preview there arrives by focus and long-press. */
internal actual fun Modifier.paletteHover(
    onEnter: () -> Unit,
    onExit: () -> Unit,
): Modifier = this
