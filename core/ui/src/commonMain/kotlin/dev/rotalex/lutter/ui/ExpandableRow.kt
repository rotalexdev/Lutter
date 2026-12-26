package dev.rotalex.lutter.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * A collapsible row: a tappable [header] with its editor content in place below it.
 *
 * The header is the caller's composition (handle, labels, trailing actions, chevron);
 * [headerTag] tags the clickable header container, so merged-tree finders match the
 * row by the same tag the old hand-rolled clickable row carried.
 * this primitive owns only the toggle gesture and the expanded/collapsed switch, so
 * every collapsible list in the editor expands the same way and keeps its content in
 * the flow instead of opening a second surface for one field.
 */
@Composable
public fun ExpandableRow(
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    headerTag: String? = null,
    header: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier) {
        Column(
            modifier =
                Modifier
                    .clickable { onToggle() }
                    .then(if (headerTag != null) Modifier.testTag(headerTag) else Modifier),
        ) {
            header()
        }
        if (expanded) {
            content()
        }
    }
}
