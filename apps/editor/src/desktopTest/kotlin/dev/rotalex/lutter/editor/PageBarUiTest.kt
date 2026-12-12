package dev.rotalex.lutter.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.editor.ui.PageBar
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.ids.PageId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalTestApi::class)
class PageBarUiTest {

    @Test
    fun `the add chip appends a page and selects it`() = runComposeUiTest {
        val session = session()

        setContent {
            MaterialTheme {
                PageBar(session)
            }
        }

        onNodeWithTag("page-add").performClick()

        assertEquals(2, session.document.pages.size)
        val added = session.document.pages.values.single { it.route == "/page-2" }
        assertEquals("Page 2", added.name)
        assertEquals(EditorSelection.Page(added.id), session.selection.value)
    }

    @Test
    fun `a page chip selects its page`() = runComposeUiTest {
        val settings = Page(PageId("p_settings"), "Settings", "/settings", root = ROOT)
        val session = session(
            document = editorDocument().copy(
                pages = editorDocument().pages + (settings.id to settings),
            ),
            schema = editorSchema(),
        )

        setContent {
            MaterialTheme {
                PageBar(session)
            }
        }

        onNodeWithTag("page:p_settings").performClick()

        assertIs<EditorSelection.Page>(session.selection.value)
        assertEquals(settings.id, (session.selection.value as EditorSelection.Page).id)
    }
}
