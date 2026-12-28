package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.builtins.compose.DocumentResources
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editor.ui.EditorShell
import dev.rotalex.lutter.editor.ui.InspectorPane
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.BackStackNavigator
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.Implementations
import dev.rotalex.lutter.runtime.ModifierApplierRegistryBuilder
import dev.rotalex.lutter.runtime.RenderScope
import dev.rotalex.lutter.runtime.RendererRegistryBuilder
import dev.rotalex.lutter.runtime.RuntimeEnvironment
import dev.rotalex.lutter.runtime.UiApp
import dev.rotalex.lutter.runtime.UiRuntime
import dev.rotalex.lutter.schema.component.prop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The authoring loop rendered and generated: extract, parameterize, instantiate twice,
 * override per instance — then the interpreter draws both overrides and the generator
 * emits them intact. The inspector commit that sets an override is the typed Phase 50
 * control's, driven here through its field rather than around it.
 */
@OptIn(ExperimentalTestApi::class)
class ComponentRoundTripUiTest {
    private companion object {
        val TextProp = prop<String>(TEXT.value, TypeRef.Str, required = true, doc = "The line.")
        val heroId: ComponentDeclId = ComponentDeclId("Hero")
        val heroType: ComponentType = ComponentType("doc.Hero")
        val labelKey: PropertyKey = PropertyKey("label")
        val countKey: PropertyKey = PropertyKey("count")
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

    private fun fakeRuntime(
        schema: dev.rotalex.lutter.schema.Schema<
            dev.rotalex.lutter.schema.component.ComponentSpec,
            dev.rotalex.lutter.schema.modifier.ModifierSpec,
            dev.rotalex.lutter.schema.action.ActionSpec,
            dev.rotalex.lutter.schema.function.FunctionSpec,
            dev.rotalex.lutter.schema.types.TypeSpec,
        >,
    ): UiRuntime =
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

    /** Extract-then-parameterize on the shared fixture: Hero over the leaf, one instance. */
    private fun authoredSession(): Pair<EditorSession, dev.rotalex.lutter.model.ids.NodeId> {
        val session = session()
        session.select(EditorSelection.Node(LEAF))
        assertTrue(session.extractComponent(LEAF, "Hero") is CommandResult.Ok)
        val decl = session.document.components.getValue(heroId)
        val parameterized =
            decl.copy(
                params =
                    listOf(
                        ParamDecl(ParamName("label"), TypeRef.Str, required = true),
                        ParamDecl(ParamName("count"), TypeRef.Int32, required = false),
                    ),
            )
        assertTrue(session.putComponent(parameterized) is CommandResult.Ok)
        val instance =
            (session.selection.value as? EditorSelection.Node)?.id ?: error("instance was not selected")
        return session to instance
    }

    @Test
    fun `a component authored in the editor generates its overrides and renders them twice`() =
        runComposeUiTest {
            val schema = BuiltinEngine.schema()
            val leaf =
                Node(
                    id = LEAF,
                    type = ComponentType("m3.Text"),
                    props =
                        mapOf(
                            TEXT to
                                PropertyValue.Computed(Expr.Ref(RefTarget.Param(ParamName("label")))),
                        ),
                )
            val session =
                session(
                    document = editorDocument(rootType = ComponentType("core.Column"), leaf = leaf),
                    schema = schema,
                )
            session.select(EditorSelection.Node(LEAF))
            assertTrue(session.extractComponent(LEAF, "Hero") is CommandResult.Ok)
            val first =
                (session.selection.value as? EditorSelection.Node)?.id ?: error("first instance not selected")
            val decl: ComponentDecl = session.document.components.getValue(heroId)
            assertTrue(
                session.putComponent(
                    decl.copy(
                        params =
                            listOf(
                                ParamDecl(ParamName("label"), TypeRef.Str, required = true),
                                ParamDecl(ParamName("count"), TypeRef.Int32, required = false),
                            ),
                    ),
                ) is CommandResult.Ok,
            )

            val target = assertNotNull(session.dropTargets(heroType).firstOrNull(), "no legal drop target")
            assertTrue(session.insert(heroType, target) is CommandResult.Ok)
            val second =
                (session.selection.value as? EditorSelection.Node)?.id ?: error("second instance not selected")

            assertTrue(
                session.setPropertyValue(
                    first,
                    labelKey,
                    PropertyValue.Const(Value.Str("Live")),
                ) is PropertyWrite.Applied,
            )
            assertTrue(
                session.setPropertyValue(first, countKey, PropertyValue.Const(Value.Int32(3))) is PropertyWrite.Applied,
            )
            assertTrue(
                session.setPropertyValue(
                    second,
                    labelKey,
                    PropertyValue.Const(Value.Str("Draft")),
                ) is PropertyWrite.Applied,
            )
            assertTrue(
                session.setPropertyValue(
                    second,
                    countKey,
                    PropertyValue.Const(Value.Int32(7)),
                ) is PropertyWrite.Applied,
            )

            val analysis = Analyzer(schema).analyze(session.document)
            assertTrue(
                analysis.diagnostics.isEmpty(),
                "the authored document does not analyze clean: ${analysis.diagnostics}",
            )
            val view = generatedCode(schema, assertNotNull(analysis.resolved), "com.example.app")
            assertTrue(view.diagnostics.isEmpty(), "generation was refused: ${view.diagnostics}")
            val emitted: String = view.files.joinToString("\n") { it.content }
            assertTrue(emitted.contains("Live"), "the Live override is not in the generated code")
            assertTrue(emitted.contains("Draft"), "the Draft override is not in the generated code")

            val resolved = BuiltinEngine.resolve(schema, session.document)
            setContent {
                UiApp(
                    BuiltinEngine.runtime(schema),
                    resolved,
                    RuntimeEnvironment(
                        navigator = BackStackNavigator(session.document.app.startPage),
                        resources = DocumentResources(session.document.resources),
                        locale = "en",
                    ),
                )
            }
            waitForIdle()
            onNodeWithText("Live").assertExists()
            onNodeWithText("Draft").assertExists()
        }

    @Test
    fun `the typed inspector commits an instance override in one undo step`() =
        runComposeUiTest {
            val (session, instance) = authoredSession()
            assertTrue(
                session.setPropertyValue(
                    instance,
                    labelKey,
                    PropertyValue.Const(Value.Str("Draft")),
                ) is PropertyWrite.Applied,
            )
            session.select(EditorSelection.Node(instance))

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        InspectorPane(session, session.selection.value)
                    }
                }
            }

            onNodeWithTag("inspector-control:label").assertIsDisplayed()
            onNodeWithTag("inspector-control:label").performTextReplacement("Live")
            onNodeWithTag("inspector-control:label").performImeAction()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Str("Live")),
                session.document.nodes
                    .require(instance)
                    .props[labelKey],
            )
            assertTrue(session.undo())
            assertEquals(
                PropertyValue.Const(Value.Str("Draft")),
                session.document.nodes
                    .require(instance)
                    .props[labelKey],
            )
        }

    @Test
    fun `the components dialog adds a param at expanded width and refuses delete in use`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            onNodeWithTag("commands-open").performClick()
            waitForIdle()
            onNodeWithTag("command-palette-query").performTextInput("Components")
            waitForIdle()
            onNodeWithTag("command-palette:document.components").performClick()
            waitForIdle()

            onNodeWithTag("component-row:Hero").assertIsDisplayed()
            onNodeWithTag("component-in-use-note").assertIsDisplayed()
            onNodeWithTag("component-in-use-note").performClick()
            waitForIdle()
            onNodeWithText("deleting its instances first is required", substring = true).assertIsDisplayed()
            onNodeWithTag("component-delete").assertIsNotEnabled()

            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("component-param-add-open"))
            onNodeWithTag("component-param-add-open").performClick()
            waitForIdle()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("component-param-add-name"))
            onNodeWithTag("component-param-add-name").performTextInput("extra")
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("component-param-add"))
            onNodeWithTag("component-param-add").performClick()
            waitForIdle()

            assertTrue(
                session.document.components
                    .getValue(heroId)
                    .params
                    .any { it.name == ParamName("extra") },
                "the added param did not land on the declaration",
            )
            onNodeWithTag("component-editor-close").performClick()
        }

    @Test
    fun `the components dialog adds a param at compact width with 48dp targets`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
            var density: Float = 1f

            setContent {
                density = LocalDensity.current.density
                LutterTheme {
                    Surface(Modifier.size(390.dp, 700.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            onNodeWithTag("commands-open").performClick()
            waitForIdle()
            onNodeWithTag("command-palette-query").performTextInput("Components")
            waitForIdle()
            onNodeWithTag("command-palette:document.components").performClick()
            waitForIdle()

            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("component-param-add-open"))
            onNodeWithTag("component-param-add-open").performClick()
            waitForIdle()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("component-param-add-name"))
            onNodeWithTag("component-param-add-name").assertIsDisplayed()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("component-param-add"))
            onNodeWithTag("component-param-add")
                .fetchSemanticsNode()
                .boundsInRoot
                .let {
                    assertTrue(
                        it.height / density >= 48f,
                        "the add-param target is ${it.height / density}dp high",
                    )
                }
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("component-param-add-name"))
            onNodeWithTag("component-param-add-name").performTextInput("compactParam")
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("component-param-add"))
            onNodeWithTag("component-param-add").performClick()
            waitForIdle()

            assertTrue(
                session.document.components
                    .getValue(heroId)
                    .params
                    .any { it.name == ParamName("compactParam") },
                "the compact add did not land on the declaration",
            )
        }

    private fun androidx.compose.ui.test.ComposeUiTest.openComponentsDialog() {
        onNodeWithTag("commands-open").performClick()
        waitForIdle()
        onNodeWithTag("command-palette-query").performTextInput("Components")
        waitForIdle()
        onNodeWithTag("command-palette:document.components").performClick()
        waitForIdle()
    }

    private fun paramNames(session: EditorSession): List<String> =
        session.document.components
            .getValue(heroId)
            .params
            .map { it.name.value }

    private fun androidx.compose.ui.test.ComposeUiTest.editableText(tag: String): String =
        onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Test
    fun `collapsed param rows show the human type and required state`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()

            onNodeWithText("String · Required").assertIsDisplayed()
            onNodeWithText("Int · Optional").assertIsDisplayed()
            onNodeWithText("str").assertDoesNotExist()
        }

    @Test
    fun `expanding a param shows apply only with changes and discard restores the draft`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
            val before = paramNames(session)

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()
            onNodeWithTag("component-param-row:label").performClick()
            waitForIdle()

            assertEquals("label", editableText("component-param-name:label"))
            onNodeWithTag("component-param-apply:label").assertDoesNotExist()

            onNodeWithTag("component-param-name:label").performTextReplacement("title")
            waitForIdle()
            onNodeWithTag("component-param-apply:label").assertIsDisplayed()

            onNodeWithTag("component-param-discard:label").performClick()
            waitForIdle()
            assertEquals("label", editableText("component-param-name:label"))
            onNodeWithTag("component-param-apply:label").assertDoesNotExist()
            assertEquals(before, paramNames(session), "discard wrote to the declaration")

            onNodeWithTag("component-param-name:label").performTextReplacement("title")
            onNodeWithTag("component-param-apply:label").performClick()
            waitForIdle()
            assertEquals(listOf("title", "count"), paramNames(session))
            assertTrue(session.undo())
            assertEquals(before, paramNames(session), "one undo did not restore the declaration")
        }

    @Test
    fun `param name validation shows empty invalid and duplicate inline`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()
            onNodeWithTag("component-param-row:label").performClick()
            waitForIdle()

            onNodeWithTag("component-param-name:label").performTextReplacement("")
            waitForIdle()
            onNodeWithTag("component-param-validation:label", useUnmergedTree = true).assertIsDisplayed()
            onNodeWithText("Enter a name.", substring = true).assertIsDisplayed()
            onNodeWithTag("component-param-apply:label").assertIsNotEnabled()

            onNodeWithTag("component-param-name:label").performTextReplacement("not a name")
            waitForIdle()
            onNodeWithText("is not a valid param name", substring = true).assertIsDisplayed()

            onNodeWithTag("component-param-name:label").performTextReplacement("count")
            waitForIdle()
            onNodeWithText("already exists", substring = true).assertIsDisplayed()
            assertTrue(paramNames(session) == listOf("label", "count"), "validation failures wrote to the declaration")
        }

    @Test
    fun `remove and move live in the param overflow menu`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()
            onNodeWithTag("component-param-row:count").performClick()
            waitForIdle()
            onNodeWithTag("component-param-overflow:count").performClick()
            waitForIdle()
            onNodeWithTag("component-param-remove:count").performClick()
            waitForIdle()
            assertEquals(listOf("label"), paramNames(session), "overflow remove did not drop the param")
            assertTrue(session.undo())
            assertEquals(listOf("label", "count"), paramNames(session))

            onNodeWithTag("component-param-row:count").performClick()
            waitForIdle()
            onNodeWithTag("component-param-overflow:count").performClick()
            waitForIdle()
            onNodeWithTag("component-param-up:count").performClick()
            waitForIdle()
            assertEquals(listOf("count", "label"), paramNames(session), "overflow move did not reorder")
        }

    @Test
    fun `dragging the handle reorders a param in one undo step`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()
            onNodeWithTag("component-param-drag:count", useUnmergedTree = true).performTouchInput {
                down(center)
                moveBy(
                    androidx.compose.ui.geometry
                        .Offset(0f, -60f),
                )
                moveBy(
                    androidx.compose.ui.geometry
                        .Offset(0f, -60f),
                )
                up()
            }
            waitForIdle()

            assertEquals(listOf("count", "label"), paramNames(session), "the drag did not reorder")
            assertTrue(session.undo())
            assertEquals(listOf("label", "count"), paramNames(session), "the drag took more than one undo step")
        }

    @Test
    fun `the components dialog opens as a bottom sheet on compact`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
            var density: Float = 1f

            setContent {
                density = LocalDensity.current.density
                LutterTheme {
                    Surface(Modifier.size(390.dp, 700.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()

            onNodeWithTag("component-editor-sheet").assertExists()
            onNodeWithTag("component-row:Hero").assertIsDisplayed()
            onNodeWithTag("component-editor-sheet")
                .fetchSemanticsNode()
                .boundsInRoot
                .let {
                    assertTrue(
                        it.height / density >= 500f,
                        "the compact sheet is ${it.height / density}dp high, not near-fullscreen",
                    )
                }
        }

    @Test
    fun `a dirty draft survives collapse and another row expanding`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()
            onNodeWithTag("component-param-row:label").performClick()
            waitForIdle()
            onNodeWithTag("component-param-name:label").performTextReplacement("title")
            waitForIdle()

            onNodeWithTag("component-param-row:label").performClick()
            waitForIdle()
            onNodeWithTag("component-param-dirty:label", useUnmergedTree = true).assertIsDisplayed()
            onNodeWithText("Unsaved changes", substring = true).assertIsDisplayed()

            onNodeWithTag("component-param-row:count").performClick()
            waitForIdle()
            onNodeWithTag("component-param-row:label").performClick()
            waitForIdle()

            assertEquals("title", editableText("component-param-name:label"))
            onNodeWithTag("component-param-apply:label").assertIsDisplayed()
            assertEquals(listOf("label", "count"), paramNames(session), "the draft wrote before Apply")
        }

    @Test
    fun `a dirty draft blocks remove move and drag until it is discarded`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()
            onNodeWithTag("component-param-row:count").performClick()
            waitForIdle()
            onNodeWithTag("component-param-name:count").performTextReplacement("amount")
            waitForIdle()

            onNodeWithTag("component-param-drag:count", useUnmergedTree = true).performTouchInput {
                down(center)
                moveBy(
                    androidx.compose.ui.geometry
                        .Offset(0f, -60f),
                )
                moveBy(
                    androidx.compose.ui.geometry
                        .Offset(0f, -60f),
                )
                up()
            }
            waitForIdle()
            assertEquals(listOf("label", "count"), paramNames(session), "the blocked drag reordered")

            onNodeWithTag("component-param-discard:count").performClick()
            waitForIdle()
            onNodeWithTag("component-param-dirty:count", useUnmergedTree = true).assertDoesNotExist()
            assertEquals("count", editableText("component-param-name:count"))

            onNodeWithTag("component-param-name:count").performTextReplacement("amount")
            waitForIdle()
            onNodeWithTag("component-param-overflow:count").performClick()
            waitForIdle()
            onNodeWithTag("component-param-dirty-block:count").assertIsDisplayed()
            onNodeWithTag("component-param-remove:count").assertIsNotEnabled()
            onNodeWithTag("component-param-up:count").assertIsNotEnabled()
        }

    @Test
    fun `the collapsed row overflow removes and moves without expanding`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()
            onNodeWithTag("component-param-name:count", useUnmergedTree = true).assertDoesNotExist()

            onNodeWithTag("component-param-overflow:count", useUnmergedTree = true).performClick()
            waitForIdle()
            onNodeWithTag("component-param-up:count").performClick()
            waitForIdle()
            assertEquals(listOf("count", "label"), paramNames(session), "collapsed move did not reorder")

            onNodeWithTag("component-param-overflow:count", useUnmergedTree = true).performClick()
            waitForIdle()
            onNodeWithTag("component-param-remove:count").performClick()
            waitForIdle()
            assertEquals(listOf("label"), paramNames(session), "collapsed remove did not drop the param")
        }

    /** A document declaring Hero and Badge over two detached bodies, with no instances. */
    private fun twoDeclSession(): EditorSession {
        val heroBody =
            dev.rotalex.lutter.model.ids
                .NodeId("n_hero_body")
        val badgeBody =
            dev.rotalex.lutter.model.ids
                .NodeId("n_badge_body")
        val badgeId = ComponentDeclId("Badge")
        val table =
            NodeTable.EMPTY
                .with(Node(id = ROOT, type = PANEL, slots = mapOf(CHILDREN to listOf(LEAF))))
                .with(Node(id = LEAF, type = LABEL, props = mapOf(TEXT to HELLO)))
                .with(Node(id = heroBody, type = LABEL, props = mapOf(TEXT to HELLO)))
                .with(Node(id = badgeBody, type = LABEL, props = mapOf(TEXT to HELLO)))
        val document =
            UiDocument(
                meta = DocumentMeta("TwoDecl"),
                app = AppSpec("com.example.editor", HOME),
                pages = mapOf(HOME to Page(id = HOME, name = "Home", route = "/home", root = ROOT)),
                components =
                    mapOf(
                        heroId to
                            ComponentDecl(
                                id = heroId,
                                name = "Hero",
                                params = listOf(ParamDecl(ParamName("label"), TypeRef.Str, required = true)),
                                slots = emptyList(),
                                root = heroBody,
                            ),
                        badgeId to
                            ComponentDecl(
                                id = badgeId,
                                name = "Badge",
                                params = listOf(ParamDecl(ParamName("shade"), TypeRef.Color, required = true)),
                                slots = emptyList(),
                                root = badgeBody,
                            ),
                    ),
                nodes = table,
            )
        return session(document = document)
    }

    @Test
    fun `a dirty draft survives switching the selected declaration`() =
        runComposeUiTest {
            val schema = editorSchema()
            val session = twoDeclSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()
            onNodeWithTag("component-row:Hero").performClick()
            waitForIdle()
            onNodeWithTag("component-param-row:label").performClick()
            waitForIdle()
            onNodeWithTag("component-param-name:label").performTextReplacement("title")
            waitForIdle()

            onNodeWithTag("component-row:Badge").performClick()
            waitForIdle()
            onNodeWithTag("component-row:Hero").performClick()
            waitForIdle()
            onNodeWithTag("component-param-dirty:label", useUnmergedTree = true).assertIsDisplayed()

            onNodeWithTag("component-param-row:label").performClick()
            waitForIdle()
            assertEquals("title", editableText("component-param-name:label"))
            onNodeWithTag("component-param-apply:label").assertIsDisplayed()
        }

    @Test
    fun `a dirty draft survives renaming its declaration`() =
        runComposeUiTest {
            val schema = editorSchema()
            val session = twoDeclSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()
            onNodeWithTag("component-row:Hero").performClick()
            waitForIdle()
            onNodeWithTag("component-param-row:label").performClick()
            waitForIdle()
            onNodeWithTag("component-param-name:label").performTextReplacement("title")
            waitForIdle()

            onNodeWithTag("component-name-field").performTextReplacement("Hero2")
            waitForIdle()
            onNodeWithTag("component-rename").performClick()
            waitForIdle()
            onNodeWithTag("component-row:Hero2").assertIsDisplayed()
            onNodeWithTag("component-param-dirty:label", useUnmergedTree = true).assertIsDisplayed()

            onNodeWithTag("component-param-row:label").performClick()
            waitForIdle()
            assertEquals("title", editableText("component-param-name:label"))
        }

    @Test
    fun `closing with a dirty draft asks before discarding it`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

            setContent {
                LutterTheme {
                    Surface(Modifier.size(1400.dp, 850.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()
            onNodeWithTag("component-param-row:label").performClick()
            waitForIdle()
            onNodeWithTag("component-param-name:label").performTextReplacement("title")
            waitForIdle()

            onNodeWithTag("component-editor-close").performClick()
            waitForIdle()
            onNodeWithTag("component-discard-prompt").assertIsDisplayed()
            onNodeWithTag("component-row:Hero").assertIsDisplayed()

            onNodeWithTag("component-discard-keep").performClick()
            waitForIdle()
            assertEquals("title", editableText("component-param-name:label"))

            onNodeWithTag("component-editor-close").performClick()
            waitForIdle()
            onNodeWithTag("component-discard-confirm").performClick()
            waitForIdle()
            onNodeWithTag("component-row:Hero").assertDoesNotExist()
            assertEquals(listOf("label", "count"), paramNames(session), "the discarded draft was applied")
        }

    @Test
    fun `the compact sheet guards closing and its overflow target is at least 48dp`() =
        runComposeUiTest {
            val schema = editorSchema()
            val (session, _) = authoredSession()
            val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
            var density: Float = 1f

            setContent {
                density = LocalDensity.current.density
                LutterTheme {
                    Surface(Modifier.size(390.dp, 700.dp)) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    }
                }
            }

            openComponentsDialog()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("component-param-row:label"))
            onNodeWithTag("component-param-overflow:label")
                .fetchSemanticsNode()
                .boundsInRoot
                .let {
                    assertTrue(
                        it.height / density >= 48f,
                        "the collapsed overflow target is ${it.height / density}dp high",
                    )
                }
            onNodeWithTag("component-param-row:label").performClick()
            waitForIdle()
            onNodeWithTag("component-param-name:label").performTextReplacement("title")
            waitForIdle()

            onNodeWithTag("component-editor-close").performClick()
            waitForIdle()
            onNodeWithTag("component-discard-prompt").assertIsDisplayed()

            onNodeWithTag("component-discard-keep").performClick()
            waitForIdle()
            assertEquals("title", editableText("component-param-name:label"))
        }

    private fun androidx.compose.ui.test.ComposeUiTest.openCompactSheetWithDirtyDraft(
        backDispatcher: NavigationEventDispatcher? = null,
    ) {
        val schema = editorSchema()
        val (session, _) = authoredSession()
        val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })

        setContent {
            LutterTheme {
                Surface(Modifier.size(390.dp, 700.dp)) {
                    if (backDispatcher == null) {
                        EditorShell(session, preview, fakeRuntime(schema), save = null)
                    } else {
                        CompositionLocalProvider(
                            LocalNavigationEventDispatcherOwner provides
                                object : NavigationEventDispatcherOwner {
                                    override val navigationEventDispatcher: NavigationEventDispatcher =
                                        backDispatcher
                                },
                        ) {
                            EditorShell(session, preview, fakeRuntime(schema), save = null)
                        }
                    }
                }
            }
        }

        openComponentsDialog()
        onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("component-param-row:label"))
        onNodeWithTag("component-param-row:label").performClick()
        waitForIdle()
        onNodeWithTag("component-param-name:label").performTextReplacement("title")
        waitForIdle()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.assertKeepEditingRestoresSheet() {
        onNodeWithTag("component-discard-prompt").assertIsDisplayed()
        onNodeWithTag("component-discard-keep").performClick()
        waitForIdle()
        onNodeWithTag("component-editor-sheet").assertIsDisplayed()
        onNodeWithTag("component-param-name:label").assertIsDisplayed()
        onNodeWithTag("component-param-dirty:label", useUnmergedTree = true).assertIsDisplayed()
        assertEquals("title", editableText("component-param-name:label"))
    }

    @Test
    fun `swiping the compact sheet down with a dirty draft asks first and keep editing restores it`() =
        runComposeUiTest {
            openCompactSheetWithDirtyDraft()

            val sheetBounds =
                onNodeWithTag("component-editor-sheet").fetchSemanticsNode().boundsInRoot
            onNodeWithTag("component-editor-sheet").performTouchInput {
                down(Offset(center.x, 20f))
                advanceEventTime(50)
                moveBy(Offset(0f, sheetBounds.height * 0.6f))
                advanceEventTime(50)
                up()
            }
            waitForIdle()

            assertKeepEditingRestoresSheet()
        }

    @Test
    fun `tapping the scrim with a dirty draft asks first and keep editing restores it`() =
        runComposeUiTest {
            openCompactSheetWithDirtyDraft()

            val closeBounds =
                onNodeWithTag("component-editor-close").fetchSemanticsNode().boundsInRoot
            onAllNodes(isRoot())[1].performTouchInput { click(Offset(closeBounds.center.x, 2f)) }
            waitForIdle()

            assertKeepEditingRestoresSheet()
        }

    @Test
    fun `pressing back with a dirty draft asks first and keep editing restores it`() =
        runComposeUiTest {
            val dispatcher = NavigationEventDispatcher()
            openCompactSheetWithDirtyDraft(dispatcher)

            val backEvent =
                NavigationEvent(
                    touchX = 0f,
                    touchY = 0f,
                    progress = 1f,
                    swipeEdge = NavigationEvent.EDGE_LEFT,
                )
            val input = DirectNavigationEventInput(backEvent)
            dispatcher.addInput(input)
            input.dispatchOnBackStarted(backEvent)
            input.dispatchOnBackCompleted(backEvent)
            waitForIdle()

            assertKeepEditingRestoresSheet()
        }
}
