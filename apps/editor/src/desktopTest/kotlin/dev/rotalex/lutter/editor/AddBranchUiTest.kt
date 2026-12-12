package dev.rotalex.lutter.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.editor.ui.ActionPane
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.EventKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class AddBranchUiTest {

    private val onClick: EventKey = EventKey("onClick")

    @Test
    fun `the add-branch chip gives a then-only step its else arm`() = runComposeUiTest {
        val step = ActionStep(
            action = ActionId("flow.if"),
            branches = mapOf(
                BranchName("then") to ActionSequence(
                    listOf(ActionStep(ActionId("nav.back"))),
                ),
            ),
        )
        val leaf = Node(
            id = LEAF,
            type = LABEL,
            props = mapOf(TEXT to HELLO),
            events = mapOf(onClick to ActionSequence(listOf(step))),
        )
        val schema = editorSchema(withFlowIf = true)
        val session = session(document = editorDocument(leaf = leaf), schema = schema)
        val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

        setContent {
            MaterialTheme {
                ActionPane(session, preview, LEAF)
            }
        }

        onNodeWithTag("action-step-select:step0").performClick()
        onNodeWithTag("action-add-branch:step0:else").performClick()

        val updated = session.document.nodes.require(LEAF).events.getValue(onClick).steps.single()
        assertTrue(BranchName("else") in updated.branches)
        assertEquals(
            listOf(ActionStep(ActionId("nav.back"))),
            updated.branches.getValue(BranchName("then")).steps,
        )
    }
}
