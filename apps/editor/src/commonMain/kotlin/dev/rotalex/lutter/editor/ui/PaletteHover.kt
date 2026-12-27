package dev.rotalex.lutter.editor.ui

import androidx.compose.ui.Modifier

/**
 * Calls [onEnter] when the pointer enters this layout and [onExit] when it leaves, where the
 * host has a hover pointer at all.
 *
 * There is no hover seam in shared Compose code (`onPointerEvent` is a desktop API and touch
 * has no hover to report), so the expectation splits by host: desktop tracks the pointer,
 * Android — where preview arrives by focus and long-press instead — does nothing.
 */
internal expect fun Modifier.paletteHover(
    onEnter: () -> Unit,
    onExit: () -> Unit,
): Modifier
