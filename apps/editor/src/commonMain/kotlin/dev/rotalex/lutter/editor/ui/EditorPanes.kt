package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.editing.policy.DropTarget
import dev.rotalex.lutter.editor.CanvasBox
import dev.rotalex.lutter.editor.CommandRegistry
import dev.rotalex.lutter.editor.EditorClipboard
import dev.rotalex.lutter.editor.EditorCommand
import dev.rotalex.lutter.editor.EditorCommandState
import dev.rotalex.lutter.editor.EditorPreview
import dev.rotalex.lutter.editor.EditorSelection
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.EditorViewport
import dev.rotalex.lutter.editor.EditorWindowClass
import dev.rotalex.lutter.editor.Gap
import dev.rotalex.lutter.editor.Guide
import dev.rotalex.lutter.editor.Handle
import dev.rotalex.lutter.editor.InspectorModel
import dev.rotalex.lutter.editor.PaletteEntry
import dev.rotalex.lutter.editor.PaletteSection
import dev.rotalex.lutter.editor.Physics
import dev.rotalex.lutter.editor.PreviewState
import dev.rotalex.lutter.editor.PropertyEdit
import dev.rotalex.lutter.editor.PropertyRow
import dev.rotalex.lutter.editor.PropertyText
import dev.rotalex.lutter.editor.PropertyWrite
import dev.rotalex.lutter.editor.Resize
import dev.rotalex.lutter.editor.Resizing
import dev.rotalex.lutter.editor.Snap
import dev.rotalex.lutter.editor.Snapping
import dev.rotalex.lutter.editor.ViewPoint
import dev.rotalex.lutter.editor.subtreeOf
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.BackStackNavigator
import dev.rotalex.lutter.runtime.PlatformHost
import dev.rotalex.lutter.runtime.ResourceProvider
import dev.rotalex.lutter.runtime.RuntimeEnvironment
import dev.rotalex.lutter.runtime.UiApp
import dev.rotalex.lutter.runtime.UiRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Keeps the preview following [preview]'s session for the life of the composition. */
@Composable
public fun FollowPreview(preview: EditorPreview) {
    LaunchedEffect(preview) {
        preview.follow()
    }
}

/**
 * The three panes: what may be added, what it looks like, what it
 * holds.
 *
 * ### Here, not in a host
 *
 * These live in `:apps:editor` because two hosts draw them: the desktop window in a row and the
 * Android activity in a narrow column. A host owns the frame, the window or the activity, and
 * the arrangement; the panes themselves are the editor's, and a second copy in the second host
 * would be the copy that goes stale.
 *
 * ### One source of truth per question
 *
 * The palette is the schema's metadata, the canvas is the preview's last render, and the
 * inspector is the session's selection. None of them keeps a copy: the palette asks
 * [EditorSession.palette], the inspector asks [EditorSession.inspector], and the canvas draws
 * [PreviewState.Rendered] — the session's document lowered, not a second reading of it.
 *
 * ### Two ways in, one command
 *
 * A palette click asks [EditorSession.dropTargets] for the first place the type fits and inserts
 * there; a long press on a node and a drop on a container asks the same question and calls
 * [EditorSession.move]. The click is what makes the pane usable and testable without a gesture,
 * and the drag is what makes it an editor. Both go through `dispatch`, so an illegal drop is
 * refused by the planner rather than by the gesture.
 *
 * Each pane carries a `testTag` so a host's UI test can find it: `palette`, `canvas`,
 * `inspector`, `palette:<type>`, `inspector:<key>`. The canvas adds `canvas-surface` (the overlay
 * that owns pointers), `canvas-selection` and `canvas-drop-target` (the two outlines).
 */

@Composable
public fun PalettePane(
    sections: List<PaletteSection>,
    onInsert: (PaletteEntry) -> Unit,
    modifier: Modifier = Modifier,
    onDrop: ((PaletteEntry, Offset) -> Unit)? = null,
) {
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

/**
 * [state] as it stands, and nothing derived from it.
 *
 * `UiApp` is keyed on the document: a new document means a new page stack and a new page store,
 * which is the argument the desktop sample's `PreviewContent` makes at length.
 *
 * ### The page is a sheet on a desk
 *
 * The document renders inside a card on a tinted backdrop. That is not decoration: without it a
 * page with nothing on it is a blank lavender rectangle the same colour as the chrome around it,
 * and the reasonable reading of a blank rectangle is that the app broke. A white sheet with edges
 * on a grey desk is a page with nothing on it, which is what it is.
 */
@Composable
public fun CanvasPane(
    session: EditorSession,
    runtime: UiRuntime,
    state: PreviewState,
    modifier: Modifier = Modifier,
) {
    CanvasPane(session = session, runtime = runtime, state = state, modifier = modifier, onMeasured = {})
}

/**
 * [CanvasPane] with the boxes it measured handed back.
 *
 * The shell needs them because the chrome asks the same registry the keymap does (D41), and align
 * and distribute can only answer with the boxes on screen. The public entry point keeps its
 * signature — a host that draws the canvas has no use for the map — so this stays internal and the
 * module's ABI does not move for a seam the frame owns.
 */
@Composable
internal fun CanvasPane(
    session: EditorSession,
    runtime: UiRuntime,
    state: PreviewState,
    modifier: Modifier,
    onMeasured: (Map<NodeId, CanvasBox>) -> Unit,
    resources: (UiDocument) -> ResourceProvider = { ResourceProvider.Empty },
    pinnedWindowClass: EditorWindowClass? = null,
    platform: PlatformHost = PlatformHost.None,
    locale: String = "en",
) {
    val theme = MaterialTheme.colorScheme
    Column(modifier.background(theme.surfaceVariant).padding(12.dp)) {
        when (state) {
            PreviewState.Empty -> {
                PaneMessage("Nothing resolved yet.", isError = false)
            }

            is PreviewState.Refused -> {
                PaneMessage(
                    text =
                        state.reason
                            ?: state.diagnostics.joinToString("\n") { "${it.code.value}: ${it.message}" },
                    isError = true,
                )
            }

            is PreviewState.Rendered -> {
                val document: UiDocument = state.document
                if (document.nodes.size == 0) {
                    PaneMessage(
                        text = "This page has nothing on it yet — tap a component in the palette.",
                        isError = false,
                    )
                } else {
                    val navigator = remember(document) { BackStackNavigator(document.app.startPage) }

                    val bounds = remember(document) { NodeBounds() }
                    val environment =
                        remember(document, navigator, bounds, pinnedWindowClass, platform, locale) {
                            RuntimeEnvironment(
                                navigator = navigator,
                                hooks = bounds,
                                resources = resources(document),
                                forcedWidthDp = pinnedWindowClass?.previewWidthDp(),
                                platform = platform,
                                locale = locale,
                            )
                        }
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = theme.surface,
                        shape = MaterialTheme.shapes.medium,
                        shadowElevation = 1.dp,
                    ) {
                        EditorCanvas(
                            session = session,
                            runtime = runtime,
                            resolved = state.resolved,
                            document = document,
                            environment = environment,
                            bounds = bounds.measured,
                            onMeasured = onMeasured,
                        )
                    }
                }
            }
        }
    }
}

/** The width a pinned class previews at: its Material threshold, the width its row answers for. */
private fun EditorWindowClass.previewWidthDp(): Int =
    when (this) {
        EditorWindowClass.Compact -> 0
        EditorWindowClass.Medium -> EditorWindowClass.MediumWidthDp
        EditorWindowClass.Expanded -> EditorWindowClass.ExpandedWidthDp
    }

/**
 * The page, plus the two things an editor owes it: a selection you can see and a drag that moves.
 *
 * ### Why an overlay, and not a clickable on the preview
 *
 * `UiApp` is the real renderer, so its `m3.Button` really is a button. In edit mode a tap means
 * "select this node", not "press it" — a preview that runs the app while you are editing it is
 * how an author ends up unable to reach the thing they just dropped. The overlay therefore sits
 * above the preview and owns every pointer, which is the split the Android Studio layout editor
 * makes too: design mode, and a separate way to run.
 *
 * ### Why the coordinates are converted
 *
 * [bounds] are in root coordinates (the window), and a gesture position is local to this box.
 * `originInRoot` is the conversion, captured from the box itself, so a top bar or a palette above
 * the canvas does not shift every hit by its height.
 *
 * ### Why long-press to drag
 *
 * A plain drag on a canvas is also how a person scrolls it. `detectDragGesturesAfterLongPress`
 * makes "pick this up" an explicit act, and leaves the plain drag for panning, which starts only
 * on the page's margin so a drag that begins on a node still belongs to the reorder.
 */
@Composable
private fun EditorCanvas(
    session: EditorSession,
    runtime: UiRuntime,
    resolved: ResolvedDocument,
    document: UiDocument,
    environment: RuntimeEnvironment,
    bounds: Map<NodeId, Rect>,
    onMeasured: (Map<NodeId, CanvasBox>) -> Unit,
) {
    val selection: EditorSelection by session.selection.collectAsState()

    LaunchedEffect(bounds) { onMeasured(bounds.mapValues { it.value.toBox() }) }
    val theme = MaterialTheme.colorScheme
    var originInRoot: Offset by remember { mutableStateOf(Offset.Zero) }
    var drag: Drag by remember(document) { mutableStateOf<Drag>(Drag.None) }
    var viewport: EditorViewport by remember(document) { mutableStateOf(EditorViewport()) }
    val density: Density = LocalDensity.current
    val scope: CoroutineScope = rememberCoroutineScope()
    var motion: Job? by remember { mutableStateOf<Job?>(null) }

    fun cancelMotion() {
        motion?.cancel()
        motion = null
    }

    fun fling(velocity: Offset) {
        cancelMotion()
        if (velocity.getDistance() < FLING_THRESHOLD) return
        motion =
            scope.launch {
                val duration: Float = Physics.decayDuration()
                val start: Long = withFrameNanos { it }
                var travelledX: Float = 0f
                var travelledY: Float = 0f
                while (true) {
                    val seconds: Float = (withFrameNanos { it } - start) / NANOS_PER_SECOND
                    val x: Float = Physics.decay(velocity.x, seconds)
                    val y: Float = Physics.decay(velocity.y, seconds)
                    viewport = viewport.panned(x - travelledX, y - travelledY)
                    travelledX = x
                    travelledY = y
                    if (seconds >= duration) break
                }
            }
    }

    fun zoom(
        anchor: ViewPoint,
        factor: Float,
    ) {
        cancelMotion()
        val from: Float = viewport.scale
        val target: Float = (from * factor).coerceIn(EditorViewport.MinScale, EditorViewport.MaxScale)
        if (target == from) return
        motion =
            scope.launch {
                val duration: Float = Physics.springDuration(from, target, velocity = 0f, tolerance = 0.001f)
                val start: Long = withFrameNanos { it }
                while (true) {
                    val seconds: Float = (withFrameNanos { it } - start) / NANOS_PER_SECOND
                    viewport = viewport.scaledTo(anchor, Physics.spring(from, target, 0f, seconds))
                    if (seconds >= duration) break
                }
                viewport = viewport.scaledTo(anchor, target)
            }
    }

    fun snapOf(move: Drag.Move): Snap {
        val moving: CanvasBox = bounds[move.primary]?.toBox() ?: return Snap(move.delta.x, move.delta.y)
        val own: Set<NodeId> = move.ids.flatMap { subtreeOf(document, it) }.toSet()
        val others: List<CanvasBox> = bounds.filterKeys { it !in own }.values.map { it.toBox() }
        return Snapping.snap(
            moving = moving,
            others = others,
            delta = ViewPoint(move.delta.x, move.delta.y),
            threshold = with(density) { 6.dp.toPx() },
        )
    }

    fun resizeOf(resize: Drag.Resize): Resize? {
        val box: Rect = bounds[resize.node] ?: return null
        val perDp: Float = density.density * viewport.scale
        if (perDp <= 0f) return null
        return Resizing.apply(
            width = box.width / perDp,
            height = box.height / perDp,
            handle = resize.handle,
            delta = ViewPoint(resize.delta.x / perDp, resize.delta.y / perDp),
        )
    }

    val keyboardFocus: FocusRequester = remember { FocusRequester() }
    val clipboard: EditorClipboard = rememberEditorClipboard()

    LaunchedEffect(Unit) { runCatching { keyboardFocus.requestFocus() } }

    /**
     * Focus arrives on entry, so the arrows work without a click first.
     * One lookup and one call: the canvas no longer decides what a key means (D41).
     *
     * Everything the press needs is measured here — the boxes the runtime reported and the density
     * that turns them into dp — because that is what the frame knows and the registry cannot. The
     * press is consumed only when the command ran, so a key the editor has no use for still reaches
     * the rest of the window.
     */
    fun onKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        val command: EditorCommand =
            CommandRegistry.binding(
                key = event.key,
                shift = event.isShiftPressed,
                alt = event.isAltPressed,
                ctrl = event.isCtrlPressed,
                meta = event.isMetaPressed,
            ) ?: return false
        val state =
            EditorCommandState(
                session = session,
                boxes = bounds.mapValues { (_, box) -> box.toBox() },
                pxToDp = 1f / density.density,
                clipboard = clipboard,
            )
        if (!command.enabled(state)) return false
        return command.run(state)
    }

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { originInRoot = it.boundsInRoot().topLeft }
                .focusRequester(keyboardFocus)
                .focusable()
                .onPreviewKeyEvent { event -> onKey(event) },
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = viewport.scale
                        scaleY = viewport.scale
                        translationX = viewport.translationX
                        translationY = viewport.translationY
                        transformOrigin = TransformOrigin(0f, 0f)
                    },
        ) {
            key(document) {
                UiApp(runtime, resolved, environment)
            }
        }
        Box(
            modifier =
                Modifier
                    .matchParentSize()
                    .testTag("canvas-surface")
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            var panning = false
                            var last: Offset? = null
                            val tracker = VelocityTracker()
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull() ?: continue
                                if (!panning) {
                                    if (event.type == PointerEventType.Press && event.buttons.isTertiaryPressed) {
                                        panning = true
                                        last = change.position
                                        tracker.resetTracking()
                                        tracker.addPosition(change.uptimeMillis, change.position)
                                        change.consume()
                                    }
                                    continue
                                }
                                change.consume()
                                val previous = last
                                if (previous != null) {
                                    val delta = change.position - previous
                                    if (delta != Offset.Zero) {
                                        viewport = viewport.panned(delta.x, delta.y)
                                        tracker.addPosition(change.uptimeMillis, change.position)
                                    }
                                    last = change.position
                                }
                                if (event.type == PointerEventType.Release || !change.pressed) {
                                    panning = false
                                    last = null
                                    val velocity = tracker.calculateVelocity()
                                    fling(Offset(velocity.x, velocity.y))
                                }
                            }
                        }
                    }.pointerInput(Unit) {
                        awaitPointerEventScope {
                            var tracker: VelocityTracker? = null
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.size >= 2) {
                                    cancelMotion()

                                    val total: Offset =
                                        pressed.fold(Offset.Zero) { sum, change ->
                                            sum + (change.position - change.previousPosition)
                                        }
                                    val count: Float = pressed.size.toFloat()
                                    val centre: Offset =
                                        pressed.fold(Offset.Zero) { sum, change ->
                                            sum + change.position
                                        } / count
                                    val track: VelocityTracker =
                                        tracker ?: VelocityTracker().also {
                                            tracker = it
                                        }
                                    track.addPosition(event.changes.first().uptimeMillis, centre)
                                    if (total != Offset.Zero) {
                                        pressed.forEach { it.consume() }
                                        viewport = viewport.panned(total.x / count, total.y / count)
                                    }
                                    continue
                                }
                                if (pressed.isEmpty()) {
                                    val track: VelocityTracker? = tracker
                                    if (track != null) {
                                        tracker = null
                                        val velocity = track.calculateVelocity()
                                        fling(Offset(velocity.x, velocity.y))
                                    }
                                }
                                val change = event.changes.firstOrNull() ?: continue
                                val scroll = change.scrollDelta
                                if (scroll.y == 0f) continue
                                change.consume()
                                zoom(
                                    anchor = ViewPoint(change.position.x, change.position.y),
                                    factor =
                                        if (scroll.y < 0f) {
                                            EditorViewport.Step
                                        } else {
                                            1f / EditorViewport.Step
                                        },
                                )
                            }
                        }
                    }.pointerInput(document) {
                        var marquee: Drag.Marquee? = null
                        detectDragGestures(
                            onDragStart = { start ->
                                cancelMotion()
                                if (deepestNodeAt(document, bounds, start + originInRoot) == null) {
                                    marquee = Drag.Marquee(start = start, current = start)
                                    drag = marquee ?: Drag.None
                                }
                            },
                            onDrag = { change, _ ->
                                val current: Drag.Marquee? = marquee
                                if (current != null) {
                                    change.consume()
                                    marquee = current.copy(current = change.position)
                                    drag = marquee ?: Drag.None
                                }
                            },
                            onDragEnd = {
                                val current: Drag.Marquee? = marquee
                                if (current != null) {
                                    session.selectNodes(
                                        marqueeSelection(current, originInRoot, document, bounds),
                                    )
                                }
                                marquee = null
                                drag = Drag.None
                            },
                            onDragCancel = {
                                marquee = null
                                drag = Drag.None
                            },
                        )
                    }.pointerInput(document) {
                        detectTapGestures { position ->
                            cancelMotion()
                            runCatching { keyboardFocus.requestFocus() }
                            val hit = deepestNodeAt(document, bounds, position + originInRoot)

                            session.select(
                                if (hit == null) EditorSelection.None else EditorSelection.Node(hit),
                            )
                        }
                    }.pointerInput(document) {
                        val density: Density = this
                        var moving: Drag.Move? = null
                        detectDragGestures(
                            onDragStart = { start ->
                                cancelMotion()
                                val id = deepestNodeAt(document, bounds, start + originInRoot)

                                val chosen: Set<NodeId> =
                                    when (val current = session.selection.value) {
                                        is EditorSelection.Node -> setOf(current.id)
                                        is EditorSelection.Nodes -> current.ids
                                        else -> emptySet()
                                    }
                                moving =
                                    id?.let {
                                        Drag.Move(
                                            ids = if (it in chosen) chosen else setOf(it),
                                            primary = it,
                                            delta = Offset.Zero,
                                        )
                                    }
                                drag = moving ?: Drag.None
                            },
                            onDrag = { change, amount ->
                                val current = moving
                                if (current != null) {
                                    change.consume()
                                    moving = current.copy(delta = current.delta + amount)
                                    drag = moving ?: Drag.None
                                }
                            },
                            onDragEnd = {
                                val current = moving
                                if (current != null && (current.delta.x != 0f || current.delta.y != 0f)) {
                                    val snap = snapOf(current)
                                    session.moveBy(
                                        nodes = current.ids,
                                        dx = with(density) { snap.dx.toDp().value },
                                        dy = with(density) { snap.dy.toDp().value },
                                    )
                                }
                                moving = null
                                drag = Drag.None
                            },
                            onDragCancel = {
                                moving = null
                                drag = Drag.None
                            },
                        )
                    }.pointerInput(document) {
                        var targets: List<DropTarget> = emptyList()

                        detectDragGesturesAfterLongPress(
                            onDragStart = { position ->
                                cancelMotion()
                                val point = position + originInRoot
                                val id = deepestNodeAt(document, bounds, point)
                                val type: ComponentType? = id?.let { document.nodes[it]?.type }
                                if (id != null && type != null) {
                                    val own = subtreeOf(document, id)
                                    targets = session.dropTargets(type).filterNot { it.parent in own }
                                    drag =
                                        Drag.Reorder(
                                            node = id,
                                            target = dropTargetAt(document, bounds, targets, point),
                                        )
                                }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val current = drag
                                if (current is Drag.Reorder) {
                                    drag =
                                        current.copy(
                                            target =
                                                dropTargetAt(
                                                    document = document,
                                                    bounds = bounds,
                                                    targets = targets,
                                                    point = change.position + originInRoot,
                                                ),
                                        )
                                }
                            },
                            onDragEnd = {
                                val current = drag
                                if (current is Drag.Reorder) {
                                    val target = current.target
                                    if (target != null) session.move(current.node, target)
                                }
                                drag = Drag.None
                            },
                            onDragCancel = { drag = Drag.None },
                        )
                    },
        )

        (drag as? Drag.Reorder)?.target?.let { target ->
            Outline(
                box = bounds[target.parent],
                originInRoot = originInRoot,
                color = theme.tertiary,
                fill = theme.tertiary.copy(alpha = 0.10f),
                tag = "canvas-drop-target",
            )
        }
        (drag as? Drag.Move)?.let { move ->
            val snap = snapOf(move)
            move.ids.forEach { id ->
                Outline(
                    box = bounds[id]?.translate(snap.dx, snap.dy),
                    originInRoot = originInRoot,
                    color = theme.secondary,
                    fill = theme.secondary.copy(alpha = 0.12f),
                    tag = "canvas-move-preview",
                )
            }
            snap.guides.forEach { guide ->
                GuideLine(guide, originInRoot, theme.secondary)
            }
            snap.gaps.forEach { gap ->
                GapLabel(gap, originInRoot, density)
            }
        }
        (drag as? Drag.Marquee)?.let { marquee ->
            Outline(
                box =
                    Rect(
                        left = minOf(marquee.start.x, marquee.current.x),
                        top = minOf(marquee.start.y, marquee.current.y),
                        right = maxOf(marquee.start.x, marquee.current.x),
                        bottom = maxOf(marquee.start.y, marquee.current.y),
                    ),
                originInRoot = originInRoot,
                color = theme.primary,
                fill = theme.primary.copy(alpha = 0.08f),
                tag = "canvas-marquee",
            )
        }
        (drag as? Drag.Resize)?.let { resizing ->
            val box: Rect? = bounds[resizing.node]
            val resized: Resize? = resizeOf(resizing)
            if (box != null && resized != null) {
                val perDp: Float = density.density * viewport.scale
                val left: Float = box.left + resized.shiftX * perDp
                val top: Float = box.top + resized.shiftY * perDp
                Outline(
                    box = Rect(left, top, left + resized.width * perDp, top + resized.height * perDp),
                    originInRoot = originInRoot,
                    color = theme.secondary,
                    fill = theme.secondary.copy(alpha = 0.12f),
                    tag = "canvas-resize-preview",
                )
            }
        }
        val selectedIds: Set<NodeId> =
            when (val current = selection) {
                is EditorSelection.Node -> setOf(current.id)
                is EditorSelection.Nodes -> current.ids
                else -> emptySet()
            }
        val primary: NodeId? =
            when (val current = selection) {
                is EditorSelection.Node -> current.id
                is EditorSelection.Nodes -> current.primary
                else -> null
            }
        selectedIds.forEach { id ->
            Outline(
                box = bounds[id],
                originInRoot = originInRoot,
                color = theme.primary,
                fill = theme.primary.copy(alpha = if (id == primary) 0.06f else 0.04f),
                tag = "canvas-selection",
            )
        }

        val selectedBox: Rect? = if (selectedIds.size == 1) primary?.let { bounds[it] } else null
        if (primary != null && selectedBox != null && drag == Drag.None) {
            Handle.entries.forEach { handle ->
                ResizeHandleGrip(
                    handle = handle,
                    box = selectedBox,
                    originInRoot = originInRoot,
                    onStart = {
                        cancelMotion()
                        drag = Drag.Resize(primary, handle, Offset.Zero)
                    },
                    onDrag = { amount ->
                        val current: Drag = drag
                        if (current is Drag.Resize) {
                            drag = current.copy(delta = current.delta + amount)
                        }
                    },
                    onEnd = {
                        val current: Drag = drag
                        if (current is Drag.Resize) {
                            val resized: Resize? = resizeOf(current)
                            if (resized != null) {
                                session.resizeBy(
                                    node = current.node,
                                    width = resized.width,
                                    height = resized.height,
                                    shiftX = resized.shiftX,
                                    shiftY = resized.shiftY,
                                )
                            }
                        }
                        drag = Drag.None
                    },
                )
            }
        }
    }
}

/** What a finger is doing on the canvas. A value, so a drag has no half-set fields. */
private sealed interface Drag {
    data object None : Drag

    /** A long-press drag, choosing the container the node will land in. */
    data class Reorder(
        val node: NodeId,
        val target: DropTarget?,
    ) : Drag

    /**
     * A plain drag, moving every node in [ids] by a screen-pixel delta it commits on release.
     *
     * [primary] is the node the finger started on: the snap is measured against its box, and the
     * rest of the group follows the correction it earns so the arrangement does not deform.
     */
    data class Move(
        val ids: Set<NodeId>,
        val primary: NodeId,
        val delta: Offset,
    ) : Drag

    /** A drag on one of the eight grips, in screen pixels until the release turns it into dp. */
    data class Resize(
        val node: NodeId,
        val handle: Handle,
        val delta: Offset,
    ) : Drag

    /** A drag that started on the page's margin: a selection rectangle, in screen pixels. */
    data class Marquee(
        val start: Offset,
        val current: Offset,
    ) : Drag
}

/**
 * The nodes a marquee catches.
 *
 * A box is caught when it overlaps the rectangle, and only the deepest hit survives: a marquee
 * over a panel's children selects the children, which is what a person drawing a box around two
 * labels means, while a marquee over the panel's own padding selects the panel. Page roots are
 * never caught — they cover the whole canvas, so they would swallow every other answer.
 */
private fun marqueeSelection(
    marquee: Drag.Marquee,
    originInRoot: Offset,
    document: UiDocument,
    bounds: Map<NodeId, Rect>,
): Set<NodeId> {
    val area: Rect =
        Rect(
            left = minOf(marquee.start.x, marquee.current.x) + originInRoot.x,
            top = minOf(marquee.start.y, marquee.current.y) + originInRoot.y,
            right = maxOf(marquee.start.x, marquee.current.x) + originInRoot.x,
            bottom = maxOf(marquee.start.y, marquee.current.y) + originInRoot.y,
        )
    val roots: Set<NodeId> =
        document.pages.values
            .map { it.root }
            .toSet()
    val hits: List<NodeId> =
        bounds
            .filterKeys { it !in roots }
            .filterValues { it.overlaps(area) }
            .keys
            .toList()
    return hits
        .filter { id ->
            hits.none { other -> other != id && other in subtreeOf(document, id) }
        }.toSet()
}

/** How large a grip is drawn, in dp. Small enough not to cover the edge it grabs. */
private val HANDLE_SIZE = 12.dp

/**
 * One grip on the selected node's box.
 *
 * The grip only reports; it owns no state. The drag delta lives on the canvas so the preview and
 * the commit read the same value — a grip with its own accumulator would let the two disagree by
 * however many frames the release took.
 */
@Composable
private fun ResizeHandleGrip(
    handle: Handle,
    box: Rect,
    originInRoot: Offset,
    onStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onEnd: () -> Unit,
) {
    val density: Density = LocalDensity.current
    val half: Float = with(density) { HANDLE_SIZE.toPx() } / 2f
    val x: Float =
        (
            when {
                handle.left -> box.left
                handle.right -> box.right
                else -> box.center.x
            } - originInRoot.x
        ) - half
    val y: Float =
        (
            when {
                handle.top -> box.top
                handle.bottom -> box.bottom
                else -> box.center.y
            } - originInRoot.y
        ) - half
    Box(
        modifier =
            Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .size(HANDLE_SIZE)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.primary)
                .pointerInput(handle, box) {
                    detectDragGestures(
                        onDragStart = { onStart() },
                        onDrag = { change, amount ->
                            change.consume()
                            onDrag(amount)
                        },
                        onDragEnd = { onEnd() },
                        onDragCancel = { onEnd() },
                    )
                }.testTag("canvas-handle-${handle.tag}"),
    )
}

/**
 * One measured box drawn where the node actually is.
 *
 * A no-op when [box] is null, which is the honest answer for "not measured yet": a ring drawn at
 * the origin would be a claim about a node that has not been laid out.
 */
@Composable
private fun Outline(
    box: Rect?,
    originInRoot: Offset,
    color: Color,
    fill: Color,
    tag: String,
) {
    if (box == null) return
    val density: Density = LocalDensity.current
    val local: Rect = box.translate(-originInRoot.x, -originInRoot.y)
    Box(
        modifier =
            Modifier
                .offset { IntOffset(local.left.roundToInt(), local.top.roundToInt()) }
                .size(
                    width = with(density) { local.width.toDp() },
                    height = with(density) { local.height.toDp() },
                ).background(fill)
                .border(2.dp, color, MaterialTheme.shapes.extraSmall)
                .testTag(tag),
    )
}

/**
 * One alignment line, drawn across the boxes that share it.
 *
 * A one-pixel line in a translucent colour: the guide is a measurement, not a decoration, so it
 * never competes with the node being dragged.
 */
@Composable
private fun GuideLine(
    guide: Guide,
    originInRoot: Offset,
    color: Color,
) {
    val length: Float = guide.to - guide.from
    if (length <= 0f) return
    val start: Float = guide.at - if (guide.vertical) originInRoot.x else originInRoot.y
    val from: Float = guide.from - if (guide.vertical) originInRoot.y else originInRoot.x
    Box(
        modifier =
            Modifier
                .offset { IntOffset(start.roundToInt(), from.roundToInt()) }
                .then(if (guide.vertical) Modifier.width(1.dp) else Modifier.height(1.dp))
                .then(
                    if (guide.vertical) {
                        Modifier.height(with(LocalDensity.current) { length.toDp() })
                    } else {
                        Modifier.width(with(LocalDensity.current) { length.toDp() })
                    },
                ).background(color.copy(alpha = 0.7f)),
    )
}

/**
 * The distance between the dragged box and a neighbour, as the number a person would type.
 *
 * Placed at the middle of the gap so it reads as belonging to it; the value is converted back to
 * dp, which is the unit the document stores and the inspector shows.
 */
@Composable
private fun GapLabel(
    gap: Gap,
    originInRoot: Offset,
    density: Density,
) {
    val at: Float = gap.at - if (gap.vertical) originInRoot.x else originInRoot.y
    val along: Float = gap.along - if (gap.vertical) originInRoot.y else originInRoot.x
    val text: String =
        with(density) {
            gap.size
                .toDp()
                .value
                .roundToInt()
        }.toString()
    Box(
        modifier =
            Modifier
                .offset {
                    if (gap.vertical) {
                        IntOffset(at.roundToInt() - 12, along.roundToInt() - 8)
                    } else {
                        IntOffset(along.roundToInt() - 12, at.roundToInt() - 8)
                    }
                }.background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.extraSmall)
                .padding(horizontal = 4.dp, vertical = 1.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The same four numbers, in the type the snap arithmetic takes. */
private fun Rect.toBox(): CanvasBox = CanvasBox(left, top, right, bottom)

/** A line in the canvas when there is nothing to draw: what is missing, and in what colour. */
@Composable
private fun PaneMessage(
    text: String,
    isError: Boolean,
) {
    Text(
        text = text,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(16.dp),
    )
}

/**
 * Whether [draft] is something this field has not handed to the document yet.
 *
 * [sent] is the text the field last handed to the document, not the document's canonical form
 * of the value: those differ (`1` typed prints back as `1`, an expression prints back
 * normalised), and comparing against the canonical form would commit a value nobody touched.
 * What the rule protects is history — a field that gains and loses focus without being typed in
 * adds no command.
 */
internal fun isNewEdit(
    sent: String,
    draft: String,
): Boolean = sent != draft

/**
 * The selected node's properties, each committed when its field is left.
 *
 * The field is local until it is committed — on focus loss, or on the keyboard's **Done** —
 * because parsing on every keystroke would report a half-typed expression as a refusal, and the
 * document is the thing being edited. A commit that changes nothing is skipped by [isNewEdit];
 * one the engine refuses says why under the field instead of silently reverting, which is what a
 * commit-per-row button used to hide.
 */
@Composable
public fun InspectorPane(
    session: EditorSession,
    selection: EditorSelection,
    modifier: Modifier = Modifier,
) {
    val theme = MaterialTheme.colorScheme
    val documentState by session.controller.state.collectAsState()
    val sessionSelection by session.selection.collectAsState()
    @Suppress("UNUSED_EXPRESSION")
    sessionSelection
    val model: InspectorModel? = remember(selection, sessionSelection, documentState.document) { session.inspector() }
    if (model == null) {
        Text(
            text = "Select a node to inspect it.",
            color = theme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            modifier = modifier.background(theme.surface).padding(12.dp),
        )
        return
    }
    val paneScroll = rememberScrollState()
    val paneScope = rememberCoroutineScope()
    Column(
        modifier
            .background(theme.surface)
            .padding(12.dp)
            .verticalScroll(paneScroll),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(model.displayName, style = MaterialTheme.typography.titleMedium)
        Text(model.type.value, style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant)
        model.properties.forEach { row ->
            PropertyField(session, model.node, row)
        }
        ModifiersSection(session, model) {
            paneScope.launch {
                kotlinx.coroutines.delay(60)
                paneScroll.animateScrollTo(paneScroll.maxValue)
            }
        }
    }
}

/** One property's field: a local draft, and the two ways it stops being local. */
@Composable
private fun PropertyField(
    session: EditorSession,
    node: NodeId,
    row: PropertyRow,
) {
    val document = session.document
    val theme =
        document.theme?.let { document.themes[it] }
            ?: if (document.themes.size == 1) document.themes.values.single() else null
    TypedRowField(
        row = row,
        commitValue = { session.setPropertyValue(node, row.key, it) },
        commitText = { session.setProperty(node, row.key, it) },
        pickResource = { session.setResourceProperty(node, row.key, it) },
        clearSibling = { session.setPropertyValue(node, it, null) },
        colorSwatches = theme?.colors?.map { (role, spec) -> role.value to Value.Color(spec.light) }.orEmpty(),
        commitClearing = { value, clear -> session.setPropertyValueClearing(node, row.key, value, clear) },
        commitResourceClearing = { id, clear -> session.setResourcePropertyClearing(node, row.key, id, clear) },
    )
}

/**
 * A text field over one row: a local draft, and the two ways it stops being local.
 *
 * [commit] is the write the field makes when the draft stops being local; property and
 * modifier-argument fields differ only in which write that is.
 */
@Composable
internal fun EditableField(
    row: PropertyRow,
    testTag: String,
    commitWrite: (String) -> PropertyWrite,
) {
    val theme = MaterialTheme.colorScheme

    val focus = remember(testTag) { mutableStateOf(false) }
    var text by remember(testTag) { mutableStateOf(row.text) }
    var sent by remember(testTag) { mutableStateOf(row.text) }
    var refusal by remember(testTag) { mutableStateOf<String?>(null) }

    LaunchedEffect(testTag, row.text) {
        if (!focus.value) {
            text = row.text
            sent = row.text
            refusal = null
        }
    }

    fun commit() {
        if (!isNewEdit(sent, text)) return
        val parsed = PropertyText.apply(text)
        if (parsed is PropertyEdit.Value) {
            val newValue = (parsed.value as? PropertyValue.Const)?.value
            val convertibleEnumText =
                (newValue as? Value.Str)?.v?.takeIf { spelled ->
                    ((row.type as? TypeRef.Nullable)?.inner ?: row.type) is TypeRef.Enum &&
                        row.enumOptions.any { it.name == spelled }
                }
            if (hasVariantNote(row, newValue) && convertibleEnumText == null) {
                refusal = "${row.key.value} has the wrong kind of value"
                return
            }
        }
        when (val write = commitWrite(text)) {
            is PropertyWrite.Unparseable -> {
                refusal = write.message
            }

            is PropertyWrite.Refused -> {
                refusal = write.reasons.joinToString("; ") { it.message }
            }

            is PropertyWrite.Applied -> {
                sent = text
                refusal = null
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                refusal = null
            },
            label = { Text(row.key.value + if (row.required) " *" else "") },
            isError =
                refusal != null ||
                    (row.isExpression && PropertyText.apply(text) is PropertyEdit.Unparseable),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onFocusChanged {
                        focus.value = it.isFocused
                        if (!it.isFocused) commit()
                    }.testTag(testTag),
        )

        refusal?.let {
            Text(it, color = theme.error, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/**
 * The document's pages as chips: tap one to select it, tap the add chip for a new page.
 *
 * Selection is the whole of what a chip does today — the canvas still starts at the
 * document's start page — but the bar is what makes the pages a document holds visible,
 * and the add chip is the only way to grow that list without leaving the editor.
 */
@Composable
public fun PageBar(
    session: EditorSession,
    modifier: Modifier = Modifier,
) {
    val document = session.document
    val selected: EditorSelection by session.selection.collectAsState()
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag("page-bar")
                .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (page in document.pages.values) {
            val isSelected = (selected as? EditorSelection.Page)?.id == page.id
            Surface(
                onClick = { session.select(EditorSelection.Page(page.id)) },
                shape = RoundedCornerShape(8.dp),
                color =
                    if (isSelected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                modifier = Modifier.testTag("page:${page.id.value}"),
            ) {
                Text(
                    text = page.name,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
        }
        Surface(
            onClick = { addPageFromBar(session) },
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.testTag("page-add"),
        ) {
            Text(
                text = "+ Page",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
    }
}

/** Adds the next numbered page whose route no page holds yet. */
private fun addPageFromBar(session: EditorSession) {
    val routes =
        session.document.pages.values
            .map { it.route }
            .toSet()
    var n = session.document.pages.size + 1
    var route = "/page-$n"
    while (route in routes) {
        n += 1
        route = "/page-$n"
    }
    session.addPage("Page $n", route)
}

/**
 * The open-document button and its menu: pick a new file, or reopen a recent one.
 *
 * The host owns both halves — [onOpenPicker] shows the platform picker, [onOpenLocation]
 * opens a recorded path — because where a document lives is the host's answer, and this menu
 * only remembers the order. A location's label is its file name: the path is the host's
 * spelling and the person thinks in documents.
 */
@Composable
public fun OpenDocumentMenu(
    recents: List<String>,
    onOpenPicker: () -> Unit,
    onOpenLocation: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open: Boolean by remember { mutableStateOf(false) }
    Box(modifier) {
        IconButton(onClick = { open = true }, modifier = Modifier.testTag("open-document")) {
            Icon(Icons.Filled.FolderOpen, contentDescription = "Open document")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Open…") },
                onClick = {
                    open = false
                    onOpenPicker()
                },
                modifier = Modifier.testTag("open-document-item"),
            )
            recents.forEach { location ->
                DropdownMenuItem(
                    text = { Text(location.substringAfterLast('/').substringAfterLast('\\')) },
                    onClick = {
                        open = false
                        onOpenLocation(location)
                    },
                    modifier = Modifier.testTag("recent:$location"),
                )
            }
        }
    }
}

/** Below this speed, in pixels per second, a release is a stop rather than a fling. */
private const val FLING_THRESHOLD: Float = 240f

/** `withFrameNanos` counts nanoseconds; the physics counts seconds. */
private const val NANOS_PER_SECOND: Float = 1_000_000_000f
