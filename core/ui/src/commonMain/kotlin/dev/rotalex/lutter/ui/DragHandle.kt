package dev.rotalex.lutter.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The grip a reorderable row is dragged by.
 *
 * Vertical drags report through [onDelta] as they accrue and once more as a stop in
 * [onDragStopped], so the caller owns the row's visual offset and commits the reorder
 * exactly once on release. A disabled handle (the caller decides when, e.g. while an
 * edit on the row is unsaved) consumes nothing, so the drag falls through to whatever
 * scrolls the list instead of looking like a dead grip.
 */
@Composable
public fun DragHandle(
    description: String,
    tag: String,
    onDelta: (Float) -> Unit,
    onDragStopped: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    minHeight: Dp = 48.dp,
) {
    Box(
        modifier =
            modifier
                .heightIn(min = minHeight)
                .draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { delta -> onDelta(delta) },
                    enabled = enabled,
                    onDragStopped = { onDragStopped() },
                ).testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.DragHandle,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
