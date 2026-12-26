package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.PaletteEntry
import dev.rotalex.lutter.editor.PaletteSection
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.runtime.PlatformHost
import dev.rotalex.lutter.runtime.ResourceProvider
import dev.rotalex.lutter.runtime.UiRuntime
import kotlin.math.roundToInt

/**
 * The palette pane's own state: the search query and which section headers are collapsed.
 *
 * Session state, held by the shell above both arrangements: the compact sheet unmounts this
 * pane when it closes, and a `remember` here would forget the query and the collapsed headers
 * between openings. A fresh session starts with an empty query and every section expanded.
 * Recents and favorites are not here: they persist through the editor settings, not a session.
 */
public class PalettePaneState {
    /** What the search field holds; empty is the palette as registered. */
    public var query: String by mutableStateOf("")

    /** Keys of the collapsed groups (see `PaletteDisplaySection.key`). */
    public var collapsed: Set<String> by mutableStateOf(emptySet())
}

/**
 * The live render of [entry]'s palette subtree, isolated in its own document.
 *
 * The body is a stub until the preview pass lands: it draws nothing, which the preview tests
 * prove by finding no rendered content under the card.
 */
@Composable
internal fun PaletteEntryPreview(
    session: EditorSession,
    runtime: UiRuntime,
    resources: (UiDocument) -> ResourceProvider,
    platform: PlatformHost,
    locale: String,
    entry: PaletteEntry,
) {
    // Reads every parameter so the stub compiles before the isolated render lands.
    require(listOf<Any?>(session, runtime, resources, platform, locale, entry).size > 0)
    androidx.compose.foundation.layout
        .Box(Modifier.size(0.dp))
}

/** The palette: search, sections, recents and favorites over what may be added. */
@Composable
public fun PalettePane(
    sections: List<PaletteSection>,
    onInsert: (PaletteEntry) -> Unit,
    modifier: Modifier = Modifier,
    onDrop: ((PaletteEntry, Offset) -> Unit)? = null,
    state: PalettePaneState = remember { PalettePaneState() },
    recents: List<String> = emptyList(),
    favorites: List<String> = emptyList(),
    onRecentsChange: (List<String>) -> Unit = {},
    onFavoritesChange: (List<String>) -> Unit = {},
    onEscape: (() -> Unit)? = null,
    compact: Boolean = false,
    autofocusSearch: Boolean = false,
    previewContent: (@Composable (PaletteEntry) -> Unit)? = null,
) {
    // Every parameter is read here so the extended wiring compiles before its behaviour lands;
    // the search, groups, preview and keyboard pass replaces this whole body next.
    val stubSeed: Int =
        recents.size * 31 + favorites.size + (if (compact) 1 else 0) + (if (autofocusSearch) 1 else 0)
    val stubSink: Int =
        listOf<Any?>(state, onEscape, onRecentsChange, onFavoritesChange, previewContent).size
    require(stubSeed >= 0 && stubSink >= 0)
    val theme = MaterialTheme.colorScheme

    var dragEntry: PaletteEntry? by remember { mutableStateOf(null) }
    var dragPoint: Offset by remember { mutableStateOf(Offset.Zero) }
    var paneOrigin: Offset by remember { mutableStateOf(Offset.Zero) }
    LazyColumn(
        modifier
            .onGloballyPositioned { paneOrigin = it.positionInRoot() }
            .background(theme.surface)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item(key = "hint") {
            Text(
                text = "Tap a component to add it",
                style = MaterialTheme.typography.labelMedium,
                color = theme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        sections.forEach { section ->
            item(key = "section:${section.category.name}") {
                Text(
                    text = section.category.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = theme.primary,
                    modifier = Modifier.padding(start = 8.dp, top = 10.dp, bottom = 4.dp),
                )
            }
            items(section.entries, key = { it.type.value }) { entry ->

                var rowOrigin: Offset by remember(entry.type) { mutableStateOf(Offset.Zero) }
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .onGloballyPositioned { rowOrigin = it.positionInRoot() }
                            .clickable { onInsert(entry) }
                            .pointerInput(entry.type, onDrop != null) {
                                if (onDrop != null) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { down: Offset ->
                                            dragEntry = entry
                                            dragPoint = rowOrigin + down
                                        },
                                        onDrag = { change, dragAmount: Offset ->
                                            change.consume()
                                            dragPoint += dragAmount
                                        },
                                        onDragEnd = {
                                            onDrop(entry, dragPoint)
                                            dragEntry = null
                                        },
                                        onDragCancel = { dragEntry = null },
                                    )
                                }
                            }.padding(horizontal = 8.dp, vertical = 8.dp)
                            .testTag("palette:${entry.type.value}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = entry.type.value,
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant,
                    )
                }
            }
        }
    }
    val carried: PaletteEntry? = dragEntry
    if (carried != null && onDrop != null) {
        Popup(
            alignment = Alignment.TopStart,
            offset =
                IntOffset(
                    x = (dragPoint.x - paneOrigin.x).roundToInt(),
                    y = (dragPoint.y - paneOrigin.y).roundToInt(),
                ),
            properties = PopupProperties(focusable = false),
        ) {
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(
                    text = carried.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}
