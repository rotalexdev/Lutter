package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.Palette
import dev.rotalex.lutter.editor.PaletteDisplaySection
import dev.rotalex.lutter.editor.PaletteEntry
import dev.rotalex.lutter.editor.PaletteSection
import dev.rotalex.lutter.editor.paletteSubtree
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.runtime.BackStackNavigator
import dev.rotalex.lutter.runtime.PlatformHost
import dev.rotalex.lutter.runtime.ResourceProvider
import dev.rotalex.lutter.runtime.RuntimeEnvironment
import dev.rotalex.lutter.runtime.UiApp
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.overlay.SchemaOverlay
import dev.rotalex.lutter.ui.OverflowMenuButton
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
 * The subtree is the one an insert would place, built by the same `paletteSubtree` against the
 * schema overlay of [session]'s document, then lowered by the same `Analyzer` the canvas falls
 * back to and drawn by the same `UiApp` the preview draws. Nothing here dispatches: analysis
 * and rendering of a document nobody owns cannot write the session's document or its history.
 * When the isolated subtree does not resolve, this draws nothing and the preview card around it
 * stands on its icon, name and description alone — a declared fallback, never a fake render.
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
    val previewDocument: UiDocument? =
        remember(session.document, entry.type) { palettePreviewDocument(session, entry) }
    val resolved: ResolvedDocument? =
        remember(previewDocument) {
            previewDocument?.let { document ->
                Analyzer(SchemaOverlay(session.schema, session.document)).analyze(document).resolved
            }
        }
    if (previewDocument != null && resolved != null) {
        val navigator =
            remember(previewDocument) { BackStackNavigator(previewDocument.app.startPage) }
        val bounds = remember(previewDocument) { NodeBounds() }
        val environment =
            remember(previewDocument, navigator, bounds, platform, locale) {
                RuntimeEnvironment(
                    navigator = navigator,
                    hooks = bounds,
                    resources = resources(previewDocument),
                    platform = platform,
                    locale = locale,
                )
            }
        UiApp(runtime, resolved, environment)
    }
}

/** [session]'s document carrying only [entry]'s subtree on a preview page, or null if empty. */
private fun palettePreviewDocument(
    session: EditorSession,
    entry: PaletteEntry,
): UiDocument? {
    val document: UiDocument = session.document
    val schema = SchemaOverlay(session.schema, document)
    var counter: Int = 0

    fun fresh(): NodeId = NodeId("palette_preview_" + counter++)

    val template =
        paletteSubtree(
            schema,
            entry.type,
            fresh(),
            { fresh() },
            document.resources.values.toList(),
            document.enums,
        )
    val root = template.root ?: return null
    var table = NodeTable.EMPTY
    for (node in template.nodes) {
        table = table.with(node)
    }
    val pageId = PageId("palette_preview")
    return document.copy(
        app = document.app.copy(startPage = pageId),
        pages =
            mapOf(
                pageId to
                    Page(id = pageId, name = "Preview", route = "/palette-preview", root = root.id),
            ),
        nodes = table,
    )
}

/**
 * What may be added: a search over the schema's metadata, the sections registration order
 * built, recents and favorites above them, and a live preview of what a row would insert.
 *
 * ### Two ways in, one command — unchanged
 *
 * A click asks the host to insert at the first place the type fits; a long press drags onto a
 * container in the expanded arrangement. Both are the host's existing calls into
 * `EditorSession` (`dropTargets` then `insert`), so the insert semantics, the template seeding
 * and the placeability rules are exactly what they were before this pane grew a search box.
 * Inserting — by click, by Enter, by drop — records the type in [recents]; nothing else here
 * writes: search, collapse, focus and preview are pane state and never dispatch.
 *
 * ### Keys
 *
 * Arrows move the active row through the visible entries, Enter inserts it, and Escape clears
 * the search before it asks the host to close ([onEscape], the compact sheet's dismissal), so
 * one Escape never throws away both the query and the sheet. The search field takes focus when
 * the pane is the compact sheet ([autofocusSearch]); expanded, focus stays where it was — the
 * canvas owns the keyboard there.
 *
 * @param state query and collapse state, held by the shell per session.
 * @param recents type values last inserted, most recent first (see `Palette.withRecent`).
 * @param favorites type values the author pinned, in the order pinned.
 * @param onEscape asked when Escape is pressed with an empty search: the compact sheet closes.
 * @param compact the sheet arrangement: rows are 48dp touch targets instead of 40dp.
 * @param previewContent the live render under a preview card; null draws the card's fallback.
 */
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
    val theme = MaterialTheme.colorScheme
    val searchField: FocusRequester = remember { FocusRequester() }

    var dragEntry: PaletteEntry? by remember { mutableStateOf(null) }
    var dragPoint: Offset by remember { mutableStateOf(Offset.Zero) }
    var paneOrigin: Offset by remember { mutableStateOf(Offset.Zero) }
    var previewEntry: PaletteEntry? by remember { mutableStateOf(null) }

    // A preview opened explicitly — overflow menu or keyboard — stays until the author
    // closes it (close button, Escape or the next explicit open). There is deliberately no
    // hover preview: following the pointer out of the row fought the card's own entrance
    // and the overflow menu's focus restore in an idle loop, and shared Compose has no
    // hover seam (the session's own KDoc says the same of drag targets).
    var pinnedPreview: PaletteEntry? by remember { mutableStateOf(null) }
    var activeIndex: Int by remember(state.query) { mutableIntStateOf(0) }

    val groups: List<PaletteDisplaySection> =
        remember(sections, state.query, recents, favorites) {
            Palette.displaySections(sections, state.query, recents, favorites)
        }
    val visibleEntries: List<PaletteEntry> =
        groups.filter { it.key !in state.collapsed }.flatMap { it.entries }
    val activeEntry: PaletteEntry? = visibleEntries.getOrNull(activeIndex)

    fun insertEntry(entry: PaletteEntry) {
        onInsert(entry)
        onRecentsChange(Palette.withRecent(recents, entry.type.value))
    }

    fun onKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        return when (event.key) {
            Key.Escape -> {
                when {
                    previewEntry != null -> {
                        previewEntry = null
                        pinnedPreview = null
                        true
                    }

                    state.query.isNotEmpty() -> {
                        state.query = ""
                        true
                    }

                    onEscape != null -> {
                        onEscape.invoke()
                        true
                    }

                    else -> {
                        false
                    }
                }
            }

            Key.Enter,
            Key.NumPadEnter,
            -> {
                val entry = activeEntry ?: return false
                insertEntry(entry)
                true
            }

            Key.DirectionDown -> {
                if (visibleEntries.isEmpty()) {
                    false
                } else {
                    activeIndex = (activeIndex + 1) % visibleEntries.size
                    previewEntry = visibleEntries[activeIndex]
                    true
                }
            }

            Key.DirectionUp -> {
                if (visibleEntries.isEmpty()) {
                    false
                } else {
                    activeIndex = (activeIndex + visibleEntries.size - 1) % visibleEntries.size
                    previewEntry = visibleEntries[activeIndex]
                    true
                }
            }

            else -> {
                false
            }
        }
    }

    LaunchedEffect(Unit) {
        if (autofocusSearch) runCatching { searchField.requestFocus() }
    }

    // The preview card overlays the list instead of pushing it: a card in the flow would
    // move every row under it, and a click aimed at a row would land on whatever slid into
    // its place.
    Box(
        modifier
            .onGloballyPositioned { paneOrigin = it.positionInRoot() }
            .background(theme.surface)
            .onPreviewKeyEvent { event -> onKey(event) },
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = { query ->
                    state.query = query
                    previewEntry = null
                    pinnedPreview = null
                },
                modifier =
                    Modifier.fillMaxWidth().focusRequester(searchField).testTag("palette-search"),
                singleLine = true,
                placeholder = { Text("Search components") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search components") },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { state.query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                shape = RoundedCornerShape(10.dp),
            )
            if (state.query.isNotBlank() && groups.isEmpty()) {
                PaletteEmptyState(
                    query = state.query,
                    onClear = { state.query = "" },
                    modifier = Modifier.weight(1f),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag("palette-list"),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (group in groups) {
                        val groupCollapsed: Boolean = group.key in state.collapsed
                        item(key = "group:${group.key}") {
                            PaletteSectionHeader(
                                group = group,
                                collapsed = groupCollapsed,
                                onToggle = { state.collapsed = Palette.toggled(state.collapsed, group.key) },
                            )
                        }
                        if (!groupCollapsed) {
                            items(group.entries, key = { it.type.value }) { entry ->
                                PaletteRow(
                                    entry = entry,
                                    active = entry == activeEntry,
                                    compact = compact,
                                    favorite = entry.type.value in favorites,
                                    onInsert = { insertEntry(entry) },
                                    onToggleFavorite = {
                                        onFavoritesChange(
                                            Palette.toggleFavorite(favorites, entry.type.value),
                                        )
                                    },
                                    onPreview = {
                                        previewEntry = entry
                                        pinnedPreview = entry
                                    },
                                    // Focus alone never opens the preview: regaining it
                                    // after the overflow menu closes must not reopen a card
                                    // the author just closed. Keyboard navigation opens it
                                    // in onKey instead.
                                    onFocused = {
                                        val index = visibleEntries.indexOf(entry)
                                        if (index >= 0) activeIndex = index
                                    },
                                    onDropAvailable = onDrop != null,
                                    onDragStart = { down: Offset, rowOrigin: Offset ->
                                        dragEntry = entry
                                        dragPoint = rowOrigin + down
                                    },
                                    onDrag = { amount: Offset -> dragPoint += amount },
                                    onDragEnd = {
                                        onDrop?.invoke(entry, dragPoint)
                                        onRecentsChange(
                                            Palette.withRecent(recents, entry.type.value),
                                        )
                                        dragEntry = null
                                        if (previewEntry == entry && pinnedPreview != entry) {
                                            previewEntry = null
                                        }
                                    },
                                    onDragCancel = {
                                        dragEntry = null
                                        if (previewEntry == entry && pinnedPreview != entry) {
                                            previewEntry = null
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        val previewed: PaletteEntry? = previewEntry
        if (previewed != null) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 64.dp),
            ) {
                PalettePreviewCard(
                    entry = previewed,
                    previewContent = previewContent,
                    onClose = {
                        previewEntry = null
                        pinnedPreview = null
                    },
                )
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
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        paletteIcon(carried),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = carried.displayName,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

/** The preview card: the entry's identity, its description, and its live render when there is one. */
@Composable
private fun PalettePreviewCard(
    entry: PaletteEntry,
    previewContent: (@Composable (PaletteEntry) -> Unit)?,
    onClose: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).testTag("palette-preview"),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    paletteIcon(entry),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = entry.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "Close preview")
                }
            }
            if (entry.description.isNotBlank()) {
                Text(
                    text = entry.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = entry.type.value,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (previewContent != null) {
                // The live render is bounded: an isolated subtree with no surface of its
                // own can claim the whole card height, and the preview is a glimpse,
                // not a page.
                Box(
                    Modifier.fillMaxWidth().heightIn(max = 120.dp).clip(RoundedCornerShape(8.dp)),
                ) {
                    previewContent(entry)
                }
            }
        }
    }
}

/** The honest empty state: what was asked for, and the one way back to the whole palette. */
@Composable
private fun PaletteEmptyState(
    query: String,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "No components match \"$query\"",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("palette-empty"),
        )
        IconButton(onClick = onClear, modifier = Modifier.testTag("palette-empty-clear")) {
            Icon(Icons.Filled.Close, contentDescription = "Clear search")
        }
        Text(
            text = "Clear search",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** One collapsible group header: its chevron, its title, and how many entries it holds. */
@Composable
private fun PaletteSectionHeader(
    group: PaletteDisplaySection,
    collapsed: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggle)
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .testTag("palette-section:${group.key}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (collapsed) Icons.Filled.ChevronRight else Icons.Filled.ExpandMore,
            contentDescription = if (collapsed) "Expand ${group.title}" else "Collapse ${group.title}",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = group.title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
        )
        Text(
            text = group.entries.size.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * One palette row: icon, name and type, click to insert, long-press to drag, and the overflow
 * menu carrying the secondary actions (favorite, preview) — one primary action per row.
 */
@Composable
private fun PaletteRow(
    entry: PaletteEntry,
    active: Boolean,
    compact: Boolean,
    favorite: Boolean,
    onInsert: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPreview: () -> Unit,
    onFocused: () -> Unit,
    onDropAvailable: Boolean,
    onDragStart: (Offset, Offset) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val theme = MaterialTheme.colorScheme
    var rowOrigin: Offset by remember(entry.type) { mutableStateOf(Offset.Zero) }

    // The type sits as a subtitle under the name only where the row is too narrow for
    // both on one line — the compact sheet, or any pane under the minimum width below.
    // Wider rows keep name and type on one line, so the pane reads the same at every size
    // that can honestly fit it.
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val stacked: Boolean = compact || maxWidth < MIN_SINGLE_LINE_WIDTH
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (compact) 48.dp else 40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        color = if (active) theme.primaryContainer else Color.Transparent,
                        shape = RoundedCornerShape(8.dp),
                    ).onGloballyPositioned { rowOrigin = it.positionInRoot() }
                    .onFocusChanged { focus -> if (focus.isFocused) onFocused() }
                    .clickable(onClick = onInsert)
                    .pointerInput(entry.type, onDropAvailable) {
                        if (onDropAvailable) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { down: Offset -> onDragStart(down, rowOrigin) },
                                onDrag = { change, dragAmount: Offset ->
                                    change.consume()
                                    onDrag(dragAmount)
                                },
                                onDragEnd = onDragEnd,
                                onDragCancel = onDragCancel,
                            )
                        }
                    }.padding(horizontal = 8.dp, vertical = 8.dp)
                    .testTag("palette:${entry.type.value}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                paletteIcon(entry),
                contentDescription = null,
                tint = theme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
            if (stacked) {
                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(
                        text = entry.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = entry.type.value,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = theme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = entry.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                Text(
                    text = entry.type.value,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = theme.onSurfaceVariant,
                )
            }
            OverflowMenuButton(
                tag = "palette-overflow:${entry.type.value}",
                description = "More actions for ${entry.displayName}",
                touchTarget = if (compact) 48.dp else 40.dp,
            ) { close ->
                DropdownMenuItem(
                    text = { Text(if (favorite) "Remove from favorites" else "Add to favorites") },
                    leadingIcon = { Icon(Icons.Filled.Favorite, contentDescription = null) },
                    onClick = {
                        close()
                        onToggleFavorite()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Preview") },
                    leadingIcon = { Icon(Icons.Filled.Visibility, contentDescription = null) },
                    onClick = {
                        close()
                        onPreview()
                    },
                )
            }
        }
        }
    }
}

/** Below this row width the type stacks as a subtitle instead of sharing the name's line. */
private val MIN_SINGLE_LINE_WIDTH: Dp = 300.dp

/**
 * The glyph a row draws: the component's own declared icon resolved through the host's icon
 * vocabulary, or a neutral glyph for its category when it declares none — never a blank slot.
 *
 * The name map mirrors the editor's existing icon lookup (`TypedInspector`'s picker resolves the
 * same names); deduplicating the two maps into one shared lookup is `core/ui` work, not this
 * pane's.
 */
private fun paletteIcon(entry: PaletteEntry): ImageVector =
    entry.icon?.let(::materialPaletteGlyph) ?: categoryGlyph(entry.category)

/** The material name [name] as an image vector, or null when this host has no such glyph. */
private fun materialPaletteGlyph(name: String): ImageVector? =
    when (name.lowercase()) {
        "home" -> Icons.Filled.Home
        "search" -> Icons.Filled.Search
        "settings" -> Icons.Filled.Settings
        "close" -> Icons.Filled.Close
        "add" -> Icons.Filled.Add
        "check" -> Icons.Filled.Check
        "delete" -> Icons.Filled.Delete
        "menu" -> Icons.Filled.Menu
        "arrow_back" -> Icons.AutoMirrored.Filled.ArrowBack
        "favorite" -> Icons.Filled.Favorite
        "star" -> Icons.Filled.Star
        "share" -> Icons.Filled.Share
        else -> null
    }

/** The neutral glyph of a category with no declared icon: content, layout, input. */
private fun categoryGlyph(category: Category): ImageVector =
    when (category) {
        Category.Basic -> Icons.Filled.Edit
        Category.Layout -> Icons.Filled.Dashboard
        Category.Input -> Icons.Filled.Check
    }
