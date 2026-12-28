package dev.rotalex.lutter.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The trailing overflow affordance: a vertical-dots button opening one dropdown menu.
 *
 * Overflow always lives at the **trailing end** of the row or actions line it belongs
 * to — never at the leading edge, never mid-row. A leading overflow reads as navigation
 * chrome and hides the actions it carries; callers place this button last (after the
 * primary actions of the row), so the eye lands on it once it has read the row.
 *
 * The menu content receives a [close] action: items call it before running so the menu
 * never outlives the action it chose. Disabled and reason-carrying items are the
 * caller's composition inside [menu]; this primitive owns only the button, the anchor
 * and the open state. [touchTarget] is the button's minimum size — 48dp on compact,
 * where a thumb needs it, smaller on desktop where density is deliberate.
 */
@Composable
public fun OverflowMenuButton(
    tag: String,
    description: String,
    modifier: Modifier = Modifier,
    touchTarget: Dp = 48.dp,
    menu: @Composable (close: () -> Unit) -> Unit,
) {
    var open: Boolean by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(
            onClick = { open = true },
            modifier =
                Modifier
                    .sizeIn(minWidth = touchTarget, minHeight = touchTarget)
                    .testTag(tag),
        ) {
            Icon(Icons.Filled.MoreVert, contentDescription = description)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            menu { open = false }
        }
    }
}
