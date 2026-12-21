package dev.rotalex.lutter.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.editor.ui.InspectorPane
import dev.rotalex.lutter.model.doc.ModifierEntry
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ModifierPaneUiTest {
    @Test
    fun `editing a modifier argument field writes through the session`() =
        runComposeUiTest {
            val leaf =
                Node(
                    id = LEAF,
                    type = LABEL,
                    props = mapOf(TEXT to HELLO),
                    modifiers =
                        listOf(
                            ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(8f)))),
                        ),
                )
            val session =
                session(
                    document = editorDocument(leaf = leaf),
                    schema = editorSchema(withPadding = true),
                )
            session.select(EditorSelection.Node(LEAF))

            setContent {
                MaterialTheme {
                    InspectorPane(session, session.selection.value)
                }
            }

            onNodeWithTag("modifier:0:layout.padding-control:all").performTextReplacement("12.dp")
            onNodeWithText("Padding").performClick()

            val entry =
                session.document.nodes
                    .require(LEAF)
                    .modifiers
                    .single { it.type == PADDING }
            assertEquals(PropertyValue.Const(Value.Dp(12f)), entry.args[ALL])
        }

    @Test
    fun `removing a modifier from the pane takes it off the chain`() =
        runComposeUiTest {
            val leaf =
                Node(
                    id = LEAF,
                    type = LABEL,
                    props = mapOf(TEXT to HELLO),
                    modifiers =
                        listOf(
                            ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(8f)))),
                        ),
                )
            val session =
                session(
                    document = editorDocument(leaf = leaf),
                    schema = editorSchema(withPadding = true),
                )
            session.select(EditorSelection.Node(LEAF))

            setContent {
                MaterialTheme {
                    InspectorPane(session, session.selection.value)
                }
            }

            onNodeWithTag("modifier-menu:0:layout.padding").performClick()
            onNodeWithText("Remove").performClick()

            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .modifiers
                    .none { it.type == PADDING },
            )
        }
}
