package dev.rotalex.lutter.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.editor.ui.OpenDocumentMenu
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class OpenDocumentMenuUiTest {

    @Test
    fun `a recent entry opens its location`() = runComposeUiTest {
        var opened: String? = null
        var picked = false

        setContent {
            MaterialTheme {
                OpenDocumentMenu(
                    recents = listOf("/docs/a.json", "/docs/b.json"),
                    onOpenPicker = { picked = true },
                    onOpenLocation = { opened = it },
                )
            }
        }

        onNodeWithTag("open-document").performClick()
        onNodeWithTag("recent:/docs/b.json").performClick()

        assertEquals("/docs/b.json", opened)
        assertEquals(false, picked)
    }

    @Test
    fun `the open item asks the host for its picker`() = runComposeUiTest {
        var picked = false

        setContent {
            MaterialTheme {
                OpenDocumentMenu(
                    recents = emptyList(),
                    onOpenPicker = { picked = true },
                    onOpenLocation = {},
                )
            }
        }

        onNodeWithTag("open-document").performClick()
        onNodeWithTag("open-document-item").performClick()

        assertEquals(true, picked)
    }
}
