package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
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
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.analysis.Analyzer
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
import dev.rotalex.lutter.editor.Physics
import dev.rotalex.lutter.editor.Placement
import dev.rotalex.lutter.editor.PreviewConfiguration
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
import dev.rotalex.lutter.model.doc.ModifierEntry
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.index.DocumentIndex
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
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/** Keeps the preview following [preview]'s session for the life of the composition. */
@Composable
public fun FollowPreview(preview: EditorPreview) {
    LaunchedEffect(preview) {
        preview.follow()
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
    previewConfig: PreviewConfiguration = PreviewConfiguration.DEFAULT,
    running: Boolean = false,
    onExitRun: () -> Unit = {},
) {
    CanvasPane(
        session = session,
        runtime = runtime,
        state = state,
        modifier = modifier,
        onMeasured = {},
        previewConfig = previewConfig,
        running = running,
        onExitRun = onExitRun,
    )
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
    previewConfig: PreviewConfiguration = PreviewConfiguration.DEFAULT,
    running: Boolean = false,
    onExitRun: () -> Unit = {},
) {
    val theme = MaterialTheme.colorScheme
    val activePageId: dev.rotalex.lutter.model.ids.PageId? by session.activePage.collectAsState()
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
                val activePage =
                    activePageId?.let { document.pages[it] } ?: document.pages[document.app.startPage]
                if (activePage == null) {
                    PaneMessage(
                        text = "This document has no pages yet.",
                        isError = false,
                    )
                } else if (document.nodes.size == 0) {
                    PaneMessage(
                        text = "This page has nothing on it yet — tap a component in the palette.",
                        isError = false,
                    )
                } else {
                    val effectiveLocale: String =
                        if (previewConfig.locale.isBlank()) locale else previewConfig.locale
                    val legacyPinned: PreviewConfiguration? =
                        pinnedWindowClass?.let { pinned ->
                            PreviewConfiguration.DEFAULT.copy(
                                device = PreviewConfiguration.forWindowClass(pinned),
                                customWidthDp =
                                    when (pinned) {
                                        EditorWindowClass.Compact -> 390
                                        EditorWindowClass.Medium -> EditorWindowClass.MediumWidthDp
                                        EditorWindowClass.Expanded -> EditorWindowClass.ExpandedWidthDp
                                    },
                                customHeightDp =
                                    when (pinned) {
                                        EditorWindowClass.Compact -> 844
                                        EditorWindowClass.Medium -> 800
                                        EditorWindowClass.Expanded -> 800
                                    },
                            )
                        }
                    val effectiveConfig: PreviewConfiguration = legacyPinned ?: previewConfig
                    val navigator =
                        remember(document, activePage.id, running) {
                            BackStackNavigator(activePage.id)
                        }
                    val hiddenNow: Set<NodeId> by session.hiddenNodes.collectAsState()
                    val visibleDocument: UiDocument =
                        remember(document, hiddenNow) { withoutHidden(document, hiddenNow) }
                    val visibleResolved: ResolvedDocument =
                        remember(visibleDocument, state.resolved) {
                            if (visibleDocument === document) {
                                state.resolved
                            } else {
                                Analyzer(session.schema).analyze(visibleDocument).resolved
                                    ?: state.resolved
                            }
                        }
                    val bounds = remember(document, activePage.id) { NodeBounds() }
                    val environment =
                        remember(
                            document,
                            navigator,
                            bounds,
                            effectiveConfig,
                            pinnedWindowClass,
                            platform,
                            effectiveLocale,
                        ) {
                            RuntimeEnvironment(
                                navigator = navigator,
                                hooks = bounds,
                                resources = resources(document),
                                forcedWidthDp = effectiveConfig.forcedWidthDp(),
                                platform = platform,
                                locale = effectiveLocale,
                                darkTheme = effectiveConfig.dark,
                            )
                        }
                    BoxWithConstraints(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val frame = effectiveConfig.frameDp()
                        val frameModifier: Modifier =
                            if (frame == null) {
                                Modifier.fillMaxSize()
                            } else {
                                val fit: Float =
                                    minOf(
                                        maxWidth.value / frame.first.toFloat(),
                                        maxHeight.value / frame.second.toFloat(),
                                    )
                                Modifier.size(
                                    width = (frame.first * fit).dp,
                                    height = (frame.second * fit).dp,
                                )
                            }
                        CompositionLocalProvider(
                            LocalDensity provides
                                Density(
                                    density = LocalDensity.current.density,
                                    fontScale = LocalDensity.current.fontScale * effectiveConfig.fontScale,
                                ),
                        ) {
                            Surface(
                                modifier = frameModifier.testTag("preview-frame"),
                                color = theme.surface,
                                shape = MaterialTheme.shapes.medium,
                                shadowElevation = 1.dp,
                            ) {
                                EditorCanvas(
                                    session = session,
                                    runtime = runtime,
                                    resolved = visibleResolved,
                                    document = visibleDocument,
                                    environment = environment,
                                    bounds = bounds.measured,
                                    onMeasured = onMeasured,
                                    pageId = activePage.id,
                                    running = running,
                                    onExitRun = onExitRun,
                                )
                            }
                        }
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
 * ### Gesture arbitration
 *
 * Detectors run in this order, and each wins only inside its own claim: the tertiary-button
 * pan loop first (Initial pass, middle/back button only); then the wheel/pinch zoom loop;
 * then ONE unified drag detector that owns tap, move, marquee and long-press reorder as a
 * single state machine — the press hit-test decides at drag start (on a node: move once the
 * slop is crossed, reorder if it is held still past the long-press timeout; on empty canvas:
 * marquee), so a drag that starts on a node can never also marquee and a marquee can never
 * move a node. Separate competing `detectDragGestures` calls cannot promise that: the first
 * to cross the slop locks the pointer and starves the rest, which is why this is one detector
 * with one writer to [drag]. Resize grips sit above the overlay on their own nodes and only
 * exist while idle with a single selection, so they never race the drag detector.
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
    pageId: dev.rotalex.lutter.model.ids.PageId,
    running: Boolean = false,
    onExitRun: () -> Unit = {},
) {
    val selection: EditorSelection by session.selection.collectAsState()

    LaunchedEffect(bounds) { onMeasured(bounds.mapValues { it.value.toBox() }) }
    val theme = MaterialTheme.colorScheme
    var originInRoot: Offset by remember { mutableStateOf(Offset.Zero) }
    var drag: Drag by remember(document) { mutableStateOf<Drag>(Drag.None) }
    var gestureCancel: Int by remember(document) { mutableIntStateOf(0) }
    var refusal: String? by remember(document) { mutableStateOf(null) }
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
        val boxes: Map<NodeId, Rect> = move.frozenBounds.ifEmpty { bounds }
        val moving: CanvasBox = boxes[move.primary]?.toBox() ?: return Snap(move.delta.x, move.delta.y)
        val own: Set<NodeId> = move.ids.flatMap { subtreeOf(document, it) }.toSet()
        val others: List<CanvasBox> = boxes.filterKeys { it !in own }.values.map { it.toBox() }
        return Snapping.snap(
            moving = moving,
            others = others,
            delta = ViewPoint(move.delta.x, move.delta.y),
            threshold = with(density) { 6.dp.toPx() },
        )
    }

    fun resizeOf(resize: Drag.Resize): Resize? {
        val box: Rect = resize.frozenBox ?: bounds[resize.node] ?: return null
        // The box was frozen at drag start, so its size converts with the scale at that
        // moment — converting with a later, still-settling zoom would jump the size.
        val frozenPerDp: Float = density.density * resize.frozenScale
        if (frozenPerDp <= 0f) return null
        return Resizing.apply(
            width = box.width / frozenPerDp,
            height = box.height / frozenPerDp,
            handle = resize.handle,
            delta = ViewPoint(resize.delta.x / frozenPerDp, resize.delta.y / frozenPerDp),
        )
    }

    /**
     * The one screen-to-canvas conversion every gesture path shares.
     *
     * [bounds] are recorded by `NodeBounds` in layout-root coordinates: the canvas box's root
     * origin plus the node's unscaled position (the hook's `boundsInRoot()` does not include the
     * viewport's `graphicsLayer` scale/translation). A pointer position local to the canvas
     * surface is in screen pixels, so it reaches bounds space only by undoing the viewport
     * transform first — `(local - translation) / scale`, then re-anchoring at [originInRoot].
     * [screenLocalOf] is its inverse, for drawing overlays back at the rendered position.
     * Hit-testing, marquee, move, reorder and resize all convert through these two functions;
     * no detector converts ad hoc.
     */
    fun boundsPoint(local: Offset): Offset =
        Offset(
            originInRoot.x + (local.x - viewport.translationX) / viewport.scale,
            originInRoot.y + (local.y - viewport.translationY) / viewport.scale,
        )

    fun screenLocalOf(point: Offset): Offset =
        Offset(
            (point.x - originInRoot.x) * viewport.scale + viewport.translationX,
            (point.y - originInRoot.y) * viewport.scale + viewport.translationY,
        )

    fun screenRectOf(box: Rect): Rect {
        val topLeft: Offset = screenLocalOf(box.topLeft)
        val bottomRight: Offset = screenLocalOf(box.bottomRight)
        return Rect(topLeft.x, topLeft.y, bottomRight.x, bottomRight.y)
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
        if (running && event.key == Key.Escape) {
            onExitRun()
            return true
        }
        if (event.key == Key.Escape && drag != Drag.None) {
            drag = Drag.None
            gestureCancel++
            return true
        }
        if (running) return false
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
            val moveSnap: Snap? = (drag as? Drag.Move)?.let { snapOf(it) }
            val resizeCalc: Resize? = (drag as? Drag.Resize)?.let { resizeOf(it) }
            val previewDoc: UiDocument? =
                previewDocument(document, drag, moveSnap, resizeCalc, density)
            val previewResolved: ResolvedDocument? =
                remember(previewDoc) {
                    previewDoc?.let { Analyzer(session.schema).analyze(it).resolved }
                }
            key(previewDoc ?: document) {
                UiApp(runtime, previewResolved ?: resolved, environment)
            }
        }
        if (!running) {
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
                            // One detector owns plain drags, taps, marquee and long-press reorder:
                            // separate competing detectors starve each other (the first to cross the
                            // slop locks the pointer), so arbitration happens here, in one state
                            // machine, from the hit test taken at the press — see the canvas KDoc.
                            val longPressMillis: Long = viewConfiguration.longPressTimeoutMillis
                            val touchSlop: Float = viewConfiguration.touchSlop
                            awaitPointerEventScope {
                                while (true) {
                                    val downEvent = awaitPointerEvent()
                                    val down =
                                        downEvent.changes.firstOrNull {
                                            it.changedToDown() && !it.isConsumed
                                        } ?: continue
                                    down.consume()
                                    cancelMotion()
                                    refusal = null
                                    val cancelAtStart: Int = gestureCancel
                                    val start: Offset = down.position
                                    val hit: NodeId? =
                                        deepestNodeAt(document, bounds, boundsPoint(start), pageId)
                                    var mode = 0
                                    var marquee: Drag.Marquee? = null
                                    var moving: Drag.Move? = null
                                    var reorderTargets: List<DropTarget> = emptyList()
                                    var frozen: Map<NodeId, Rect> = bounds
                                    var last: Offset = start
                                    var lastUptime: Long = down.uptimeMillis
                                    var finished = false

                                    fun startReorder() {
                                        val id = hit ?: return
                                        if (session.isLockedNode(id)) {
                                            refusal = "Locked nodes cannot be moved"
                                            mode = 4
                                            return
                                        }
                                        val type: ComponentType = document.nodes[id]?.type ?: return
                                        val own: Set<NodeId> = subtreeOf(document, id)
                                        frozen = bounds.toMap()
                                        reorderTargets =
                                            session.dropTargets(type).filterNot { it.parent in own }
                                        mode = 3
                                        val point: Offset = boundsPoint(start)
                                        drag =
                                            Drag.Reorder(
                                                node = id,
                                                target =
                                                    dropTargetAt(document, frozen, reorderTargets, point, pageId)
                                                        ?.let {
                                                            insertionTarget(document, frozen, id, it, point)
                                                        },
                                                frozenBounds = frozen,
                                            )
                                    }

                                    while (!finished) {
                                        val remaining: Long? =
                                            if (mode == 0 && hit != null) {
                                                (
                                                    down.uptimeMillis + longPressMillis - lastUptime
                                                ).coerceAtLeast(0L)
                                            } else {
                                                null
                                            }
                                        var cancelled = false
                                        val event =
                                            try {
                                                if (remaining != null && remaining > 0L) {
                                                    withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                                } else {
                                                    awaitPointerEvent()
                                                }
                                            } catch (cancelledEvent: kotlinx.coroutines.CancellationException) {
                                                // A cancelled pointer lands here; a cancelled scope
                                                // rethrows at the outer await below and ends the input.
                                                cancelled = true
                                                null
                                            }
                                        if (cancelled || gestureCancel != cancelAtStart) {
                                            // Esc (or a pointer cancellation) abandons this gesture:
                                            // nothing below runs, so release writes nothing.
                                            drag = Drag.None
                                            break
                                        }
                                        if (event == null) {
                                            startReorder()
                                            continue
                                        }
                                        val change = event.changes.firstOrNull() ?: continue
                                        lastUptime = change.uptimeMillis
                                        if (mode == 0 && change.isConsumed) {
                                            // An inner handler (a resize grip) claimed this gesture at
                                            // the slop crossing; abandon it without touching drag state.
                                            finished = true
                                            break
                                        }
                                        if (
                                            mode == 0 &&
                                            hit != null &&
                                            change.uptimeMillis - down.uptimeMillis >= longPressMillis &&
                                            (change.position - start).getDistance() <= touchSlop
                                        ) {
                                            startReorder()
                                        }
                                        if (change.changedToUp() || !change.pressed) {
                                            when (mode) {
                                                0 -> {
                                                    runCatching { keyboardFocus.requestFocus() }
                                                    session.select(
                                                        if (hit == null) {
                                                            EditorSelection.None
                                                        } else {
                                                            EditorSelection.Node(hit)
                                                        },
                                                    )
                                                }

                                                1 -> {
                                                    val current = moving
                                                    if (
                                                        current != null &&
                                                        (current.delta.x != 0f || current.delta.y != 0f)
                                                    ) {
                                                        val snap = snapOf(current)
                                                        session.moveBy(
                                                            nodes = current.ids,
                                                            dx = with(density) { snap.dx.toDp().value },
                                                            dy = with(density) { snap.dy.toDp().value },
                                                        )
                                                    }
                                                }

                                                2 -> {
                                                    val current = marquee
                                                    if (current != null) {
                                                        session.selectNodes(
                                                            marqueeSelection(
                                                                current,
                                                                ::boundsPoint,
                                                                document,
                                                                bounds,
                                                            ),
                                                        )
                                                    }
                                                }

                                                else -> {
                                                    val current = drag as? Drag.Reorder
                                                    val target = current?.target
                                                    if (mode == 3 && current != null && target != null) {
                                                        session.move(
                                                            current.node,
                                                            realIndexForVisible(
                                                                session.document,
                                                                session.hiddenNodes.value,
                                                                current.node,
                                                                target,
                                                            ),
                                                        )
                                                    }
                                                }
                                            }
                                            drag = Drag.None
                                            finished = true
                                            break
                                        }
                                        val amount: Offset = change.position - last
                                        last = change.position
                                        if (mode == 0) {
                                            if ((change.position - start).getDistance() > touchSlop) {
                                                if (hit != null) {
                                                    val chosen: Set<NodeId> =
                                                        when (val current = session.selection.value) {
                                                            is EditorSelection.Node -> setOf(current.id)
                                                            is EditorSelection.Nodes -> current.ids
                                                            else -> emptySet()
                                                        }
                                                    if (session.isLockedNode(hit)) {
                                                        refusal = "Locked nodes cannot be moved"
                                                        mode = 4
                                                        drag = Drag.None
                                                        continue
                                                    }
                                                    frozen = bounds.toMap()
                                                    val startedMove =
                                                        Drag.Move(
                                                            ids = if (hit in chosen) chosen else setOf(hit),
                                                            primary = hit,
                                                            delta =
                                                                Offset(
                                                                    (change.position.x - start.x) /
                                                                        viewport.scale,
                                                                    (change.position.y - start.y) /
                                                                        viewport.scale,
                                                                ),
                                                            frozenBounds = frozen,
                                                        )
                                                    moving = startedMove
                                                    mode = 1
                                                    drag = startedMove
                                                } else {
                                                    marquee =
                                                        Drag.Marquee(
                                                            start = start,
                                                            current = change.position,
                                                        )
                                                    mode = 2
                                                    drag = marquee
                                                }
                                                change.consume()
                                            }
                                            continue
                                        }
                                        change.consume()
                                        when (mode) {
                                            1 -> {
                                                val current = moving
                                                if (current != null) {
                                                    val scale: Float = viewport.scale
                                                    moving =
                                                        current.copy(
                                                            delta =
                                                                Offset(
                                                                    (change.position.x - start.x) / scale,
                                                                    (change.position.y - start.y) / scale,
                                                                ),
                                                        )
                                                    drag = moving
                                                }
                                            }

                                            2 -> {
                                                val current = marquee
                                                if (current != null) {
                                                    marquee = current.copy(current = change.position)
                                                    drag = marquee
                                                }
                                            }

                                            else -> {
                                                val current = drag as? Drag.Reorder
                                                if (current != null) {
                                                    val point: Offset = boundsPoint(change.position)
                                                    drag =
                                                        current.copy(
                                                            target =
                                                                dropTargetAt(
                                                                    document,
                                                                    frozen,
                                                                    reorderTargets,
                                                                    point,
                                                                    pageId,
                                                                )?.let {
                                                                    insertionTarget(
                                                                        document,
                                                                        frozen,
                                                                        current.node,
                                                                        it,
                                                                        point,
                                                                    )
                                                                },
                                                        )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        },
            )
        }

        (drag as? Drag.Reorder)?.let { reorder ->
            val frozen: Map<NodeId, Rect> = reorder.frozenBounds.ifEmpty { bounds }
            reorder.target?.let { target ->
                Outline(
                    screenRect = frozen[target.parent]?.let { screenRectOf(it) },
                    color = theme.tertiary,
                    fill = theme.tertiary.copy(alpha = 0.10f),
                    tag = "canvas-drop-target",
                )
                InsertionLine(
                    document = document,
                    frozen = frozen,
                    node = reorder.node,
                    target = target,
                    toScreen = ::screenLocalOf,
                    color = theme.tertiary,
                )
            }
        }
        (drag as? Drag.Move)?.let { move ->
            val snap = snapOf(move)
            val frozen: Map<NodeId, Rect> = move.frozenBounds.ifEmpty { bounds }
            move.ids.forEach { id ->
                Outline(
                    screenRect = frozen[id]?.translate(snap.dx, snap.dy)?.let { screenRectOf(it) },
                    color = theme.secondary,
                    fill = theme.secondary.copy(alpha = 0.12f),
                    tag = "canvas-move-preview",
                )
            }
            snap.guides.forEach { guide ->
                GuideLine(guide, ::screenLocalOf, theme.secondary)
            }
            snap.gaps.forEach { gap ->
                GapLabel(gap, ::screenLocalOf, density)
            }
        }
        (drag as? Drag.Marquee)?.let { marquee ->
            Outline(
                screenRect =
                    Rect(
                        left = minOf(marquee.start.x, marquee.current.x),
                        top = minOf(marquee.start.y, marquee.current.y),
                        right = maxOf(marquee.start.x, marquee.current.x),
                        bottom = maxOf(marquee.start.y, marquee.current.y),
                    ),
                color = theme.primary,
                fill = theme.primary.copy(alpha = 0.08f),
                tag = "canvas-marquee",
            )
        }
        (drag as? Drag.Resize)?.let { resizing ->
            val box: Rect? = resizing.frozenBox ?: bounds[resizing.node]
            val resized: Resize? = resizeOf(resizing)
            if (box != null && resized != null) {
                val perDp: Float = density.density
                val left: Float = box.left + resized.shiftX * perDp
                val top: Float = box.top + resized.shiftY * perDp
                Outline(
                    screenRect =
                        screenRectOf(
                            Rect(
                                left,
                                top,
                                left + resized.width * perDp,
                                top + resized.height * perDp,
                            ),
                        ),
                    color = theme.secondary,
                    fill = theme.secondary.copy(alpha = 0.12f),
                    tag = "canvas-resize-preview",
                )
            }
        }
        if (!running) {
            refusal?.let { message ->
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(
                            MaterialTheme.colorScheme.errorContainer,
                            RoundedCornerShape(8.dp),
                        ).padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("canvas-refusal"),
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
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
        if (!running) {
            selectedIds.forEach { id ->
                Outline(
                    screenRect = bounds[id]?.let { screenRectOf(it) },
                    color = theme.primary,
                    fill = theme.primary.copy(alpha = if (id == primary) 0.06f else 0.04f),
                    tag = "canvas-selection",
                )
            }
        }

        val selectedBox: Rect? =
            if (!running && selectedIds.size == 1) primary?.let { bounds[it] } else null
        if (primary != null && selectedBox != null && (drag == Drag.None || drag is Drag.Resize)) {
            Handle.entries.forEach { handle ->
                ResizeHandleGrip(
                    handle = handle,
                    box = selectedBox,
                    toScreen = ::screenLocalOf,
                    onStart = {
                        cancelMotion()
                        if (session.isLockedNode(primary)) {
                            refusal = "Locked nodes cannot be resized"
                            return@ResizeHandleGrip
                        }
                        drag =
                            Drag.Resize(
                                primary,
                                handle,
                                Offset.Zero,
                                frozenBox = bounds[primary],
                                frozenScale = viewport.scale,
                            )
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
                    onCancel = { drag = Drag.None },
                )
            }
        }
    }
}

/** The dp amount a preview reads off a carried value; absent or non-dp reads as zero. */
private fun PropertyValue?.previewDp(): Float = ((this as? PropertyValue.Const)?.value as? Value.Dp)?.v ?: 0f

/** One modifier entry replaced in place (same index) or appended when absent. */
private fun withModifierArgs(
    node: Node,
    type: ModifierType,
    args: Map<PropertyKey, PropertyValue>,
): Node {
    val at: Int = node.modifiers.indexOfFirst { it.type == type }
    val entry = ModifierEntry(type, args)
    val updated =
        if (at >= 0) {
            node.modifiers.toMutableList().also { it[at] = entry }
        } else {
            node.modifiers + entry
        }
    return node.copy(modifiers = updated)
}

/**
 * The document as the current drag preview draws it, or null when there is nothing to preview.
 *
 * This is a render-only derivation from the committed document: it writes nothing, enters no
 * undo history, and is discarded on cancel, so cancel leaves the committed document
 * byte-identical by construction. Each branch mirrors the session commit it previews —
 * [EditorSession.moveBy] for move, [EditorSession.resizeBy] for resize, and the engine's
 * [dev.rotalex.lutter.editing.policy.DropTarget] index semantics (insertion into the slot
 * after the node has left it) for reorder — so the drop commits exactly what was drawn.
 */
private fun previewDocument(
    document: UiDocument,
    drag: Drag,
    moveSnap: Snap?,
    resize: Resize?,
    density: Density,
): UiDocument? =
    when (drag) {
        is Drag.Move -> {
            if (moveSnap == null || (moveSnap.dx == 0f && moveSnap.dy == 0f)) {
                null
            } else {
                val dxDp: Float = with(density) { moveSnap.dx.toDp().value }
                val dyDp: Float = with(density) { moveSnap.dy.toDp().value }
                var nodes = document.nodes
                for (id in drag.ids) {
                    val node = nodes[id] ?: continue
                    val placed = node.modifiers.firstOrNull { it.type == Placement.offset }
                    val x: Float = placed?.args?.get(Placement.x).previewDp() + dxDp
                    val y: Float = placed?.args?.get(Placement.y).previewDp() + dyDp
                    nodes =
                        nodes.with(
                            withModifierArgs(
                                node,
                                Placement.offset,
                                mapOf(
                                    Placement.x to PropertyValue.Const(Value.Dp(x)),
                                    Placement.y to PropertyValue.Const(Value.Dp(y)),
                                ),
                            ),
                        )
                }
                if (nodes === document.nodes) null else document.copy(nodes = nodes)
            }
        }

        is Drag.Resize -> {
            val node = document.nodes[drag.node]
            if (resize == null || node == null) {
                null
            } else {
                var previewNode =
                    withModifierArgs(
                        node,
                        Placement.size,
                        mapOf(
                            Placement.width to PropertyValue.Const(Value.Dp(resize.width)),
                            Placement.height to PropertyValue.Const(Value.Dp(resize.height)),
                        ),
                    )
                if (resize.shiftX != 0f || resize.shiftY != 0f) {
                    val placed = node.modifiers.firstOrNull { it.type == Placement.offset }
                    previewNode =
                        withModifierArgs(
                            previewNode,
                            Placement.offset,
                            mapOf(
                                Placement.x to
                                    PropertyValue.Const(
                                        Value.Dp(placed?.args?.get(Placement.x).previewDp() + resize.shiftX),
                                    ),
                                Placement.y to
                                    PropertyValue.Const(
                                        Value.Dp(placed?.args?.get(Placement.y).previewDp() + resize.shiftY),
                                    ),
                            ),
                        )
                }
                document.copy(nodes = document.nodes.with(previewNode))
            }
        }

        is Drag.Reorder -> {
            val target = drag.target
            val node = document.nodes[drag.node]
            if (target == null || node == null) {
                null
            } else {
                val parentRef = DocumentIndex(document).parentOf(drag.node)
                if (parentRef == null) {
                    null
                } else {
                    var nodes = document.nodes
                    val fromParent = nodes[parentRef.parentId]
                    val toParent = nodes[target.parent]
                    if (fromParent == null || toParent == null) {
                        null
                    } else {
                        val remaining: List<NodeId> =
                            fromParent.slots[parentRef.slot].orEmpty().filter { it != drag.node }
                        val base: List<NodeId> =
                            if (
                                parentRef.parentId == target.parent && parentRef.slot == target.slot
                            ) {
                                remaining
                            } else {
                                toParent.slots[target.slot].orEmpty()
                            }
                        val inserted: List<NodeId> =
                            base
                                .toMutableList()
                                .also { it.add(target.index.coerceIn(0, it.size), drag.node) }
                        val newFrom =
                            fromParent.copy(
                                slots = fromParent.slots + (parentRef.slot to remaining),
                            )
                        nodes = nodes.with(newFrom)
                        val currentTo = nodes[target.parent] ?: toParent
                        val newTo =
                            currentTo.copy(slots = currentTo.slots + (target.slot to inserted))
                        nodes = nodes.with(newTo)
                        document.copy(nodes = nodes)
                    }
                }
            }
        }

        Drag.None, is Drag.Marquee -> {
            null
        }
    }

/** What a finger is doing on the canvas. A value, so a drag has no half-set fields. */
private sealed interface Drag {
    data object None : Drag

    /** A long-press drag, choosing the container the node will land in. */
    data class Reorder(
        val node: NodeId,
        val target: DropTarget?,
        val frozenBounds: Map<NodeId, Rect> = emptyMap(),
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
        val frozenBounds: Map<NodeId, Rect> = emptyMap(),
    ) : Drag

    /** A drag on one of the eight grips, in screen pixels until the release turns it into dp. */
    data class Resize(
        val node: NodeId,
        val handle: Handle,
        val delta: Offset,
        val frozenBox: Rect? = null,
        val frozenScale: Float = 1f,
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
    toBounds: (Offset) -> Offset,
    document: UiDocument,
    bounds: Map<NodeId, Rect>,
): Set<NodeId> {
    val from: Offset = toBounds(marquee.start)
    val to: Offset = toBounds(marquee.current)
    val area: Rect =
        Rect(
            left = minOf(from.x, to.x),
            top = minOf(from.y, to.y),
            right = maxOf(from.x, to.x),
            bottom = maxOf(from.y, to.y),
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
    toScreen: (Offset) -> Offset,
    onStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
) {
    val density: Density = LocalDensity.current
    val half: Float = with(density) { HANDLE_SIZE.toPx() } / 2f
    val anchor: Offset =
        toScreen(
            Offset(
                when {
                    handle.left -> box.left
                    handle.right -> box.right
                    else -> box.center.x
                },
                when {
                    handle.top -> box.top
                    handle.bottom -> box.bottom
                    else -> box.center.y
                },
            ),
        )
    val x: Float = anchor.x - half
    val y: Float = anchor.y - half
    Box(
        modifier =
            Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .size(HANDLE_SIZE)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.primary)
                .pointerInput(handle) {
                    detectDragGestures(
                        onDragStart = { onStart() },
                        onDrag = { change, amount ->
                            change.consume()
                            onDrag(amount)
                        },
                        onDragEnd = { onEnd() },
                        onDragCancel = { onCancel() },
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
    screenRect: Rect?,
    color: Color,
    fill: Color,
    tag: String,
) {
    if (screenRect == null) return
    val density: Density = LocalDensity.current
    Box(
        modifier =
            Modifier
                .offset { IntOffset(screenRect.left.roundToInt(), screenRect.top.roundToInt()) }
                .size(
                    width = with(density) { screenRect.width.toDp() },
                    height = with(density) { screenRect.height.toDp() },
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
    toScreen: (Offset) -> Offset,
    color: Color,
) {
    val from: Offset =
        toScreen(if (guide.vertical) Offset(guide.at, guide.from) else Offset(guide.from, guide.at))
    val to: Offset =
        toScreen(if (guide.vertical) Offset(guide.at, guide.to) else Offset(guide.to, guide.at))
    val length: Float = if (guide.vertical) to.y - from.y else to.x - from.x
    if (length <= 0f) return
    val density: Density = LocalDensity.current
    Box(
        modifier =
            Modifier
                .offset { IntOffset(from.x.roundToInt(), from.y.roundToInt()) }
                .then(if (guide.vertical) Modifier.width(1.dp) else Modifier.height(1.dp))
                .then(
                    if (guide.vertical) {
                        Modifier.height(with(density) { length.toDp() })
                    } else {
                        Modifier.width(with(density) { length.toDp() })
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
    toScreen: (Offset) -> Offset,
    density: Density,
) {
    val at: Offset =
        toScreen(if (gap.vertical) Offset(gap.at, gap.along) else Offset(gap.along, gap.at))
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
                    IntOffset(at.x.roundToInt() - 12, at.y.roundToInt() - 8)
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

/**
 * The exact slot a reorder drop will commit, drawn where it will land.
 *
 * A line across the target slot at the boundary the drop index names — before the child at that
 * index, or after the last child when the index is the end — in the frozen boxes the gesture
 * started from, so the line and the previewed document agree frame by frame. The committed
 * index rides the semantics (`insertion-index-N`) so a test can assert line and commit agree.
 */
@Composable
private fun InsertionLine(
    document: UiDocument,
    frozen: Map<NodeId, Rect>,
    node: NodeId,
    target: DropTarget,
    toScreen: (Offset) -> Offset,
    color: Color,
) {
    val parent: Node = document.nodes[target.parent] ?: return
    val parentBox: Rect = frozen[target.parent] ?: return
    val siblings: List<Rect> =
        parent.slots[target.slot]
            .orEmpty()
            .filter { it != node }
            .mapNotNull { frozen[it] }
    val horizontal: Boolean =
        parent.type.value == "core.Row" || parent.type.value == "core.FlowRow"
    val index: Int = target.index.coerceIn(0, siblings.size)
    val start: Offset
    val end: Offset
    if (horizontal) {
        val x: Float =
            when {
                siblings.isEmpty() -> parentBox.left
                index <= 0 -> siblings.first().left
                index >= siblings.size -> siblings.last().right
                else -> siblings[index].left
            }
        start = toScreen(Offset(x, parentBox.top))
        end = toScreen(Offset(x, parentBox.bottom))
    } else {
        val y: Float =
            when {
                siblings.isEmpty() -> parentBox.top
                index <= 0 -> siblings.first().top
                index >= siblings.size -> siblings.last().bottom
                else -> siblings[index].top
            }
        start = toScreen(Offset(parentBox.left, y))
        end = toScreen(Offset(parentBox.right, y))
    }
    val density: Density = LocalDensity.current
    // An empty slot's parent measures zero on both axes; the line still needs a visible length.
    val length: Float =
        maxOf(
            if (horizontal) end.y - start.y else end.x - start.x,
            with(density) { 48.dp.toPx() },
        )
    Box(
        modifier =
            Modifier
                .offset { IntOffset(start.x.roundToInt(), start.y.roundToInt()) }
                .size(
                    width = if (horizontal) 3.dp else with(density) { length.toDp() },
                    height = if (horizontal) with(density) { length.toDp() } else 3.dp,
                ).background(color)
                .semantics(mergeDescendants = true) { contentDescription = "insertion-index-$index" }
                .testTag("canvas-insertion-line"),
    )
}

/**
 * A canvas drop target computed against the hidden-filtered document, translated to the
 * index the same slot holds in the committed document.
 *
 * The canvas renders the hidden-filtered document, so its insertion index counts only
 * visible siblings; the planner counts every sibling including hidden ones. Translating by
 * sibling identity (not by offsets) keeps the drop landing where the line was drawn.
 */
private fun realIndexForVisible(
    real: UiDocument,
    hidden: Set<NodeId>,
    node: NodeId,
    visible: DropTarget,
): DropTarget {
    if (hidden.isEmpty()) return visible
    val parent: Node = real.nodes[visible.parent] ?: return visible
    val occupied: List<NodeId> =
        parent.slots[visible.slot].orEmpty().filter { it != node }
    val visibleSiblings: List<NodeId> = occupied.filter { it !in hidden }
    val index: Int =
        if (visible.index >= visibleSiblings.size) {
            occupied.size
        } else {
            occupied.indexOf(visibleSiblings[visible.index])
        }
    return visible.copy(index = index.coerceIn(0, occupied.size))
}

/**
 * The precise index a reorder drop commits for [point] over [base]'s slot.
 *
 * The engine's [DropTarget] index is append-only; the gesture refines it to the insertion
 * slot by sibling centres along the container's layout axis (horizontal for rows, vertical
 * otherwise), counting only siblings that remain after the dragged node leaves its slot —
 * the same post-removal indexing `planMoveNode` validates and commits. First and last
 * positions fall out of the count, as does an empty slot (index 0).
 */
private fun insertionTarget(
    document: UiDocument,
    frozen: Map<NodeId, Rect>,
    node: NodeId,
    base: DropTarget,
    point: Offset,
): DropTarget {
    val parent: Node = document.nodes[base.parent] ?: return base
    val siblings: List<NodeId> =
        parent.slots[base.slot].orEmpty().filter { it != node }
    val horizontal: Boolean =
        parent.type.value == "core.Row" || parent.type.value == "core.FlowRow"
    val along: Float = if (horizontal) point.x else point.y
    var index = 0
    for (sibling in siblings) {
        val box: Rect = frozen[sibling] ?: continue
        val centre: Float = if (horizontal) box.center.x else box.center.y
        if (along > centre) index++
    }
    return base.copy(index = index)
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
            if (hasVariantNote(row, newValue)) {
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
 * The document's pages as chips: tap one to activate it, tap the add chip for a new page.
 *
 * The active page is session state: selecting a chip activates it, and selecting a node on
 * another page from anywhere moves the active page with it. The row scrolls horizontally, so
 * many pages never overflow or shrink their targets; compact chips are 48dp tall, desktop
 * chips 36dp, with the same structure at both widths.
 */
@Composable
public fun PageBar(
    session: EditorSession,
    modifier: Modifier = Modifier,
    onLayersClick: (() -> Unit)? = null,
    compact: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    val documentState by session.controller.state.collectAsState()
    val document = documentState.document
    val activePageId: dev.rotalex.lutter.model.ids.PageId? by session.activePage.collectAsState()
    val target: Dp = if (compact) 48.dp else 36.dp
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .testTag("page-bar")
                .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (page in document.pages.values) {
                val isActive: Boolean = activePageId == page.id
                val isSelected: Boolean = isActive
                Surface(
                    onClick = { session.select(EditorSelection.Page(page.id)) },
                    shape = RoundedCornerShape(8.dp),
                    color =
                        if (isSelected) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                    modifier =
                        Modifier.heightIn(min = target).testTag("page:${page.id.value}").semantics {
                            selected = isSelected
                            contentDescription =
                                if (page.id == document.app.startPage) {
                                    "${page.name}, start page, ${page.route}"
                                } else {
                                    "${page.name}, ${page.route}"
                                }
                        },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = page.name,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                        if (page.id == document.app.startPage) {
                            Text(
                                text = "start",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 6.dp).testTag("page-start:${page.id.value}"),
                            )
                        }
                        Text(
                            text = page.route,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }
        }
        if (onLayersClick != null) {
            IconButton(
                onClick = onLayersClick,
                modifier = Modifier.size(if (compact) 48.dp else 40.dp).testTag("page-layers"),
            ) {
                Icon(Icons.Filled.Layers, contentDescription = "Layers")
            }
        }
        Surface(
            onClick = { addPageFromBar(session) },
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.heightIn(min = target).testTag("page-add"),
        ) {
            Text(
                text = "+ Page",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
        }
        trailing()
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
