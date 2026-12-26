package dev.rotalex.lutter.ui

import androidx.compose.material3.Badge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * The unsaved-changes mark: a small tertiary dot whose meaning is in its description,
 * never in colour alone.
 *
 * Callers pair it with words (a caption suffix is the usual form); the dot is the at-a-
 * glance scan target, the description is what assistive technology and tests read.
 */
@Composable
public fun UnsavedMark(
    tag: String,
    modifier: Modifier = Modifier,
) {
    Badge(
        containerColor = MaterialTheme.colorScheme.tertiary,
        modifier =
            modifier
                .semantics { contentDescription = "Unsaved changes" }
                .testTag(tag),
    )
}
