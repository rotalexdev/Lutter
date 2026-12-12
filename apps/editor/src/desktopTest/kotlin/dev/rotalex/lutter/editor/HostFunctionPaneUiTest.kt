package dev.rotalex.lutter.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.editor.ui.StatePane
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class HostFunctionPaneUiTest {

    @Test
    fun `declaring from the pane adds the host function to the document`() = runComposeUiTest {
        val session = session()
        session.select(EditorSelection.Node(LEAF))

        setContent {
            MaterialTheme {
                StatePane(session, LEAF)
            }
        }

        onNodeWithTag("hostfunction-new-name").performTextReplacement("fetchAccount")
        onNodeWithTag("hostfunction-add").performClick()

        assertEquals(listOf("fetchAccount"), session.document.hostFunctions.map { it.name })
    }

    @Test
    fun `removing from the pane takes the declaration out`() = runComposeUiTest {
        val session = session()
        session.declareHostFunction(
            dev.rotalex.lutter.model.doc.HostFunctionDecl("ping", emptyList(), null),
        )
        session.select(EditorSelection.Node(LEAF))

        setContent {
            MaterialTheme {
                StatePane(session, LEAF)
            }
        }

        onNodeWithTag("hostfunction-remove:ping").performClick()

        assertTrue(session.document.hostFunctions.isEmpty())
    }
}
