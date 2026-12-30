package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import dev.rotalex.lutter.editing.policy.DropTarget
import dev.rotalex.lutter.editor.Autosave
import dev.rotalex.lutter.editor.CanvasBox
import dev.rotalex.lutter.editor.CommandRegistry
import dev.rotalex.lutter.editor.EditorClipboard
import dev.rotalex.lutter.editor.EditorCommandState
import dev.rotalex.lutter.editor.EditorPreview
import dev.rotalex.lutter.editor.EditorSelection
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.EditorTab
import dev.rotalex.lutter.editor.EditorTabs
import dev.rotalex.lutter.editor.EditorWindowClass
import dev.rotalex.lutter.editor.InspectorModel
import dev.rotalex.lutter.editor.PreviewConfiguration
import dev.rotalex.lutter.editor.PreviewState
import dev.rotalex.lutter.editor.SaveStatusBar
import dev.rotalex.lutter.editor.StructuralDialogKind
import dev.rotalex.lutter.editor.WorkspaceSaver
import dev.rotalex.lutter.editor.documentLabel
import dev.rotalex.lutter.editor.findings
import dev.rotalex.lutter.editor.settings.EditorSettings
import dev.rotalex.lutter.editor.settings.InMemorySettingsStore
import dev.rotalex.lutter.editor.settings.SettingsStore
import dev.rotalex.lutter.editor.ui.theme.LutterSpacing
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.runtime.PlatformHost
import dev.rotalex.lutter.runtime.ResourceProvider
import dev.rotalex.lutter.runtime.UiRuntime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * What the shell needs to keep the working copy on disk.
 *
 * The saver is the host's, because writing is the host's job (`:apps:editor` never owns a
 * directory); the shell only decides where the answer appears. A test that asserts the
 * arrangement passes `null` and gets the same frame without a file behind it.
 */
public class EditorShellSave(
    public val saver: WorkspaceSaver,
    public val location: String,
    public val notice: String?,
)

/**
 * The editor's frame, drawn by both hosts: the app bar, the primary navigation, and the
 * destination the back stack is showing.
 *
 * ### Where the app is, is a stack
 *
 * The frame owns one back stack of [NavKey]s and renders it with `NavDisplay`. Editor and Code
 * are the two destinations the navigation suite offers; Settings is *pushed* on top of whichever
 * one opened it, so leaving it is a pop, the platform's back gesture performs that pop, and a
 * configuration change restores the whole stack instead of the last flag that was set.
 *
 * The alternative — a boolean that means "the settings are showing" — is what this replaces: two
 * screens fit in a flag, a third turns it into a stack, and the stack is the thing that also
 * makes back mean something.
 *
 * ### Two arrangements, one frame
 *
 * Under [CompactWidth] a `NavigationBar` sits at the bottom, the canvas gets the whole window and
 * the palette and the inspector arrive as bottom sheets — the platform's own sheet, not a
 * hand-rolled overlay, which is what makes dismissal, back navigation and the drag handle work
 * without this file doing anything. At or above it a `NavigationRail` takes the
 * leading edge and the three panes sit side by side, the arrangement a desktop window has the
 * desk for.
 *
 * ### Why the shell and not the hosts
 *
 * The hosts used to repeat this: an `EditorScaffold` in the activity, a `Column` in the window,
 * the same tabs twice, and two different places that forgot the theme. One frame means one place
 * where the navigation, the save line and the selection's actions are decided, and a new host (a
 * tablet build, a browser) is a window around this composable.
 *
 * `Autosave` is started here for the same reason: a shell that showed the save line but left the
 * writing to its host would let a host luttert it, which is what the desktop window's close
 * handler already had to work around.
 *
 * ### Settings
 *
 * Reached from the app bar's "more options" menu, and drawn by [SettingsScreen] in the frame's
 * body with a back action in the bar. [settings] has an in-memory default so a test or a host
 * without a directory gets the same frame with the defaults and nothing to write.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun EditorShell(
    session: EditorSession,
    preview: EditorPreview,
    runtime: UiRuntime,
    save: EditorShellSave?,
    modifier: Modifier = Modifier,
    settings: SettingsStore = InMemorySettingsStore(),
    resources: (UiDocument) -> ResourceProvider = { ResourceProvider.Empty },
    platform: PlatformHost = PlatformHost.None,
    locale: String = "en",
    tabs: EditorTabs? = null,
    onOpenDocument: (() -> Unit)? = null,
    documentRecents: List<String> = emptyList(),
    onOpenLocation: ((String) -> Unit)? = null,
) {
    val activeTab: EditorTab? = tabs?.active?.collectAsState()?.value
    val session: EditorSession = activeTab?.session ?: session
    val preview: EditorPreview = activeTab?.preview ?: preview
    val save: EditorShellSave? =
        activeTab?.let { tab ->
            EditorShellSave(saver = tab.saver, location = tab.location, notice = tab.notice)
        } ?: save
    val preferences: EditorSettings by settings.settings.collectAsState()

    if (tabs != null) {
        val allTabs: List<EditorTab> by tabs.tabs.collectAsState()
        if (preferences.autosave) {
            for (tab in allTabs) Autosave(session = tab.session, saver = tab.saver)
        }
    } else if (save != null && preferences.autosave) {
        Autosave(session = session, saver = save.saver)
    }
    FollowPreview(preview)

    val selection: EditorSelection by session.selection.collectAsState()
    val history by session.controller.state.collectAsState()

    // The palette's query and collapsed headers live above both arrangements: the compact
    // sheet unmounts its pane on close, and the search a person typed is not theirs to lose.
    val paletteState: PalettePaneState = remember(session) { PalettePaneState() }

    // Preview configuration and run mode are session state too: they survive arrangement
    // changes and sheet openings, they never enter the document, and run mode's exact
    // pre-run selection is restored on exit.
    var previewConfig: PreviewConfiguration by remember(session) {
        mutableStateOf(PreviewConfiguration.DEFAULT.copy(locale = locale))
    }
    var running: Boolean by remember(session) { mutableStateOf(false) }
    var selectionBeforeRun: EditorSelection? by remember(session) { mutableStateOf(null) }
    var pageBeforeRun: dev.rotalex.lutter.model.ids.PageId? by remember(session) {
        mutableStateOf(null)
    }
    val onRunningChange: (Boolean) -> Unit = { next ->
        if (next && !running) {
            selectionBeforeRun = session.selection.value
            pageBeforeRun = session.activePage.value
        }
        running = next
        if (!next) {
            selectionBeforeRun?.let { saved ->
                session.select(saved)
                if (saved is EditorSelection.Page) session.activatePage(saved.id)
            }
            pageBeforeRun?.let { session.activatePage(it) }
            selectionBeforeRun = null
            pageBeforeRun = null
        }
    }

    val selected: InspectorModel? =
        remember(selection, history.document) { session.inspector() }

    var measured: Map<NodeId, CanvasBox> by remember(session) { mutableStateOf(emptyMap()) }
    val density: Float = LocalDensity.current.density

    val clipboard: EditorClipboard = rememberEditorClipboard()
    var findOpen: Boolean by remember { mutableStateOf(false) }
    var structuralRequest: Pair<StructuralDialogKind, NodeId?>? by remember { mutableStateOf(null) }
    val commandState: EditorCommandState =
        remember(session, measured, density, clipboard) {
            EditorCommandState(
                session,
                measured,
                pxToDp = 1f / density,
                clipboard = clipboard,
                onFind = { findOpen = true },
                onStructuralDialog = { kind ->
                    val primary: NodeId? =
                        when (val current = session.selection.value) {
                            is EditorSelection.Node -> current.id
                            is EditorSelection.Nodes -> current.primary
                            else -> null
                        }
                    if (primary != null || kind == StructuralDialogKind.Components) {
                        structuralRequest = kind to primary
                    }
                },
            )
        }

    var commandsOpen: Boolean by remember { mutableStateOf(false) }
    var recents: List<String> by remember { mutableStateOf(emptyList()) }

    val backStack = rememberNavBackStack(EditorSavedState, EditorRoute)
    val current: NavKey = backStack.last()

    var paletteOpen: Boolean by remember { mutableStateOf(false) }
    var inspectorOpen: Boolean by remember { mutableStateOf(false) }
    var treeOpen: Boolean by remember { mutableStateOf(false) }

    var column: RightColumn by remember { mutableStateOf(RightColumn.Inspector) }

    val onDiagnosticSelect: (Diagnostic) -> Unit = { diagnostic ->
        if (session.selectDiagnostic(diagnostic)) column = RightColumn.Inspector
    }

    var pinnedWindowClass: EditorWindowClass? by remember { mutableStateOf(null) }

    var sheetModel: InspectorModel? by remember { mutableStateOf(null) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    val paletteSheet =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val inspectorSheet =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val treeSheet =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val codeSheet =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val actionsSheet =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val statesSheet =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val diagnosticsSheet =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )

    LaunchedEffect(selected) {
        if (selected != null) {
            sheetModel = selected
        } else if (inspectorOpen) {
            focus.clearFocus()
            inspectorSheet.hide()
            inspectorOpen = false
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .onPreviewKeyEvent { event ->
                val opens =
                    event.key == Key.K && (event.isCtrlPressed || event.isMetaPressed)
                if (event.type == KeyEventType.KeyDown && opens) {
                    commandsOpen = true
                    true
                } else {
                    false
                }
            },
    ) {
        val windowClass: EditorWindowClass =
            pinnedWindowClass
                ?: EditorWindowClass.of(maxWidth.value.toInt())
        val compact: Boolean = windowClass == EditorWindowClass.Compact

        val paletteWidth: Dp = minOf(240.dp, maxWidth * 0.3f)
        val inspectorWidth: Dp = minOf(300.dp, maxWidth * 0.34f)

        LaunchedEffect(windowClass) {
            if (windowClass == EditorWindowClass.Expanded) {
                if (paletteOpen) {
                    paletteSheet.hide()
                    paletteOpen = false
                }
                if (inspectorOpen) {
                    inspectorSheet.hide()
                    inspectorOpen = false
                }
            }
        }
        val onEditor: Boolean = current == EditorRoute
        Row(Modifier.fillMaxSize()) {
            if (!compact) {
                PrimaryRail(current = current, onSelect = { backStack.switchTo(it) })
                VerticalDivider()
            }
            Scaffold(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    when (current) {
                        EditorRoute -> {
                            EditorTopBar(
                                title = session.document.meta.name,
                                subtitle = selectionCaption(selected),
                                canUndo = CommandRegistry.enabled(UNDO, commandState),
                                canRedo = CommandRegistry.enabled(REDO, commandState),
                                onUndo = { CommandRegistry.run(UNDO, commandState) },
                                onRedo = { CommandRegistry.run(REDO, commandState) },
                                onSave =
                                    if (save != null && !preferences.autosave) {
                                        saveNowAction(session = session, saver = save.saver, scope = scope)
                                    } else {
                                        null
                                    },
                                onSettings = { backStack.push(SettingsRoute) },
                                onCommands = { commandsOpen = true },
                                onCode = {
                                    column =
                                        if (column == RightColumn.Code) RightColumn.Inspector else RightColumn.Code
                                },
                                onActions = {
                                    column =
                                        if (column == RightColumn.Actions) {
                                            RightColumn.Inspector
                                        } else {
                                            RightColumn.Actions
                                        }
                                },
                                onStates = {
                                    column =
                                        if (column == RightColumn.States) {
                                            RightColumn.Inspector
                                        } else {
                                            RightColumn.States
                                        }
                                },
                                onDiagnostics = {
                                    column =
                                        if (column == RightColumn.Diagnostics) {
                                            RightColumn.Inspector
                                        } else {
                                            RightColumn.Diagnostics
                                        }
                                },
                                onOpenDocument = onOpenDocument,
                                documentRecents = documentRecents,
                                onOpenLocation = onOpenLocation,
                                findOpen = findOpen,
                                onToggleFind = { findOpen = !findOpen },
                                onFindSubmit = { query -> session.findNext(query) },
                                compact = compact,
                                windowClass = pinnedWindowClass,
                                onWindowClass = { pinnedWindowClass = it },
                                structural = structuralActions(commandState),
                            )
                        }

                        CodeRoute -> {
                            CodeTopBar(
                                documentName = session.document.meta.name,
                                onSettings = { backStack.push(SettingsRoute) },
                            )
                        }

                        else -> {
                            SettingsTopBar(onBack = { backStack.pop() })
                        }
                    }
                },
                bottomBar = {
                    Column {
                        if (compact && onEditor && selected != null) {
                            SelectionActions(
                                displayName = selected.displayName,
                                typeValue = selected.type.value,
                                onProperties = {
                                    sheetModel = selected
                                    inspectorOpen = true
                                },
                                onDuplicate = { CommandRegistry.run(DUPLICATE, commandState) },
                                onDelete = { CommandRegistry.run(DELETE, commandState) },
                            )
                        }
                        if (save != null) {
                            SaveStatusBar(
                                location = save.location,
                                state = save.saver.state,
                                notice = save.notice,
                            )
                        }

                        if (compact) {
                            PrimaryBar(current = current, onSelect = { backStack.switchTo(it) })
                        }
                    }
                },
                floatingActionButton = {
                    if (windowClass != EditorWindowClass.Expanded && onEditor) {
                        FloatingActionButton(
                            onClick = { paletteOpen = true },
                            modifier = Modifier.testTag("palette-open"),
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Add component")
                        }
                    }
                },
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    if (tabs != null) {
                        DocumentTabBar(tabs = tabs)
                    }
                    if (onEditor) {
                        PageBar(
                            session = session,
                            onLayersClick =
                                if (windowClass != EditorWindowClass.Expanded) {
                                    { treeOpen = true }
                                } else {
                                    null
                                },
                            compact = compact,
                        ) {
                            PreviewBar(
                                document = session.document,
                                hostLocale = locale,
                                config = previewConfig,
                                onConfigChange = { previewConfig = it },
                                running = running,
                                onRunningChange = onRunningChange,
                                compact = compact,
                            )
                        }
                    }
                    NavDisplay(
                        backStack = backStack,
                        onBack = { backStack.pop() },
                        modifier = Modifier.weight(1f),
                        entryProvider =
                            entryProvider {
                                entry<EditorRoute> {
                                    when (windowClass) {
                                        EditorWindowClass.Compact -> {
                                            CanvasArea(
                                                session = session,
                                                preview = preview,
                                                runtime = runtime,
                                                platform = platform,
                                                locale = locale,
                                                pinnedWindowClass = pinnedWindowClass,
                                                resources = resources,
                                                modifier = Modifier.fillMaxSize().testTag("canvas"),
                                                onMeasured = { measured = it },
                                                previewConfig = previewConfig,
                                                running = running,
                                                onExitRun = { onRunningChange(false) },
                                            )
                                        }

                                        EditorWindowClass.Medium -> {
                                            MediumEditor(
                                                session = session,
                                                preview = preview,
                                                runtime = runtime,
                                                platform = platform,
                                                locale = locale,
                                                pinnedWindowClass = pinnedWindowClass,
                                                resources = resources,
                                                selection = selection,
                                                selected = selected?.node,
                                                inspectorWidth = inspectorWidth,
                                                onMeasured = { measured = it },
                                                column = column,
                                                textScale = preferences.codeTextScale,
                                                onDiagnosticSelect = onDiagnosticSelect,
                                                commandState = commandState,
                                                previewConfig = previewConfig,
                                                running = running,
                                                onExitRun = { onRunningChange(false) },
                                            )
                                        }

                                        EditorWindowClass.Expanded -> {
                                            ExpandedEditor(
                                                session = session,
                                                preview = preview,
                                                runtime = runtime,
                                                platform = platform,
                                                locale = locale,
                                                pinnedWindowClass = pinnedWindowClass,
                                                resources = resources,
                                                selection = selection,
                                                selected = selected?.node,
                                                paletteWidth = paletteWidth,
                                                inspectorWidth = inspectorWidth,
                                                onMeasured = { measured = it },
                                                column = column,
                                                textScale = preferences.codeTextScale,
                                                onDiagnosticSelect = onDiagnosticSelect,
                                                measuredBoxes = measured,
                                                commandState = commandState,
                                                paletteState = paletteState,
                                                paletteRecents = preferences.paletteRecents,
                                                paletteFavorites = preferences.paletteFavorites,
                                                onPaletteRecentsChange = { next ->
                                                    scope.launch {
                                                        settings.update {
                                                            it.copy(paletteRecents = next)
                                                        }
                                                    }
                                                },
                                                onPaletteFavoritesChange = { next ->
                                                    scope.launch {
                                                        settings.update {
                                                            it.copy(paletteFavorites = next)
                                                        }
                                                    }
                                                },
                                                previewConfig = previewConfig,
                                                running = running,
                                                onExitRun = { onRunningChange(false) },
                                            )
                                        }
                                    }
                                }

                                entry<CodeRoute> {
                                    CodeScreen(
                                        session = session,
                                        preview = preview,
                                        textScale = preferences.codeTextScale,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }

                                entry<SettingsRoute> {
                                    SettingsScreen(
                                        settings = preferences,
                                        onChange = { next -> scope.launch { settings.update { next } } },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            },
                    )
                }
            }
        }

        if (paletteOpen) {
            ModalBottomSheet(
                onDismissRequest = { dismiss(paletteSheet, scope) { paletteOpen = false } },
                sheetState = paletteSheet,
                dragHandle = null,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    SheetTitle(
                        title = "Add component",
                        hint = "Tap one to add it to what is selected.",
                    )
                    PalettePane(
                        sections = session.palette(),
                        onInsert = { entry ->

                            val target =
                                session.dropTargets(entry.type).firstOrNull()
                            if (target != null) session.insert(entry.type, target)
                            scope
                                .launch { paletteSheet.hide() }
                                .invokeOnCompletion { paletteOpen = false }
                        },
                        modifier = Modifier.fillMaxWidth().height(360.dp).testTag("palette"),
                        state = paletteState,
                        recents = preferences.paletteRecents,
                        favorites = preferences.paletteFavorites,
                        onRecentsChange = { next ->
                            scope.launch { settings.update { it.copy(paletteRecents = next) } }
                        },
                        onFavoritesChange = { next ->
                            scope.launch { settings.update { it.copy(paletteFavorites = next) } }
                        },
                        onEscape = { dismiss(paletteSheet, scope) { paletteOpen = false } },
                        compact = true,
                        autofocusSearch = true,
                        previewContent = { entry ->
                            PaletteEntryPreview(
                                session = session,
                                runtime = runtime,
                                resources = resources,
                                platform = platform,
                                locale = locale,
                                entry = entry,
                            )
                        },
                    )
                }
            }
        }

        val inspector: InspectorModel? = sheetModel
        if (inspectorOpen && inspector != null) {
            ModalBottomSheet(
                onDismissRequest = { dismiss(inspectorSheet, scope) { inspectorOpen = false } },
                sheetState = inspectorSheet,
                dragHandle = null,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    SheetTitle(title = inspector.displayName, hint = inspector.type.value)
                    StructureSection(actions = structuralActions(commandState))
                    InspectorPane(
                        session = session,
                        selection = selection,
                        modifier =
                            Modifier.fillMaxWidth().heightIn(max = 400.dp).testTag("inspector"),
                    )
                }
            }
        }

        if (treeOpen) {
            val treePreviewState by preview.state.collectAsState()
            ModalBottomSheet(
                onDismissRequest = { dismiss(treeSheet, scope) { treeOpen = false } },
                sheetState = treeSheet,
                dragHandle = null,
            ) {
                Column(Modifier.fillMaxWidth()) {
                    SheetTitle(
                        title = "Layers",
                        hint = "Every node on this page.",
                    )
                    TreePane(
                        session = session,
                        diagnostics = treePreviewState.findings(),
                        modifier =
                            Modifier.fillMaxWidth().heightIn(max = 460.dp).testTag("tree-sheet"),
                    )
                }
            }
        }

        if (column == RightColumn.Actions && compact) {
            ModalBottomSheet(
                onDismissRequest =
                    { dismiss(actionsSheet, scope) { column = RightColumn.Inspector } },
                sheetState = actionsSheet,
                dragHandle = null,
            ) {
                ActionPane(
                    session = session,
                    preview = preview,
                    selected = selected?.node,
                    modifier =
                        Modifier.fillMaxWidth().heightIn(max = 460.dp).testTag("actions-pane"),
                )
            }
        }

        if (column == RightColumn.States && compact) {
            ModalBottomSheet(
                onDismissRequest =
                    { dismiss(statesSheet, scope) { column = RightColumn.Inspector } },
                sheetState = statesSheet,
                dragHandle = null,
            ) {
                StatePane(
                    session = session,
                    selected = selected?.node,
                    modifier =
                        Modifier.fillMaxWidth().heightIn(max = 460.dp).testTag("states-pane"),
                )
            }
        }

        if (column == RightColumn.Diagnostics && compact) {
            val previewState by preview.state.collectAsState()
            ModalBottomSheet(
                onDismissRequest =
                    { dismiss(diagnosticsSheet, scope) { column = RightColumn.Inspector } },
                sheetState = diagnosticsSheet,
                dragHandle = null,
            ) {
                DiagnosticsPane(
                    diagnostics = previewState.findings(),
                    onSelect = onDiagnosticSelect,
                    modifier =
                        Modifier.fillMaxWidth().heightIn(max = 460.dp).testTag("diagnostics-pane"),
                )
            }
        }

        if (column == RightColumn.Code && compact) {
            ModalBottomSheet(
                onDismissRequest = { dismiss(codeSheet, scope) { column = RightColumn.Inspector } },
                sheetState = codeSheet,
                dragHandle = null,
            ) {
                CodePane(
                    session = session,
                    preview = preview,
                    selected = selected?.node,
                    textScale = preferences.codeTextScale,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    compact = true,
                    clipboard = clipboard,
                )
            }
        }

        if (commandsOpen) {
            CommandPalette(
                state = commandState,
                recents = recents,
                onRun = { command ->
                    if (command.run(commandState)) {
                        recents =
                            (listOf(command.id) + recents.filterNot { it == command.id })
                                .take(5)
                    }
                    commandsOpen = false
                },
                onDismiss = { commandsOpen = false },
            )
        }

        structuralRequest?.let { (kind, node) ->
            StructuralDialogHost(
                session = session,
                kind = kind,
                node = node,
                onDismiss = { structuralRequest = null },
                compact = compact,
            )
        }
    }
}

/**
 * Dismisses [sheet] and then removes its host, in that order — or leaves both alone.
 *
 * `onDismissRequest` fires when the scrim is tapped, when the sheet is swiped away and when the
 * back gesture arrives, and Material's contract for it is that the *caller* hides the sheet. The
 * flag that composes the sheet belongs to the caller too, which is the trap: setting that flag
 * directly removes a `ModalBottomSheet` mid-animation, with its scrim, its dialog state and a
 * focused field still settling — the same teardown that closed the app when a tap on the page's
 * margin cleared the selection. The scrim covers the canvas, so "tapping the empty space" while
 * a sheet is open is exactly this path.
 *
 * The removal is conditional on the hide having finished: a dismissal that was cancelled — the
 * sheet shown again, the window going away — is not a dismissal, and removing the host then would
 * take a sheet that is still on screen out of the composition.
 */
@OptIn(ExperimentalMaterial3Api::class)
private fun dismiss(
    sheet: SheetState,
    scope: CoroutineScope,
    onHidden: () -> Unit,
) {
    scope.launch { sheet.hide() }.invokeOnCompletion { cause ->
        if (removesHostAfter(cause, sheet.isVisible)) onHidden()
    }
}

/**
 * Whether a dismissal that finished with [cause] leaves the sheet off screen.
 *
 * Two facts, both required: the hide ran to the end ([cause] is null — a cancelled animation is
 * not a dismissal) and the sheet is no longer visible. Either alone would remove a
 * `ModalBottomSheet` that is still on screen, which is the teardown this rule exists to prevent.
 */
internal fun removesHostAfter(
    cause: Throwable?,
    visible: Boolean,
): Boolean = cause == null && !visible

/**
 * The open documents, one chip each, above the panes.
 *
 * A chip is the document's file name (the status line's own spelling, [documentLabel]) and
 * a close cross when more than one document is open — the last tab cannot close, because
 * the workspace model always has exactly one answer to "where does this save" (see
 * [EditorTabs.close]). The active chip carries the secondary container, the same filled
 * treatment the mockups draw for a selected tab.
 */
@Composable
private fun DocumentTabBar(tabs: EditorTabs) {
    val all: List<EditorTab> by tabs.tabs.collectAsState()
    val active: EditorTab by tabs.active.collectAsState()
    Row(
        modifier =
            Modifier.fillMaxWidth().testTag("editor-tabs").padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (tab in all) {
            val selected: Boolean = tab.location == active.location
            Surface(
                onClick = { tabs.activate(tab.location) },
                shape = RoundedCornerShape(8.dp),
                color =
                    if (selected) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                modifier = Modifier.testTag("tab:${tab.location}"),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = documentLabel(tab.location),
                        modifier =
                            Modifier.padding(
                                start = 10.dp,
                                end = if (all.size > 1) 2.dp else 10.dp,
                                top = 6.dp,
                                bottom = 6.dp,
                            ),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                    if (all.size > 1) {
                        IconButton(onClick = { tabs.close(tab.location) }, modifier = Modifier.size(28.dp)) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Close ${documentLabel(tab.location)}",
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The leading-edge navigation a window with a desk under it shows. */
@Composable
private fun PrimaryRail(
    current: NavKey,
    onSelect: (NavKey) -> Unit,
) {
    NavigationRail(modifier = Modifier.fillMaxHeight()) {
        Spacer(Modifier.height(LutterSpacing.sm))
        PrimaryRoutes.forEach { route ->
            NavigationRailItem(
                selected = current == route,
                onClick = { onSelect(route) },
                icon = { Icon(iconOf(route), contentDescription = null) },
                label = { Text(labelOf(route)) },
                modifier = Modifier.testTag(navigationTag(route)),
            )
        }
    }
}

/** The bottom-edge navigation a phone shows. */
@Composable
private fun PrimaryBar(
    current: NavKey,
    onSelect: (NavKey) -> Unit,
) {
    NavigationBar {
        PrimaryRoutes.forEach { route ->
            NavigationBarItem(
                selected = current == route,
                onClick = { onSelect(route) },
                icon = { Icon(iconOf(route), contentDescription = null) },
                label = { Text(labelOf(route)) },
                modifier = Modifier.testTag(navigationTag(route)),
            )
        }
    }
}

/** What a host's test looks for when it taps a destination in either arrangement. */
private fun navigationTag(route: NavKey): String = "nav:${labelOf(route).lowercase()}"

/** The glyph a destination is listed with. */
private fun iconOf(route: NavKey): ImageVector =
    when (route) {
        CodeRoute -> Icons.Filled.Code
        else -> Icons.Filled.Dashboard
    }

/**
 * The deferred write, as the action the bar offers when autosave is off.
 *
 * The same call `Autosave` makes, because it is the same write: one document, one location, no
 * second path to keep correct.
 */
private fun saveNowAction(
    session: EditorSession,
    saver: WorkspaceSaver,
    scope: CoroutineScope,
): () -> Unit =
    {
        val document = session.document
        val where = session.selection.value
        scope.launch { saver.save(document, where) }
    }

/** Which pane owns the right edge: the properties, the Kotlin, the actions, or the state. */
private enum class RightColumn { Inspector, Code, Actions, States, Diagnostics }

/** The editor's bar: what is open, the history, the deferred write and the menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorTopBar(
    title: String,
    subtitle: String,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: (() -> Unit)?,
    onSettings: () -> Unit,
    onCommands: () -> Unit,
    onCode: () -> Unit,
    onActions: () -> Unit,
    onStates: () -> Unit,
    onDiagnostics: () -> Unit,
    compact: Boolean,
    windowClass: EditorWindowClass?,
    onWindowClass: (EditorWindowClass?) -> Unit,
    onOpenDocument: (() -> Unit)? = null,
    documentRecents: List<String> = emptyList(),
    onOpenLocation: ((String) -> Unit)? = null,
    findOpen: Boolean = false,
    onToggleFind: () -> Unit = {},
    onFindSubmit: (String) -> Unit = {},
    structural: List<StructuralMenuAction> = emptyList(),
) {
    TopAppBar(
        windowInsets = WindowInsets(0, 0, 0, 0),
        title = {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = {
            IconButton(onClick = onUndo, enabled = canUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
            }
            IconButton(onClick = onRedo, enabled = canRedo) {
                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
            }

            if (!compact) {
                IconButton(onClick = onCode, modifier = Modifier.testTag("code-toggle")) {
                    Icon(Icons.Filled.Code, contentDescription = "Code")
                }
                IconButton(onClick = onActions, modifier = Modifier.testTag("actions-toggle")) {
                    Icon(Icons.Filled.Edit, contentDescription = "Actions")
                }
                IconButton(onClick = onStates, modifier = Modifier.testTag("states-toggle")) {
                    Icon(Icons.Filled.DataObject, contentDescription = "State")
                }
            }

            if (!compact) {
                IconButton(onClick = onDiagnostics, modifier = Modifier.testTag("diagnostics-toggle")) {
                    Icon(Icons.Filled.Warning, contentDescription = "Diagnostics")
                }
            }

            if (findOpen) {
                var findText by remember { mutableStateOf("") }
                val focus = remember { FocusRequester() }
                LaunchedEffect(findOpen) { runCatching { focus.requestFocus() } }
                OutlinedTextField(
                    value = findText,
                    onValueChange = { findText = it },
                    singleLine = true,
                    placeholder = { Text("Find") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onFindSubmit(findText) }),
                    modifier = Modifier.width(180.dp).focusRequester(focus).testTag("find-field"),
                )
                IconButton(onClick = onToggleFind, modifier = Modifier.testTag("find-close")) {
                    Icon(Icons.Filled.Close, contentDescription = "Close find")
                }
            } else if (!compact) {
                IconButton(onClick = onToggleFind, modifier = Modifier.testTag("find-open")) {
                    Icon(Icons.Filled.FindInPage, contentDescription = "Find in document")
                }
            }
            if (onOpenDocument != null && onOpenLocation != null) {
                OpenDocumentMenu(
                    recents = documentRecents,
                    onOpenPicker = onOpenDocument,
                    onOpenLocation = onOpenLocation,
                )
            }
            IconButton(onClick = onCommands, modifier = Modifier.testTag("commands-open")) {
                Icon(Icons.Filled.Search, contentDescription = "Commands")
            }
            if (onSave != null) {
                IconButton(onClick = onSave, modifier = Modifier.testTag("save-now")) {
                    Icon(Icons.Filled.Save, contentDescription = "Save now")
                }
            }
            MoreOptions(
                onSettings = onSettings,
                windowClass = windowClass,
                onWindowClass = onWindowClass,
                onDiagnostics = if (compact) onDiagnostics else null,
                onCode = if (compact) onCode else null,
                onActions = if (compact) onActions else null,
                onStates = if (compact) onStates else null,
                structural = structural,
            )
        },
    )
}

/** The code screen's bar: the same menu, without an editor's actions to act on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CodeTopBar(
    documentName: String,
    onSettings: () -> Unit,
) {
    TopAppBar(
        windowInsets = WindowInsets(0, 0, 0, 0),
        title = {
            Column {
                Text(
                    text = "Code",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = documentName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        actions = { MoreOptions(onSettings = onSettings, showWindowClass = false) },
    )
}

/** The settings bar: a way back, and the name of what is open. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsTopBar(onBack: () -> Unit) {
    TopAppBar(
        windowInsets = WindowInsets(0, 0, 0, 0),
        navigationIcon = {
            IconButton(onClick = onBack, modifier = Modifier.testTag("settings-back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        },
        title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
    )
}

/**
 * The app bar's overflow: one item today, and the place the next one goes.
 *
 * Settings is not a tab because it is not somewhere the editor is — it is something the frame
 * opens over it, and a bar that listed it beside the two screens would say otherwise.
 */
@Composable
private fun MoreOptions(
    onSettings: () -> Unit,
    windowClass: EditorWindowClass? = null,
    onWindowClass: (EditorWindowClass?) -> Unit = {},
    showWindowClass: Boolean = true,
    onDiagnostics: (() -> Unit)? = null,
    onCode: (() -> Unit)? = null,
    onActions: (() -> Unit)? = null,
    onStates: (() -> Unit)? = null,
    structural: List<StructuralMenuAction> = emptyList(),
) {
    var open: Boolean by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { open = true },
            modifier = Modifier.testTag("more-options"),
        ) {
            Icon(Icons.Filled.MoreVert, contentDescription = "More options")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onCode != null) {
                DropdownMenuItem(
                    text = { Text("Code") },
                    leadingIcon = { Icon(Icons.Filled.Code, contentDescription = null) },
                    onClick = {
                        open = false
                        onCode()
                    },
                    modifier = Modifier.testTag("code-menu-item"),
                )
            }
            if (onActions != null) {
                DropdownMenuItem(
                    text = { Text("Actions") },
                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                    onClick = {
                        open = false
                        onActions()
                    },
                    modifier = Modifier.testTag("actions-menu-item"),
                )
            }
            if (onStates != null) {
                DropdownMenuItem(
                    text = { Text("State") },
                    leadingIcon = { Icon(Icons.Filled.DataObject, contentDescription = null) },
                    onClick = {
                        open = false
                        onStates()
                    },
                    modifier = Modifier.testTag("state-menu-item"),
                )
            }
            if (showWindowClass) {
                WindowClassItem(
                    label = "Window class: automatic",
                    selected = windowClass == null,
                    tag = "window-class-auto",
                ) {
                    open = false
                    onWindowClass(null)
                }
                EditorWindowClass.entries.forEach { candidate ->
                    WindowClassItem(
                        label = "Window class: ${candidate.name.lowercase()}",
                        selected = windowClass == candidate,
                        tag = "window-class-${candidate.name.lowercase()}",
                    ) {
                        open = false
                        onWindowClass(candidate)
                    }
                }
                HorizontalDivider()
            }
            if (onDiagnostics != null) {
                DropdownMenuItem(
                    text = { Text("Diagnostics") },
                    leadingIcon = { Icon(Icons.Filled.Warning, contentDescription = null) },
                    onClick = {
                        open = false
                        onDiagnostics()
                    },
                    modifier = Modifier.testTag("diagnostics-menu-item"),
                )
            }
            DropdownMenuItem(
                text = { Text("Settings") },
                leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                onClick = {
                    open = false
                    onSettings()
                },
                modifier = Modifier.testTag("settings-menu-item"),
            )
            structural.forEach { action ->
                DropdownMenuItem(
                    leadingIcon = { Icon(action.icon, contentDescription = null) },
                    text = {
                        Column {
                            Text(action.label)
                            if (!action.enabled) {
                                Text(
                                    text = action.reason,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    enabled = action.enabled,
                    onClick = {
                        open = false
                        action.run()
                    },
                    modifier = Modifier.testTag(action.tag),
                )
            }
        }
    }
}

/** The three panes side by side: what a window with a desk under it shows. */
@Composable
private fun ExpandedEditor(
    session: EditorSession,
    preview: EditorPreview,
    runtime: UiRuntime,
    platform: PlatformHost,
    locale: String,
    pinnedWindowClass: EditorWindowClass?,
    selection: EditorSelection,
    selected: NodeId?,
    paletteWidth: Dp,
    inspectorWidth: Dp,
    onMeasured: (Map<NodeId, CanvasBox>) -> Unit,
    resources: (UiDocument) -> ResourceProvider,
    column: RightColumn,
    textScale: Float,
    onDiagnosticSelect: (Diagnostic) -> Unit,
    measuredBoxes: Map<NodeId, CanvasBox>,
    commandState: EditorCommandState,
    paletteState: PalettePaneState,
    paletteRecents: List<String>,
    paletteFavorites: List<String>,
    onPaletteRecentsChange: (List<String>) -> Unit,
    onPaletteFavoritesChange: (List<String>) -> Unit,
    previewConfig: PreviewConfiguration,
    running: Boolean,
    onExitRun: () -> Unit,
) {
    var canvasOrigin: Offset by remember { mutableStateOf(Offset.Zero) }
    val previewState by preview.state.collectAsState()
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(paletteWidth).fillMaxHeight()) {
            PalettePane(
                sections = session.palette(),
                onInsert = { entry ->
                    val target = session.dropTargets(entry.type).firstOrNull()
                    if (target != null) session.insert(entry.type, target)
                },
                onDrop = { entry, point ->

                    val local: Offset = point - canvasOrigin
                    val hit: NodeId? =
                        measuredBoxes.entries
                            .filter { (_, box) -> local.x in box.left..box.right && local.y in box.top..box.bottom }
                            .minByOrNull { (_, box) -> box.width * box.height }
                            ?.key
                    val targets: List<DropTarget> = session.dropTargets(entry.type)
                    val target: DropTarget? =
                        targets.firstOrNull { it.parent == hit } ?: targets.firstOrNull()
                    if (target != null) session.insert(entry.type, target)
                },
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("palette"),
                state = paletteState,
                recents = paletteRecents,
                favorites = paletteFavorites,
                onRecentsChange = onPaletteRecentsChange,
                onFavoritesChange = onPaletteFavoritesChange,
                previewContent = { entry ->
                    PaletteEntryPreview(
                        session = session,
                        runtime = runtime,
                        resources = resources,
                        platform = platform,
                        locale = locale,
                        entry = entry,
                    )
                },
            )
            HorizontalDivider()
            TreePane(
                session = session,
                diagnostics = previewState.findings(),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
        VerticalDivider()
        CanvasArea(
            session = session,
            preview = preview,
            runtime = runtime,
            platform = platform,
            locale = locale,
            pinnedWindowClass = pinnedWindowClass,
            resources = resources,
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onGloballyPositioned { canvasOrigin = it.positionInRoot() }
                    .testTag("canvas"),
            onMeasured = onMeasured,
            previewConfig = previewConfig,
            running = running,
            onExitRun = onExitRun,
        )
        VerticalDivider()

        RightPane(
            column = column,
            session = session,
            preview = preview,
            selection = selection,
            selected = selected,
            textScale = textScale,
            onDiagnosticSelect = onDiagnosticSelect,
            commandState = commandState,
            modifier = Modifier.width(inspectorWidth).fillMaxHeight(),
        )
    }
}

/** The right column's five answers, drawn the same in both arrangements that have a column. */
@Composable
private fun RightPane(
    column: RightColumn,
    session: EditorSession,
    preview: EditorPreview,
    selection: EditorSelection,
    selected: NodeId?,
    textScale: Float,
    onDiagnosticSelect: (Diagnostic) -> Unit,
    commandState: EditorCommandState,
    modifier: Modifier = Modifier,
) {
    when (column) {
        RightColumn.Code -> {
            CodePane(
                session = session,
                preview = preview,
                selected = selected,
                textScale = textScale,
                modifier = modifier.testTag("code-pane-column"),
                clipboard = rememberEditorClipboard(),
            )
        }

        RightColumn.Actions -> {
            ActionPane(
                session = session,
                preview = preview,
                selected = selected,
                modifier = modifier.testTag("actions-pane-column"),
            )
        }

        RightColumn.States -> {
            StatePane(
                session = session,
                selected = selected,
                modifier = modifier.testTag("states-pane-column"),
            )
        }

        RightColumn.Diagnostics -> {
            val previewState: PreviewState by preview.state.collectAsState()
            DiagnosticsPane(
                diagnostics = previewState.findings(),
                onSelect = onDiagnosticSelect,
                modifier = modifier.testTag("diagnostics-pane-column"),
            )
        }

        RightColumn.Inspector -> {
            Column(modifier) {
                StructureSection(actions = structuralActions(commandState))
                InspectorPane(
                    session = session,
                    selection = selection,
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag("inspector"),
                )
            }
        }
    }
}

/**
 * The canvas and the inspector, with the palette over them.
 *
 * This is the arrangement a small tablet window wants: the node being edited stays visible beside
 * its properties — which is the whole reason to inspect anything — while the palette, used once at
 * a time and then dismissed, keeps arriving as a sheet.
 */
@Composable
private fun MediumEditor(
    session: EditorSession,
    preview: EditorPreview,
    runtime: UiRuntime,
    platform: PlatformHost,
    locale: String,
    pinnedWindowClass: EditorWindowClass?,
    selection: EditorSelection,
    selected: NodeId?,
    inspectorWidth: Dp,
    onMeasured: (Map<NodeId, CanvasBox>) -> Unit,
    resources: (UiDocument) -> ResourceProvider,
    column: RightColumn,
    textScale: Float,
    onDiagnosticSelect: (Diagnostic) -> Unit,
    commandState: EditorCommandState,
    previewConfig: PreviewConfiguration,
    running: Boolean,
    onExitRun: () -> Unit,
) {
    Row(Modifier.fillMaxSize()) {
        CanvasArea(
            session = session,
            preview = preview,
            runtime = runtime,
            platform = platform,
            locale = locale,
            pinnedWindowClass = pinnedWindowClass,
            resources = resources,
            modifier = Modifier.weight(1f).fillMaxHeight().testTag("canvas"),
            onMeasured = onMeasured,
            previewConfig = previewConfig,
            running = running,
            onExitRun = onExitRun,
        )
        VerticalDivider()
        RightPane(
            column = column,
            session = session,
            preview = preview,
            selection = selection,
            selected = selected,
            textScale = textScale,
            onDiagnosticSelect = onDiagnosticSelect,
            commandState = commandState,
            modifier = Modifier.width(inspectorWidth).fillMaxHeight(),
        )
    }
}

/**
 * `CanvasPane` with the resolved state read here rather than by the frame.
 *
 * A preview state changes on every keystroke in the inspector; collecting it in the shell
 * would recompose the app bar and the navigation for a change only the canvas can see.
 */
@Composable
private fun CanvasArea(
    session: EditorSession,
    preview: EditorPreview,
    runtime: UiRuntime,
    modifier: Modifier = Modifier,
    onMeasured: (Map<NodeId, CanvasBox>) -> Unit = {},
    resources: (UiDocument) -> ResourceProvider = { ResourceProvider.Empty },
    pinnedWindowClass: EditorWindowClass? = null,
    platform: PlatformHost = PlatformHost.None,
    locale: String = "en",
    previewConfig: PreviewConfiguration = PreviewConfiguration.DEFAULT,
    running: Boolean = false,
    onExitRun: () -> Unit = {},
) {
    val rendered: PreviewState by preview.state.collectAsState()
    CanvasPane(
        session = session,
        runtime = runtime,
        state = rendered,
        modifier = modifier,
        onMeasured = onMeasured,
        resources = resources,
        pinnedWindowClass = pinnedWindowClass,
        platform = platform,
        locale = locale,
        previewConfig = previewConfig,
        running = running,
        onExitRun = onExitRun,
    )
}

/**
 * The compact dock for a selection: who is selected, and how to reach its editing.
 *
 * One line, three icon buttons. The edit button opens the inspector sheet, where the
 * Structure section lives — structural acts deliberately do not dock here: seven labelled
 * actions at 390dp pushed the save bar and the primary nav down and read as one flat row
 * where destructive Delete weighed the same as Wrap. Duplicate and Delete stay because
 * they are the two acts a phone reaches for mid-gesture; Delete sits last, separated by
 * the identity column, in the error colour.
 */
@Composable
private fun SelectionActions(
    displayName: String,
    typeValue: String,
    onProperties: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = LutterSpacing.xs)
                    .testTag("selection-actions"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onProperties, modifier = Modifier.testTag("selection-actions-edit")) {
                Icon(Icons.Filled.Edit, contentDescription = "Edit selection")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = typeValue,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onDuplicate, modifier = Modifier.testTag("selection-actions-duplicate")) {
                Icon(Icons.Filled.Add, contentDescription = "Duplicate")
            }
            IconButton(onClick = onDelete, modifier = Modifier.testTag("selection-actions-delete")) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Delete",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/**
 * The structural operations as full-width rows at the top of the inspector surface.
 *
 * One row per registry action: icon, label and its shortcut hint, and — when the action
 * cannot run against this selection — the registry's own sentence under the label, as
 * visible supporting text a phone user reads without guessing. A disabled row is greyed
 * *and* carries that sentence, so state never travels by colour alone. The same
 * [StructuralMenuAction] list feeds the overflow menu, so the two surfaces agree.
 */
@Composable
private fun StructureSection(actions: List<StructuralMenuAction>) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = LutterSpacing.sm, vertical = LutterSpacing.xs)
                .testTag("structure-section"),
    ) {
        Text(
            text = "Structure",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(bottom = LutterSpacing.xs),
        )
        for (action in actions) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(enabled = action.enabled, onClick = action.run)
                        .testTag(action.sectionTag),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    action.icon,
                    contentDescription = null,
                    tint =
                        if (action.enabled) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        },
                )
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(start = LutterSpacing.sm, top = 6.dp, bottom = 6.dp),
                ) {
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color =
                            if (action.enabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                            },
                    )
                    if (!action.enabled) {
                        Text(
                            text = action.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag(action.reasonTag),
                        )
                    }
                    if (action.shortcut.isNotEmpty()) {
                        Text(
                            text = action.shortcut,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

/**
 * One structural operation as the overflow menu and the Structure section list it: its
 * title, icon and shortcut hint, whether it can run against the current selection, and why
 * not when it cannot — the registry's own answers, read once by the shell that owns the
 * command state. Both surfaces render this one list, so the menu and the section cannot
 * disagree about what is possible.
 */
private data class StructuralMenuAction(
    val id: String,
    val label: String,
    val tag: String,
    val icon: ImageVector,
    val shortcut: String,
    val enabled: Boolean,
    val reason: String,
    val run: () -> Unit,
) {
    /** How the Structure section tags this row. */
    val sectionTag: String
        get() =
            when (id) {
                WRAP -> "structure-wrap"
                UNWRAP -> "structure-unwrap"
                RENAME -> "structure-rename"
                else -> "structure-extractComponent"
            }

    /** How the Structure section tags this action's refusal line. */
    val reasonTag: String
        get() =
            when (id) {
                WRAP -> "structure-reason-wrap"
                UNWRAP -> "structure-reason-unwrap"
                RENAME -> "structure-reason-rename"
                else -> "structure-reason-extractComponent"
            }
}

/** The four structural operations against [state], in palette order. */
private fun structuralActions(state: EditorCommandState): List<StructuralMenuAction> =
    listOf(
        structuralAction(WRAP, "Wrap node…", "structural-menu-wrap", Icons.Filled.Dashboard, state),
        structuralAction(UNWRAP, "Unwrap node", "structural-menu-unwrap", Icons.AutoMirrored.Filled.Undo, state),
        structuralAction(RENAME, "Rename node…", "structural-menu-rename", Icons.Filled.Edit, state),
        structuralAction(EXTRACT, "Extract component…", "structural-menu-extract", Icons.Filled.DataObject, state),
    )

/** [id]'s menu and section face: enabled, reason and shortcut from the registry, run through it. */
private fun structuralAction(
    id: String,
    label: String,
    tag: String,
    icon: ImageVector,
    state: EditorCommandState,
): StructuralMenuAction =
    StructuralMenuAction(
        id = id,
        label = label,
        tag = tag,
        icon = icon,
        shortcut =
            CommandRegistry
                .byId(id)
                ?.shortcuts
                ?.firstOrNull()
                ?.label ?: "",
        enabled = CommandRegistry.enabled(id, state),
        reason = CommandRegistry.byId(id)?.reason(state) ?: "",
        run = { CommandRegistry.run(id, state) },
    )

/** A sheet's heading: what this sheet is, and the one line that says what to do in it. */
@Composable
private fun SheetTitle(
    title: String,
    hint: String,
) {
    Column(Modifier.fillMaxWidth().padding(LutterSpacing.lg)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = hint,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One row of the window-class switch: the class it pins, and whether it is the pinned one. */
@Composable
private fun WindowClassItem(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        onClick = onClick,
        modifier = Modifier.testTag(tag),
        leadingIcon = {
            if (selected) Icon(Icons.Filled.Check, contentDescription = null)
        },
        text = { Text(label) },
    )
}

/**
 * What the app bar says under the document's name: what is selected, or what can be selected.
 *
 * The document's name is already the title, so repeating it here would spend the line on the
 * one fact the person can read above it.
 */
private fun selectionCaption(selected: InspectorModel?): String =
    if (selected == null) "Nothing selected" else "${selected.type.value} selected"

/** The registry ids the chrome binds, named once so a rename fails here and not in a string. */
private const val UNDO: String = "edit.undo"

private const val REDO: String = "edit.redo"

private const val DELETE: String = "node.delete"

private const val DUPLICATE: String = "node.duplicate"

private const val WRAP: String = "node.wrap"

private const val UNWRAP: String = "node.unwrap"

private const val RENAME: String = "node.rename"

private const val EXTRACT: String = "node.extractComponent"
