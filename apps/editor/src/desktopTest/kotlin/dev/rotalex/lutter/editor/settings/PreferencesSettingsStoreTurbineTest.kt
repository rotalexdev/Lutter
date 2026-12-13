package dev.rotalex.lutter.editor.settings

import app.cash.turbine.test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The restart contract, asserted as emission sequences instead of polling.
 *
 * The store publishes its defaults first and the file's answer as the next emission;
 * `expectMostRecentItem` is the assertion that survives that race without a timeout
 * composable. `PreferencesSettingsStoreTest` keeps the mapping half; this file owns
 * the flow half.
 */
class PreferencesSettingsStoreTurbineTest {
    @Test
    fun `the settings survive a restart`() =
        runBlocking<Unit> {
            val file: File = File.createTempFile("lutter-settings", ".preferences_pb").apply { delete() }
            file.parentFile?.mkdirs()

            val firstScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            PreferencesSettingsStore(file.path, firstScope).update {
                it.copy(theme = ThemeChoice.Dark, codeTextScale = 1.2f, autosave = false, mcpToken = "saved-token")
            }
            firstScope.coroutineContext.job.cancelAndJoin()

            val secondScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
            val reopened = PreferencesSettingsStore(file.path, secondScope)
            reopened.settings.test {
                val stored = expectMostRecentItem()
                assertEquals(ThemeChoice.Dark, stored.theme)
                assertEquals(1.2f, stored.codeTextScale)
                assertEquals(false, stored.autosave)
                assertEquals("saved-token", stored.mcpToken)
                cancelAndIgnoreRemainingEvents()
            }
            secondScope.coroutineContext.job.cancelAndJoin()
            file.delete()
        }
}
