package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.editor.ui.EditorShell
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.index.DocumentIndex
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.Implementations
import dev.rotalex.lutter.runtime.ModifierApplierRegistryBuilder
import dev.rotalex.lutter.runtime.RenderScope
import dev.rotalex.lutter.runtime.RendererRegistryBuilder
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The structural dialogs driven through the real shell: the command palette at expanded
 * width, the overflow menu with the mouse, and the compact selection actions with touch —
 * each opening the same dialog, each confirming in exactly one undo step, and cancelling,
 * colliding and mistyping all writing nothing.
 */
@OptIn(ExperimentalTestApi::class)
class StructuralDialogsUiTest {
    private companion object {
        val TextProp = prop<String>(TEXT.value, TypeRef.Str, required = true, doc = "The line.")
    }

    private object PanelRenderer : ComponentRenderer {
        @Composable
        override fun Render(
            node: ResolvedNode,
            scope: RenderScope,
        ) {
            Column { scope.RenderSlot(node, CHILDREN) }
        }
    }

    private object LabelRenderer : ComponentRenderer {
        @Composable
        override fun Render(
            node: ResolvedNode,
            scope: RenderScope,
        ) {
            Text(scope.props(node)[TextProp] ?: "")
        }
    }

    private fun runtime(schema: Schema<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec>): UiRuntime =
        UiRuntime(
            RendererRegistryBuilder()
                .apply {
                    register(PANEL, PanelRenderer)
                    register(LABEL, LabelRenderer)
                }.build(),
            ModifierApplierRegistryBuilder().build(),
            Implementations.None,
            schema,
        )

    private fun encode(session: EditorSession): String = JsonDocumentCodec.encode(session.document).decodeToString()

    @Test
    fun `compact touch rename commits once and undoes byte-identically`() =
        runComposeUiTest {
            val schema = editorSchema()
            val session = session()
            session.select(EditorSelection.Node(LEAF))
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
            var density: Float = 1f
            val before: String = encode(session)

            setContent {
                density = LocalDensity.current.density
                LutterTheme {
                    Surface(Modifier.size(390.dp, 700.dp)) {
                        EditorShell(session = session, preview = preview, runtime = runtime(schema), save = null)
                    }
                }
            }

            onNodeWithTag("selection-actions-edit").performClick()
            waitForIdle()
            onNodeWithTag("structure-wrap")
                .fetchSemanticsNode()
                .boundsInRoot
                .let { assertTrue(it.height / density >= 48f, "wrap touch target is ${it.height / density}dp") }

            onNodeWithTag("structure-rename").performClick()
            waitForIdle()
            onNodeWithTag("structural-rename-field").assertIsDisplayed()
            onNodeWithTag("structural-rename-field").performTextInput("Caption")
            onNodeWithTag("structural-rename-confirm").performClick()
            waitForIdle()

            assertEquals(
                "Caption",
                session.document.nodes
                    .require(LEAF)
                    .name,
            )
            assertTrue(session.undo())
            assertEquals(before, encode(session), "undo did not restore the pre-rename bytes")
            assertTrue(!session.undo(), "the rename took more than one undo step")
        }

    @Test
    fun `compact wrap dialog lists the panel option, cancels clean and confirms once`() =
        runComposeUiTest {
            val schema = editorSchema()
            val session = session()
            session.select(EditorSelection.Node(LEAF))
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
            val before: String = encode(session)

            setContent {
                LutterTheme {
                    Surface(Modifier.size(390.dp, 700.dp)) {
                        EditorShell(session = session, preview = preview, runtime = runtime(schema), save = null)
                    }
                }
            }

            onNodeWithTag("selection-actions-edit").performClick()
            waitForIdle()
            onNodeWithTag("structure-wrap").performClick()
            waitForIdle()
            onNodeWithTag("structural-wrap-option:test.Panel:children").assertIsDisplayed()

            onNodeWithTag("structural-wrap-cancel").performClick()
            waitForIdle()
            assertEquals(before, encode(session), "cancelling the wrap wrote something")
            assertTrue(!session.controller.state.value.canUndo, "cancelling entered history")

            onNodeWithTag("structure-wrap").performClick()
            waitForIdle()
            onNodeWithTag("structural-wrap-option:test.Panel:children").performClick()
            onNodeWithTag("structural-wrap-confirm").performClick()
            waitForIdle()

            val parent = DocumentIndex(session.document).parentOf(LEAF)
            assertTrue(parent != null && parent.parentId != ROOT, "the leaf was not wrapped")
            assertTrue(session.undo())
            assertEquals(before, encode(session), "undo did not restore the pre-wrap bytes")
        }

    @Test
    fun `the palette at expanded width opens the rename dialog`() =
        runComposeUiTest {
            val schema = editorSchema()
            val session = session()
            session.select(EditorSelection.Node(LEAF))
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session = session, preview = preview, runtime = runtime(schema), save = null)
                    }
                }
            }

            onNodeWithTag("commands-open").performClick()
            waitForIdle()
            onNodeWithTag("command-palette-query").performTextInput("Rename node")
            waitForIdle()
            onNodeWithTag("command-palette:node.rename").performClick()
            waitForIdle()
            onNodeWithTag("structural-rename-field").assertIsDisplayed()
            onNodeWithTag("structural-rename-field").performTextInput("From palette")
            onNodeWithTag("structural-rename-confirm").performClick()
            waitForIdle()

            assertEquals(
                "From palette",
                session.document.nodes
                    .require(LEAF)
                    .name,
            )
        }

    @Test
    fun `the overflow menu extracts a component with the mouse`() =
        runComposeUiTest {
            val schema = editorSchema()
            val session = session()
            session.select(EditorSelection.Node(LEAF))
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
            val before: String = encode(session)

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session = session, preview = preview, runtime = runtime(schema), save = null)
                    }
                }
            }

            onNodeWithContentDescription("More options").performClick()
            waitForIdle()
            onNodeWithTag("structural-menu-extract").assertIsDisplayed().performClick()
            waitForIdle()
            onNodeWithTag("structural-extract-field").performTextInput("Hero")
            onNodeWithTag("structural-extract-confirm").performClick()
            waitForIdle()

            assertTrue(
                ComponentDeclId("Hero") in session.document.components,
                "the menu extraction declared no Hero component",
            )
            assertTrue(session.undo())
            assertEquals(before, encode(session), "undo did not restore the pre-extract bytes")
        }

    @Test
    fun `extract refuses a mistyped and a colliding name inline with zero writes`() =
        runComposeUiTest {
            val schema = editorSchema()
            val declared =
                editorDocument().copy(
                    components =
                        mapOf(
                            ComponentDeclId("Hero") to
                                ComponentDecl(
                                    id = ComponentDeclId("Hero"),
                                    name = "Hero",
                                    params = emptyList(),
                                    slots = emptyList(),
                                    state = emptyList(),
                                    root = LEAF,
                                ),
                        ),
                )
            val session = session(document = declared)
            session.select(EditorSelection.Node(LEAF))
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
            val before: String = encode(session)

            setContent {
                LutterTheme {
                    Surface(Modifier.size(390.dp, 700.dp)) {
                        EditorShell(session = session, preview = preview, runtime = runtime(schema), save = null)
                    }
                }
            }

            onNodeWithTag("selection-actions-edit").performClick()
            waitForIdle()
            onNodeWithTag("structure-extractComponent").performClick()
            waitForIdle()
            onNodeWithTag("structural-extract-field").performTextInput("not a name")
            waitForIdle()
            onNodeWithText("not a Kotlin identifier", substring = true).assertIsDisplayed()
            onNodeWithTag("structural-extract-confirm").assertIsNotEnabled()

            onNodeWithTag("structural-extract-field").performTextReplacement("Hero")
            waitForIdle()
            onNodeWithText("already declares a component named 'Hero'", substring = true).assertIsDisplayed()
            onNodeWithTag("structural-extract-confirm").assertIsNotEnabled()

            onNodeWithTag("structural-extract-cancel").performClick()
            waitForIdle()
            assertEquals(before, encode(session), "the refused extracts wrote something")
            assertTrue(!session.controller.state.value.canUndo, "a refused extract entered history")
        }

    /** Panel root, panel middle, label leaf: a container an unwrap can legally dissolve. */
    private fun nestedDocument(): UiDocument {
        val mid = NodeId("n_mid")
        val table =
            NodeTable.EMPTY
                .with(Node(id = ROOT, type = PANEL, slots = mapOf(CHILDREN to listOf(mid))))
                .with(Node(id = mid, type = PANEL, slots = mapOf(CHILDREN to listOf(LEAF))))
                .with(Node(id = LEAF, type = LABEL, props = mapOf(TEXT to HELLO)))
        return UiDocument(
            meta = DocumentMeta("StructuralUi"),
            app = AppSpec("com.example.editor", HOME),
            pages = mapOf(HOME to Page(id = HOME, name = "Home", route = "/home", root = ROOT)),
            components = emptyMap(),
            nodes = table,
        )
    }

    private val midNode: NodeId = NodeId("n_mid")

    @Test
    fun `the compact sheet shows why unwrap cannot run and clears when it can`() =
        runComposeUiTest {
            val schema = editorSchema()
            val session = session(document = nestedDocument())
            session.select(EditorSelection.Node(LEAF))
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(390.dp, 700.dp)) {
                        EditorShell(session = session, preview = preview, runtime = runtime(schema), save = null)
                    }
                }
            }

            onNodeWithTag("selection-actions-edit").performClick()
            waitForIdle()
            onNodeWithTag("structure-section").assertIsDisplayed()
            onNodeWithTag("structure-reason-unwrap", useUnmergedNode = true).assertIsDisplayed()
            onNodeWithText("no children", substring = true, useUnmergedNode = true).assertIsDisplayed()

            session.select(EditorSelection.Node(midNode))
            waitForIdle()
            onNodeWithTag("structure-reason-unwrap", useUnmergedNode = true).assertDoesNotExist()

            onNodeWithTag("structure-unwrap").performClick()
            waitForIdle()
            assertTrue(midNode !in session.document.nodes, "the legal unwrap did not dissolve the middle panel")
        }

    @Test
    fun `the expanded inspector column shows the Structure section with its reasons`() =
        runComposeUiTest {
            val schema = editorSchema()
            val session = session(document = nestedDocument())
            session.select(EditorSelection.Node(LEAF))
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session = session, preview = preview, runtime = runtime(schema), save = null)
                    }
                }
            }

            onNodeWithTag("structure-section").assertIsDisplayed()
            onNodeWithTag("structure-reason-unwrap", useUnmergedNode = true).assertIsDisplayed()

            session.select(EditorSelection.Node(midNode))
            waitForIdle()
            onNodeWithTag("structure-reason-unwrap", useUnmergedNode = true).assertDoesNotExist()
            onNodeWithTag("structure-unwrap").assertExists()
        }
}
