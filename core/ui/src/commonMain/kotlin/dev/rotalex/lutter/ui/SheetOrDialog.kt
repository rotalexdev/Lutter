package dev.rotalex.lutter.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch

/**
 * One surface, two homes: a near-fullscreen bottom sheet on compact windows, a dialog
 * everywhere else — the same content either way.
 *
 * Compact opens the sheet already expanded, because a half-height peek at form content
 * hides the fields the surface exists for; dismissing hides first and only then removes
 * the host, so the sheet never vanishes mid-animation. Desktop keeps the dialog, whose
 * own width cap keeps the same content at reading width instead of stretching it.
 *
 * [confirmDismiss] decides before anything hides: swipe, scrim and back all funnel
 * through the sheet's dismiss request only after the sheet has settled hidden, so a
 * veto re-expands it instead of leaving the host's content invisible behind the
 * host's own prompt. Returning false keeps the surface standing; the host shows
 * whatever explains the refusal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun SheetOrDialog(
    compact: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    confirmDismiss: () -> Boolean = { true },
    content: @Composable () -> Unit,
) {
    if (compact) {
        val sheetState =
            rememberBottomSheetState(
                initialValue = SheetValue.Expanded,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
        val scope = rememberCoroutineScope()
        ModalBottomSheet(
            onDismissRequest = {
                if (confirmDismiss()) {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
                } else {
                    scope.launch { sheetState.expand() }
                }
            },
            sheetState = sheetState,
            dragHandle = null,
            modifier = modifier,
        ) {
            content()
        }
    } else {
        AlertDialog(
            onDismissRequest = { if (confirmDismiss()) onDismiss() },
            confirmButton = {},
            dismissButton = {},
            modifier = modifier,
            text = content,
        )
    }
}
