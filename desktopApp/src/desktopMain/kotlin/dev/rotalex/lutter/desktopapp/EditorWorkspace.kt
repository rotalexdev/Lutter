package dev.rotalex.lutter.desktopapp

// Writes are indivisible because FileDocumentStorage writes atomically (a temporary
// sibling moved over the target), so this host needs no storage wrapper of its own:
// the guarantee lives in the shared seam both hosts save through.

import java.io.File

/**
 * Where the editor keeps its working copy and its session record.
 *
 * `LUTTER_EDITOR_HOME` wins over everything, which is what lets a test point the editor at a
 * throw-away directory instead of the developer's home — and what lets a person run two editors
 * on two documents without either of them overwriting the other's working copy.
 *
 * Otherwise the platform's own place for application data: `%APPDATA%` on Windows,
 * `~/Library/Application Support` on macOS, `$XDG_DATA_HOME` (or `~/.local/share`) everywhere
 * else. Creating directories in `~/Downloads` or beside a jar is the behaviour this avoids.
 */
internal fun workspaceDirectory(): File {
    val override: String? = System.getenv("LUTTER_EDITOR_HOME")
    if (!override.isNullOrBlank()) return File(override)

    val home: String = System.getProperty("user.home")
    val os: String = System.getProperty("os.name").orEmpty()
    return when {
        os.startsWith("Windows", ignoreCase = true) ->
            File(System.getenv("APPDATA") ?: "$home\\AppData\\Roaming", "LutterEditor")
        os.startsWith("Mac", ignoreCase = true) ->
            File(home, "Library/Application Support/LutterEditor")
        else ->
            File(System.getenv("XDG_DATA_HOME") ?: "$home/.local/share", "lutter-editor")
    }
}
