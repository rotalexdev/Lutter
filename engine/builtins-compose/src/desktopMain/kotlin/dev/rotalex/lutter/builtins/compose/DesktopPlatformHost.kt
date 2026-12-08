package dev.rotalex.lutter.builtins.compose

import dev.rotalex.lutter.runtime.PlatformHost
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The desktop answers behind [PlatformHost]: AWT dialogs on a background thread.
 *
 * One implementation because both desktop hosts need the same dialogs, and a
 * second spelling would drift on the first platform quirk. The dialog is modal
 * and blocking, so it runs off the composition thread and answers on return.
 */
public object DesktopPlatformHost : PlatformHost {

    override suspend fun openFile(title: String, extensions: List<String>): String? =
        showDialog(title, FileDialog.LOAD, suggestedName = "", extensions)

    override suspend fun saveFile(
        title: String,
        suggestedName: String,
        extensions: List<String>,
    ): String? = showDialog(title, FileDialog.SAVE, suggestedName, extensions)

    private suspend fun showDialog(
        title: String,
        mode: Int,
        suggestedName: String,
        extensions: List<String>,
    ): String? = withContext(Dispatchers.IO) {
        val dialog = FileDialog(null as Frame?, title, mode)
        if (suggestedName.isNotEmpty()) dialog.file = suggestedName
        if (extensions.isNotEmpty()) {
            dialog.filenameFilter = { _, name ->
                extensions.any { extension -> name.endsWith("." + extension, ignoreCase = true) }
            }
        }
        dialog.isVisible = true
        val file: String? = dialog.file
        val directory: String? = dialog.directory
        dialog.dispose()
        if (file == null || directory == null) null else File(directory, file).path
    }
}
