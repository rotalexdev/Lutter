package dev.rotalex.lutter.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.editor.ui.InspectorPane
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ResourcePickerUiTest {

    @Test
    fun `picking a resource chip points the property at that declaration`() = runComposeUiTest {
        val hero = ResourceDecl(ResourceId("r_hero"), "Hero", ResourceKind.Image, emptyList())
        val logo = ResourceDecl(ResourceId("r_logo"), "Logo", ResourceKind.Image, emptyList())
        val image = Node(
            id = LEAF,
            type = IMAGE,
            props = mapOf(
                SOURCE to PropertyValue.Const(Value.Ref(RefKind.Resource, "r_hero")),
            ),
        )
        val document = editorDocument(leaf = image).copy(
            resources = mapOf(hero.id to hero, logo.id to logo),
        )
        val session = session(document = document, schema = editorSchema(withImage = true))
        session.select(EditorSelection.Node(LEAF))

        setContent {
            MaterialTheme {
                InspectorPane(session, session.selection.value)
            }
        }

        onNodeWithTag("resource-option:source:r_logo").performClick()

        assertEquals(
            PropertyValue.Const(Value.Ref(RefKind.Resource, "r_logo")),
            session.document.nodes.require(LEAF).props[SOURCE],
        )
    }
}
