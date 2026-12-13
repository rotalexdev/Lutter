package dev.rotalex.lutter.desktopapp

import androidx.compose.material3.Surface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.builtins.compose.DesktopPlatformHost
import dev.rotalex.lutter.builtins.compose.DirectoryBundleRoot
import dev.rotalex.lutter.builtins.compose.DocumentResources
import dev.rotalex.lutter.serialization.storage.FileDocumentStorage
import dev.rotalex.lutter.editor.EditorTabs
import dev.rotalex.lutter.editor.EditorTab
import dev.rotalex.lutter.editor.EditorPreview
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.ui.CrashReportScreen
import dev.rotalex.lutter.editor.ui.EditorShell
import dev.rotalex.lutter.editor.ui.EditorShellSave
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.editor.EditorRecentsRecord
import dev.rotalex.lutter.editor.EditorSessionRecord
import dev.rotalex.lutter.editor.EditorSessionStore
import dev.rotalex.lutter.editor.EditorWorkspace
import dev.rotalex.lutter.editor.Opened
import dev.rotalex.lutter.editor.WorkspaceSaver
import dev.rotalex.lutter.editor.open
import dev.rotalex.lutter.editor.settings.EditorSettings
import dev.rotalex.lutter.editor.settings.ThemeChoice
import dev.rotalex.lutter.editor.settings.PreferencesSettingsStore
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import java.io.File
import java.time.LocalTime
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openFilePicker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.math.roundToInt

/**
 * The document the window opens on when it is given no path: the starter preset.
 *
 * It is the **resource file itself**, not a copy of it — `src/commonMain/resources/
 * default-document.json`, module-relative, which is the working directory under `gradle run` and
 * under `desktopTest`. So the file a developer edits and the file a packaged build opens are the
 * same bytes, and there is nothing to drift: `gradle run` reads it from disk, and the launcher
 * reads the identical bytes out of the jar when the path resolves to nothing.
 *
 * Module-relative is exactly why a packaged build cannot use this path: unpack the app-image in
 * `Downloads`, double-click the launcher, and the working directory is wherever the user put it.
 * [readDocument] answers that with the bundled copy, and a path handed in on the command line
 * still wins over both.
 */
public const val DEFAULT_DOCUMENT: String = "src/commonMain/resources/default-document.json"

/** Where the same file lands inside the jar, for a packaged build with no repository around it. */
private const val BUNDLED_DOCUMENT: String = "/default-document.json"

/**
 * The document at [path], decoded, or the bundled one when [path] is not there.
 *
 * The order is deliberate, and it is the sample's order for the sample's reasons. A path the
 * caller named wins first — that is the `--args` case, and it is how a second document gets
 * looked at. A path that exists wins next, which keeps `gradle run` reading the repository's
 * fixture so an edit to it is visible without rebuilding. Only when neither holds does the
 * bundled copy answer, and that is the packaged case, where it is the only document there is.
 *
 * The refusal names both paths it tried, because the useful question when one of them is wrong
 * is which one was consulted.
 *
 * A `UiDocument` is the classloader handle: this file's facade is `MainKt` on the JVM and has no
 * Kotlin name to reference, while `UiDocument` is already imported and its classloader is the
 * same one either way.
 */
public fun readDocument(path: String): UiDocument {
    val file = File(path)
    if (file.isFile) return JsonDocumentCodec.decode(file.readText().encodeToByteArray()).document

    val bundled: ByteArray? =
        UiDocument::class.java.getResourceAsStream(BUNDLED_DOCUMENT)?.use { it.readBytes() }
    if (bundled != null) return JsonDocumentCodec.decode(bundled).document

    error(
        "No document at '${file.absolutePath}' and no '$BUNDLED_DOCUMENT' in the jar. " +
            "Pass one: LutterEditor <document.json>",
    )
}

/**
 * The window, opened on the document the editor owns.
 *
 * ### Two locations, and which one is used when
 *
 * Naming a file on the command line — `LutterEditor my-document.json` — edits **that file in
 * place**. Naming nothing opens the starter, and the starter is a *seed*: it is copied into the
 * editor's own workspace first (`workspaceDirectory`), so `gradle run` and a packaged launch
 * both write somewhere a user owns instead of into the repository they may not own at all.
 *
 * One document at a time is the whole of the rule. There is no file picker and no Save As,
 * because both are decisions about where a document lives and this editor has one answer.
 *
 * ### The close handler saves, and why it is blocking
 *
 * [Autosave] writes on every change, but the last keystroke before the window closes can still be
 * in flight. A coroutine would be cancelled by `exitApplication` before it ran, so the final
 * write is synchronous: at that instant the process has nothing better to do than finish one
 * small file, and losing the work would be a worse use of the last ten milliseconds.
 */
public fun main(args: Array<String>): Unit {
    FileKit.init(appId = "dev.rotalex.lutter.editor")
    application {

    val namedLocations: List<String> = args.map { arg ->
        val file = File(arg)
        if (!file.isFile) {
            error(
                "No document at '${file.absolutePath}'. Pass existing files, or no " +
                    "argument at all to open the starter document.",
            )
        }
        file.absolutePath
    }

    val schema = BuiltinEngine.schema()
    val runtime = BuiltinEngine.runtime(schema)

    val directory: File = workspaceDirectory()
    val recentsStore = EditorSessionStore(FileDocumentStorage())
    val recentsState = MutableStateFlow(
        runBlocking {
            (recentsStore.loadRecents(File(directory, RECENTS_FILE).path) ?: EditorRecentsRecord()).locations
        },
    )
    val recentsLocation: String = File(directory, RECENTS_FILE).path

    val locations: List<String> =
        namedLocations.ifEmpty { listOf(File(directory, WORKING_COPY).path) }
    val location: String = locations.first()

    fun openTab(tabLocation: String, primary: Boolean): EditorTab = runBlocking {
        val seed: UiDocument = readDocument(if (tabLocation in namedLocations) tabLocation else DEFAULT_DOCUMENT)
        val recordLocation: String = if (primary) {
            File(directory, SESSION_FILE).path
        } else {
            File(directory, "session-" + tabLocation.hashCode().toUInt().toString(16) + ".json").path
        }
        val opened: Opened = EditorWorkspace.open(
            documentLocation = tabLocation,
            recordLocation = recordLocation,
            seed = seed,
            storage = FileDocumentStorage(),
        )
        val recents = recentsStore.loadRecents(recentsLocation) ?: EditorRecentsRecord()
        val updated = recents.withOpened(tabLocation)
        recentsStore.saveRecents(recentsLocation, updated)
        recentsState.value = updated.locations
        val tabSession: EditorSession = EditorSession.open(
            document = opened.document,
            schema = schema,
            record = opened.record ?: EditorSessionRecord(documentLocation = tabLocation),
        )
        EditorTab(
            location = tabLocation,
            workspace = opened.workspace,
            session = tabSession,
            preview = EditorPreview(
                session = tabSession,
                analyze = { BuiltinEngine.analyze(schema, it) },
            ),
            saver = WorkspaceSaver(opened.workspace) { LocalTime.now().withNano(0).toString() },
            notice = opened.notice,
        )
    }
    val tabs: EditorTabs = EditorTabs(openTab(locations.first(), primary = true)).also { holder ->
        for (extra in locations.drop(1)) holder.open(openTab(extra, primary = false))
    }
    val session: EditorSession = tabs.active.value.session
    val preview: EditorPreview = tabs.active.value.preview
    val saver: WorkspaceSaver = tabs.active.value.saver

    val crashLog = File(directory, CRASH_FILE)
    installCrashLog(crashLog)

    Window(
        onCloseRequest = {

            runBlocking {
                for (tab in tabs.tabs.value) {
                    tab.saver.save(tab.session.document, tab.session.selection.value)
                }
            }
            exitApplication()
        },
        title = DesktopPlatformHost.window.title ?: "Lutter Editor — ${File(location).name}",
        state = rememberWindowState(size = DpSize(1_280.dp, 800.dp)),
    ) {
        MenuBar {
            for (menu in DesktopPlatformHost.menus) {
                Menu(menu.title) {
                    for (item in menu.items) {
                        Item(
                            text = item.label,
                            shortcut = item.shortcut?.let(::parseShortcut),
                        ) {
                            item.onSelect()
                        }
                    }
                }
            }
        }

        val hostScope = rememberCoroutineScope()
        val preferences: EditorSettings by Settings.settings.collectAsState()
        var crash: String? by remember { mutableStateOf(readCrashLog(crashLog)) }
        LutterTheme(theme = preferences.theme) {
            val trace: String? = crash
            if (trace != null) {
                CrashReportScreen(
                    trace = trace,
                    onContinue = {
                        clearCrashLog(crashLog)
                        crash = null
                    },
                )
            } else {
                val densityDpi: Int = (LocalDensity.current.density * 160).roundToInt()
                val dark: Boolean = when (preferences.theme) {
                    ThemeChoice.System -> isSystemInDarkTheme()
                    ThemeChoice.Light -> false
                    ThemeChoice.Dark -> true
                }
                val qualifiers: Set<Qualifier> =
                    setOf(Qualifier.Density(densityDpi), Qualifier.Theme(if (dark) "dark" else "light"))
                val documentDir: File = File(location).absoluteFile.parentFile
                Surface {

                    val openLocation: (String) -> Unit = { path ->
                        hostScope.launch {
                            val tab = openTab(path, primary = false)
                            tabs.open(tab)
                            tabs.activate(path)
                        }
                    }
                    EditorShell(
                        onOpenDocument = {
                            hostScope.launch {
                                val picked = FileKit.openFilePicker(type = FileKitType.File("json"))
                                    ?: return@launch
                                openLocation(picked.file.absolutePath)
                            }
                        },
                        documentRecents = recentsState.collectAsState().value,
                        onOpenLocation = openLocation,
                        session = session,
                        preview = preview,
                        runtime = runtime,
                        save = EditorShellSave(
                            saver = saver,
                            location = tabs.active.value.location,
                            notice = tabs.active.value.notice,
                        ),
                        settings = Settings,
                        platform = DesktopPlatformHost,
                        tabs = tabs,
                        locale = java.util.Locale.getDefault().toLanguageTag(),
                        resources = { document ->
                            DocumentResources(
                                document.resources,
                                root = DirectoryBundleRoot(documentDir),
                                environmentQualifiers = qualifiers,
                            )
                        },
                    )
                }
            }
        }
    }
}

}

/**
 * The process's settings file, beside the working copy and the session record.
 *
 * A top-level `val` and not a `remember`: DataStore allows one instance per file per process, and
 * the window is torn down and rebuilt by the toolkit on a theme change — the second store would be
 * the one that throws.
 */
private val Settings: PreferencesSettingsStore by lazy {
    PreferencesSettingsStore(File(workspaceDirectory(), SETTINGS_FILE).path)
}

/** The file name of the working copy the editor owns inside [workspaceDirectory]. */
private const val WORKING_COPY: String = "document.json"

/** Where the session record lives, beside the working copy and never beside a named document. */
private const val SESSION_FILE: String = "session.json"

/** Where the settings live, beside the working copy. */
private const val SETTINGS_FILE: String = "settings.preferences_pb"

/** The trace of the last uncaught exception, read on the launch after it. */
private const val CRASH_FILE: String = "crash.txt"

/** Where the recent documents list lives, beside the working copy. */
private const val RECENTS_FILE: String = "recents.json"

/** The shortcut [text] spells (`"ctrl+s"`), or null when it names no single key. */
private fun parseShortcut(text: String): KeyShortcut? {
    val parts: List<String> = text.lowercase().split('+').map { it.trim() }
    val keyName: String = parts.lastOrNull() ?: return null
    if (keyName.length != 1) return null
    val key: Key = when (keyName[0].uppercaseChar()) {
        'A' -> Key.A
        'B' -> Key.B
        'C' -> Key.C
        'D' -> Key.D
        'E' -> Key.E
        'F' -> Key.F
        'G' -> Key.G
        'H' -> Key.H
        'I' -> Key.I
        'J' -> Key.J
        'K' -> Key.K
        'L' -> Key.L
        'M' -> Key.M
        'N' -> Key.N
        'O' -> Key.O
        'P' -> Key.P
        'Q' -> Key.Q
        'R' -> Key.R
        'S' -> Key.S
        'T' -> Key.T
        'U' -> Key.U
        'V' -> Key.V
        'W' -> Key.W
        'X' -> Key.X
        'Y' -> Key.Y
        'Z' -> Key.Z
        '0' -> Key.Zero
        '1' -> Key.One
        '2' -> Key.Two
        '3' -> Key.Three
        '4' -> Key.Four
        '5' -> Key.Five
        '6' -> Key.Six
        '7' -> Key.Seven
        '8' -> Key.Eight
        '9' -> Key.Nine
        else -> return null
    }
    return KeyShortcut(
        key = key,
        ctrl = "ctrl" in parts || "control" in parts,
        alt = "alt" in parts,
        shift = "shift" in parts,
        meta = "meta" in parts || "cmd" in parts || "command" in parts,
    )
}
