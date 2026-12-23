package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.ui.InspectorPane
import dev.rotalex.lutter.model.doc.ModifierEntry
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.EditorHints
import dev.rotalex.lutter.schema.component.EmitCase
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.component
import dev.rotalex.lutter.schema.component.componentSpec
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierEmit
import dev.rotalex.lutter.schema.modifier.ModifierMetadata
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.modifier.modifier
import dev.rotalex.lutter.schema.types.IconSet
import dev.rotalex.lutter.schema.types.TypeSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The modifier catalog and chain rows rendered: add (immediate and through the seeded form),
 * cancel writing nothing, an invalid form refusing inline, padding shapes writing exactly
 * their arguments, index-addressed duplicate handling, drag reorder committing once, an
 * unknown entry behind its warning, and the Dialog that offers nothing — at desktop width
 * and inside a compact 400x800dp box with 48dp targets.
 */
@OptIn(ExperimentalTestApi::class)
class ModifierCatalogUiTest {
    private val padding = ModifierType("layout.padding")
    private val fillMaxSize = ModifierType("layout.fillMaxSize")
    private val fillMaxWidth = ModifierType("layout.fillMaxWidth")

    private fun sessionWith(
        modifiers: List<ModifierEntry> = emptyList(),
        leafType: String = "m3.Text",
    ): EditorSession {
        val leaf =
            Node(
                id = LEAF,
                type = ComponentType(leafType),
                props = mapOf(TEXT to HELLO),
                modifiers = modifiers,
            )
        val session = session(document = editorDocument(leaf = leaf), schema = BuiltinEngine.schema())
        session.select(EditorSelection.Node(LEAF))
        return session
    }

    private fun chain(session: EditorSession): List<ModifierEntry> =
        session.document.nodes
            .require(LEAF)
            .modifiers

    private fun paddingEntry(dp: Float) = ModifierEntry(padding, mapOf(ALL to PropertyValue.Const(Value.Dp(dp))))

    @Test
    fun `a no-argument modifier adds from the catalog in one undo step`() =
        runComposeUiTest {
            val session = sessionWith()
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("modifier-add").assertIsDisplayed()
            onNodeWithTag("modifier-add").performClick()
            waitForIdle()
            onNodeWithText("layout").assertExists()
            onNodeWithText("decoration").assertExists()
            onNodeWithTag("modifier-catalog:layout.fillMaxSize").performClick()
            waitForIdle()

            assertEquals(listOf(ModifierEntry(fillMaxSize, emptyMap())), chain(session))
            onNodeWithTag("modifier:0:layout.fillMaxSize").assertExists()

            assertTrue(session.undo())
            assertTrue(chain(session).isEmpty())
        }

    @Test
    fun `catalog search shows an explicit empty state`() =
        runComposeUiTest {
            val session = sessionWith()
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("modifier-add").performClick()
            waitForIdle()
            onNodeWithTag("modifier-search").performTextInput("zzzqqq")
            waitForIdle()

            onNodeWithText("No modifiers match", substring = true).assertIsDisplayed()
            assertTrue(chain(session).isEmpty())
        }

    @Test
    fun `the add form writes the typed width in one command`() =
        runComposeUiTest {
            val session = sessionWith()
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("modifier-add").performClick()
            waitForIdle()
            onNodeWithTag("modifier-search").performTextInput("layout.width")
            waitForIdle()
            onNodeWithTag("modifier-catalog:layout.width").performClick()
            waitForIdle()
            onNodeWithTag("modifier-form-control:width").performTextReplacement("42.dp")
            onNodeWithTag("modifier-form-control:width").performImeAction()
            waitForIdle()
            onNodeWithTag("modifier-form-add", useUnmergedTree = true).performClick()
            waitForIdle()

            assertEquals(
                listOf(
                    ModifierEntry(
                        ModifierType("layout.width"),
                        mapOf(PropertyKey("width") to PropertyValue.Const(Value.Dp(42f))),
                    ),
                ),
                chain(session),
            )
        }

    @Test
    fun `cancelling the add form writes nothing`() =
        runComposeUiTest {
            val session = sessionWith()
            val before = session.document
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("modifier-add").performClick()
            waitForIdle()
            onNodeWithTag("modifier-search").performTextInput("layout.size")
            waitForIdle()
            onNodeWithTag("modifier-catalog:layout.size").performClick()
            waitForIdle()
            onNodeWithTag("modifier-form-cancel").performClick()
            waitForIdle()

            onNodeWithTag("modifier-search").assertIsDisplayed()
            assertEquals(before, session.document)
        }

    @Test
    fun `an invalid number in the form refuses inline and writes nothing`() =
        runComposeUiTest {
            val session = sessionWith()
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("modifier-add").performClick()
            waitForIdle()
            onNodeWithTag("modifier-search").performTextInput("layout.size")
            waitForIdle()
            onNodeWithTag("modifier-catalog:layout.size").performClick()
            waitForIdle()
            onNodeWithTag("modifier-form-control:width").performTextReplacement("abc")
            onNodeWithTag("modifier-form-control:width").performImeAction()
            waitForIdle()
            onNodeWithTag("modifier-form-add", useUnmergedTree = true).performClick()
            waitForIdle()

            onNodeWithText("Not a number", substring = true).assertIsDisplayed()
            assertTrue(chain(session).isEmpty())
        }

    @Test
    fun `the padding form writes exactly the chosen shape`() =
        runComposeUiTest {
            val session = sessionWith()
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("modifier-add").performClick()
            waitForIdle()
            onNodeWithTag("modifier-search").performTextInput("layout.padding")
            waitForIdle()
            onNodeWithTag("modifier-catalog:layout.padding").performClick()
            waitForIdle()
            onNodeWithTag("modifier-form-control:all").assertIsDisplayed()

            onNodeWithText("Horizontal").performClick()
            waitForIdle()
            onNodeWithTag("modifier-form-control:horizontal").performTextReplacement("20.dp")
            onNodeWithTag("modifier-form-control:horizontal").performImeAction()
            waitForIdle()
            onNodeWithTag("modifier-form-add", useUnmergedTree = true).performClick()
            waitForIdle()

            assertEquals(
                listOf(
                    ModifierEntry(
                        padding,
                        mapOf(PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(20f))),
                    ),
                ),
                chain(session),
            )
        }

    @Test
    fun `the second duplicate edits removes and duplicates by menu without touching the first`() =
        runComposeUiTest {
            val session = sessionWith(listOf(paddingEntry(8f), paddingEntry(16f)))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("modifier:0:layout.padding").assertExists()
            onNodeWithTag("modifier:1:layout.padding").assertExists()

            onRoot().performScrollToNode(hasTestTag("modifier:1:layout.padding-control:all"))
            waitForIdle()
            onNodeWithTag(
                "modifier:1:layout.padding-control:all",
                useUnmergedTree = true,
            ).performTextReplacement("24.dp")
            onAllNodesWithText("Padding")[0].performClick()
            waitForIdle()
            assertEquals(PropertyValue.Const(Value.Dp(8f)), chain(session)[0].args[ALL])
            assertEquals(PropertyValue.Const(Value.Dp(24f)), chain(session)[1].args[ALL])

            onRoot().performScrollToNode(hasTestTag("modifier-menu:0:layout.padding"))
            waitForIdle()
            onNodeWithTag("modifier-menu:0:layout.padding").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("Duplicate").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Duplicate").performClick()
            waitForIdle()
            assertEquals(3, chain(session).size)
            assertEquals(chain(session)[0], chain(session)[1])

            onRoot().performScrollToNode(hasTestTag("modifier-menu:2:layout.padding"))
            waitForIdle()
            onNodeWithTag("modifier-menu:2:layout.padding").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("Remove").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Remove").performClick()
            waitForIdle()
            assertEquals(listOf(paddingEntry(8f), paddingEntry(8f)), chain(session))
        }

    @Test
    fun `menu move and drag reorder change order only`() =
        runComposeUiTest {
            val session =
                sessionWith(
                    listOf(
                        paddingEntry(8f),
                        ModifierEntry(fillMaxWidth, emptyMap()),
                    ),
                )
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("modifier-menu:0:layout.padding"))
            waitForIdle()
            onNodeWithTag("modifier-menu:0:layout.padding").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("Move down").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Move down").performClick()
            waitForIdle()
            assertEquals(fillMaxWidth, chain(session)[0].type)
            assertEquals(padding, chain(session)[1].type)

            onNodeWithTag("modifier-drag:0:layout.fillMaxWidth").performTouchInput {
                down(center)
                advanceEventTime(100)
                moveBy(Offset(0f, 60f))
                advanceEventTime(100)
                moveBy(Offset(0f, 60f))
                advanceEventTime(100)
                moveBy(Offset(0f, 60f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()
            assertEquals(padding, chain(session)[0].type)
            assertEquals(fillMaxWidth, chain(session)[1].type)
        }

    @Test
    fun `an unknown entry shows its warning and keeps its menu operations`() =
        runComposeUiTest {
            val unknown =
                ModifierEntry(
                    ModifierType("plugin.customGlow"),
                    mapOf(PropertyKey("strength") to PropertyValue.Const(Value.Int32(3))),
                )
            val session = sessionWith(listOf(unknown))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("modifier:0:plugin.customGlow").assertExists()
            onNodeWithText("Not in the installed catalog", substring = true).assertExists()

            onRoot().performScrollToNode(hasTestTag("modifier-menu:0:plugin.customGlow"))
            waitForIdle()
            onNodeWithTag("modifier-menu:0:plugin.customGlow").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("Remove").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Remove").performClick()
            waitForIdle()
            assertTrue(chain(session).isEmpty())
        }

    @Test
    fun `a Dialog disables the add button with its reason inline`() =
        runComposeUiTest {
            val session = sessionWith(leafType = "m3.Dialog")
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("modifier-add").assertIsNotEnabled()
            onNodeWithText("This component does not accept modifiers").assertIsDisplayed()
            assertTrue(chain(session).isEmpty())
        }

    @Test
    fun `picking a resource for a modifier argument writes the chain and never the node props`() =
        runComposeUiTest {
            val hero = ResourceDecl(ResourceId("r_hero"), "Hero", ResourceKind.Image, emptyList())
            val paddingEntry =
                ModifierEntry(
                    padding,
                    mapOf(PropertyKey("all") to PropertyValue.Const(Value.Dp(8f))),
                )
            val session =
                sessionWith(
                    modifiers = listOf(paddingEntry),
                    leafType = "m3.Image",
                )
            val withResources =
                session.document.copy(resources = mapOf(hero.id to hero))
            val resourceSession = EditorSession.open(withResources, BuiltinEngine.schema())
            resourceSession.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(resourceSession, resourceSession.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("modifier:0:layout.padding"))
            waitForIdle()
            onNodeWithText("Resource").performClick()
            waitForIdle()
            onNodeWithTag("resource-option:source:r_hero").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Ref(dev.rotalex.lutter.model.type.RefKind.Resource, "r_hero")),
                resourceSession.document.nodes
                    .require(LEAF)
                    .props[PropertyKey("source")],
            )
            assertEquals(
                PropertyValue.Const(Value.Dp(8f)),
                chain(resourceSession)[0].args[PropertyKey("all")],
                "the modifier chain is untouched by a node-property resource pick",
            )
            assertEquals(
                PropertyValue.Const(Value.Dp(8f)),
                chain(resourceSession)[0].args[PropertyKey("all")],
                "the modifier chain itself is untouched by the node-property pick",
            )
            assertTrue(chain(resourceSession).size == 1)
        }

    @Test
    fun `padding shape editing writes exactly the chosen shape including a seeded axis`() =
        runComposeUiTest {
            val session =
                sessionWith(
                    listOf(
                        ModifierEntry(
                            padding,
                            mapOf(PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(20f))),
                        ),
                    ),
                )
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("modifier:0:layout.padding"))
            waitForIdle()
            onNodeWithText("Horizontal + Vertical").performClick()
            waitForIdle()
            onNodeWithTag("modifier:0:layout.padding:vertical").performClick()
            waitForIdle()

            assertEquals(
                mapOf(
                    PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(20f)),
                    PropertyKey("vertical") to PropertyValue.Const(Value.Dp(20f)),
                ),
                chain(session).single().args,
            )
        }

    @Test
    fun `dragging after switching selection reorders only the new node's chain`() =
        runComposeUiTest {
            val otherId =
                dev.rotalex.lutter.model.ids
                    .NodeId("n_other")
            val chainA =
                listOf(
                    paddingEntry(8f),
                    ModifierEntry(fillMaxWidth, emptyMap()),
                )
            val chainB =
                listOf(
                    ModifierEntry(fillMaxWidth, emptyMap()),
                    paddingEntry(24f),
                )
            val document =
                editorDocument(
                    leaf =
                        Node(
                            id = LEAF,
                            type = ComponentType("m3.Text"),
                            props = mapOf(TEXT to HELLO),
                            modifiers = chainA,
                        ),
                )
            val withOther =
                document.copy(
                    nodes =
                        document.nodes
                            .with(
                                Node(
                                    id = otherId,
                                    type = ComponentType("m3.Text"),
                                    props = mapOf(TEXT to HELLO),
                                    modifiers = chainB,
                                ),
                            ),
                )
            val session = EditorSession.open(withOther, BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }
            waitForIdle()

            session.select(EditorSelection.Node(otherId))
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithTag("modifier:0:layout.fillMaxWidth").fetchSemanticsNodes().isNotEmpty()
            }
            onRoot().performScrollToNode(hasTestTag("modifier:0:layout.fillMaxWidth"))
            waitForIdle()
            onNodeWithTag("modifier:0:layout.fillMaxWidth").assertExists()
            waitForIdle()
            onNodeWithTag("modifier-drag:0:layout.fillMaxWidth").performTouchInput {
                down(center)
                advanceEventTime(100)
                moveBy(Offset(0f, 60f))
                advanceEventTime(100)
                moveBy(Offset(0f, 60f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()

            assertEquals(
                chainA,
                session.document.nodes
                    .require(LEAF)
                    .modifiers,
                "node A untouched",
            )
            assertEquals(
                listOf(paddingEntry(24f), ModifierEntry(fillMaxWidth, emptyMap())),
                session.document.nodes
                    .require(otherId)
                    .modifiers,
                "node B reordered",
            )
            assertTrue(session.undo())
            assertEquals(
                chainB,
                session.document.nodes
                    .require(otherId)
                    .modifiers,
            )
        }

    @Test
    fun `duplicate of an entry illegal in this scope is disabled with its reason`() =
        runComposeUiTest {
            val session =
                sessionWith(
                    listOf(
                        ModifierEntry(
                            dev.rotalex.lutter.model.ids
                                .ModifierType("layout.weight"),
                            mapOf(PropertyKey("weight") to PropertyValue.Const(Value.Float32(2f))),
                        ),
                    ),
                )
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("modifier-menu:0:layout.weight"))
            waitForIdle()
            onNodeWithTag("modifier-menu:0:layout.weight").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) { onAllNodesWithText("Duplicate").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Duplicate").assertIsNotEnabled()
            onNodeWithText("Needs a Row", substring = true).assertExists()
        }

    @Test
    fun `the add form shows the picked icon and resource before adding`() =
        runComposeUiTest {
            val schema =
                Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
                    component(
                        componentSpec(LABEL, 1) {
                            metadata("Label", Category.Basic)
                            property(prop<String>(TEXT.value, TypeRef.Str, required = true))
                            intrinsic()
                        },
                    )
                    modifier(
                        ModifierSpec(
                            type = ModifierType("test.withIcon"),
                            metadata = ModifierMetadata("With icon"),
                            params =
                                listOf(
                                    prop<Value>(
                                        "icon",
                                        TypeRef.Icon("material"),
                                        required = true,
                                        editor = EditorHints.IconPicker,
                                    ),
                                ),
                            emit =
                                ModifierEmit(
                                    KotlinSymbol("androidx.compose.ui", "Icon"),
                                    listOf(EmitCase(setOf(PropertyKey("icon")), "Icon({icon})")),
                                ),
                        ),
                    )
                    modifier(
                        ModifierSpec(
                            type = ModifierType("test.withResource"),
                            metadata = ModifierMetadata("With resource"),
                            params =
                                listOf(
                                    prop<Value>(
                                        "image",
                                        TypeRef.Str,
                                        required = true,
                                        resourceKind = ResourceKind.Image,
                                        editor = EditorHints.ResourcePicker,
                                    ),
                                ),
                            emit =
                                ModifierEmit(
                                    KotlinSymbol("androidx.compose.ui", "Image"),
                                    listOf(EmitCase(setOf(PropertyKey("image")), "Image({image})")),
                                ),
                        ),
                    )
                    iconSet(
                        IconSet(
                            "material",
                            mapOf(
                                "home" to KotlinSymbol("androidx.compose.material.icons.filled", "Home"),
                                "search" to KotlinSymbol("androidx.compose.material.icons.filled", "Search"),
                            ),
                        ),
                    )
                }
            val hero = ResourceDecl(ResourceId("r_hero"), "Hero", ResourceKind.Image, emptyList())
            val session =
                session(
                    document =
                        editorDocument(
                            leaf = Node(id = LEAF, type = LABEL, props = mapOf(TEXT to HELLO)),
                        ).copy(resources = mapOf(hero.id to hero)),
                    schema = schema,
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("modifier-add").performClick()
            waitForIdle()
            onNodeWithTag("modifier-search").performTextInput("test.withIcon")
            waitForIdle()
            onNodeWithTag("modifier-catalog:test.withIcon").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithTag("modifier-form-control:icon", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            onNode(
                hasScrollAction() and hasAnyDescendant(hasTestTag("modifier-form-control:icon")),
                useUnmergedTree = true,
            ).performScrollToNode(hasTestTag("modifier-form-control:icon"))
            waitForIdle()
            onNodeWithTag("modifier-form-control:icon", useUnmergedTree = true).performTextInput("search")
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithContentDescription("search", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            onAllNodes(
                hasScrollAction() and hasAnyDescendant(hasContentDescription("search")),
                useUnmergedTree = true,
            )[0].performScrollToNode(hasContentDescription("search"))
            waitForIdle()
            // The cell carries the click and the selection; its glyph child shares the description.
            onAllNodesWithContentDescription("search", useUnmergedTree = true)[0].performClick()
            waitForIdle()
            onAllNodesWithContentDescription("search", useUnmergedTree = true)[0].assertIsDisplayed()
            onAllNodesWithContentDescription("search", useUnmergedTree = true)[0].assertIsSelected()
            assertTrue(chain(session).isEmpty(), "the picked icon is buffered in the form only until Add")
            assertTrue(session.undo() == false, "picking the icon writes no command")
            onNodeWithTag("modifier-form-add", useUnmergedTree = true).performClick()
            waitForIdle()
            assertEquals(
                listOf(
                    ModifierEntry(
                        ModifierType("test.withIcon"),
                        mapOf(
                            PropertyKey("icon") to
                                PropertyValue.Const(Value.Icon("material", "search")),
                        ),
                    ),
                ),
                chain(session),
            )

            onNodeWithTag("modifier-add").performClick()
            waitForIdle()
            onNodeWithTag("modifier-search").performTextInput("test.withResource")
            waitForIdle()
            onNodeWithTag("modifier-catalog:test.withResource").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithTag("inspector-mode:image", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            onNodeWithText("Resource", useUnmergedTree = true).performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithTag("resource-option:image:r_hero", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            onNodeWithTag("resource-option:image:r_hero", useUnmergedTree = true).performClick()
            waitForIdle()
            onNodeWithContentDescription("Selected", useUnmergedTree = true).assertExists()
            assertEquals(1, chain(session).size, "the picked resource is buffered in the form only until Add")
            onNodeWithTag("modifier-form-add", useUnmergedTree = true).performClick()
            waitForIdle()
            assertEquals(
                ModifierEntry(
                    ModifierType("test.withResource"),
                    mapOf(
                        PropertyKey("image") to
                            PropertyValue.Const(Value.Ref(RefKind.Resource, "r_hero")),
                    ),
                ),
                chain(session)[1],
            )
        }

    @Test
    fun `the add form alignment grid pick adds the picked variant`() =
        runComposeUiTest {
            val leaf =
                Node(
                    id = LEAF,
                    type = ComponentType("m3.Text"),
                    props = mapOf(TEXT to HELLO),
                )
            val session =
                session(
                    document = editorDocument(rootType = ComponentType("core.Row"), leaf = leaf),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent {
                MaterialTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        InspectorPane(session, session.selection.value)
                    }
                }
            }

            onNodeWithTag("modifier-add").performClick()
            waitForIdle()
            onNodeWithTag("modifier-search").performTextInput("layout.align")
            waitForIdle()
            onNodeWithTag("modifier-catalog:layout.align").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithContentDescription("BottomLeft", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            onNode(
                hasScrollAction() and hasAnyDescendant(hasContentDescription("BottomLeft")),
                useUnmergedTree = true,
            ).performScrollToNode(hasContentDescription("BottomLeft"))
            waitForIdle()
            onNodeWithContentDescription("BottomLeft", useUnmergedTree = true).performClick()
            waitForIdle()
            onNodeWithTag("modifier-form-add", useUnmergedTree = true).performClick()
            waitForIdle()
            assertEquals(
                listOf(
                    ModifierEntry(
                        ModifierType("layout.align"),
                        mapOf(
                            PropertyKey("alignment") to
                                PropertyValue.Const(Value.Enum("BottomLeft")),
                        ),
                    ),
                ),
                chain(session),
            )
        }

    @Test
    fun `shape state does not leak between nodes with the same index and axes`() =
        runComposeUiTest {
            val otherId =
                dev.rotalex.lutter.model.ids
                    .NodeId("n_other")
            val docA =
                editorDocument(
                    leaf =
                        Node(
                            id = LEAF,
                            type = ComponentType("m3.Text"),
                            props = mapOf(TEXT to HELLO),
                            modifiers =
                                listOf(
                                    ModifierEntry(
                                        padding,
                                        mapOf(PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(3f))),
                                    ),
                                ),
                        ),
                )
            val withOther =
                docA.copy(
                    nodes =
                        docA.nodes.with(
                            Node(
                                id = otherId,
                                type = ComponentType("m3.Text"),
                                props = mapOf(TEXT to HELLO),
                                modifiers =
                                    listOf(
                                        ModifierEntry(
                                            padding,
                                            mapOf(PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(9f))),
                                        ),
                                    ),
                            ),
                        ),
                )
            val session = EditorSession.open(withOther, BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }
            waitForIdle()
            onRoot().performScrollToNode(hasTestTag("modifier:0:layout.padding"))
            waitForIdle()
            onNodeWithText("Horizontal + Vertical").performClick()
            waitForIdle()
            session.select(EditorSelection.Node(otherId))
            waitForIdle()
            onRoot().performScrollToNode(hasTestTag("modifier:0:layout.padding"))
            waitForIdle()
            // The other node still shows its own implied shape (Horizontal alone), not H+V leaked from LEAF.
            onNodeWithTag("modifier:0:layout.padding:vertical-control:vertical").assertDoesNotExist()
            assertEquals(
                mapOf(PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(9f))),
                session.document.nodes
                    .require(otherId)
                    .modifiers
                    .single()
                    .args,
            )
        }

    @Test
    fun `a cleared buffer field stays cleared in the form`() =
        runComposeUiTest {
            val session = sessionWith()
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("modifier-add").performClick()
            waitForIdle()
            onNodeWithTag("modifier-search").performTextInput("layout.width")
            waitForIdle()
            onNodeWithTag("modifier-catalog:layout.width").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithTag("modifier-form-control:width", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            onNodeWithTag("modifier-form-control:width", useUnmergedTree = true).performTextReplacement("")
            onNodeWithTag("modifier-form-control:width", useUnmergedTree = true).performImeAction()
            waitForIdle()
            onNodeWithTag("modifier-form-add", useUnmergedTree = true).performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("width is required", substring = true, useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            assertTrue(chain(session).isEmpty(), "invalid add dispatches zero commands")
            assertTrue(session.undo() == false, "invalid add pushes no undo entry")
        }

    @Test
    fun `a wrong variant in a typed parameter blocks editing with zero commands`() =
        runComposeUiTest {
            val seeded =
                listOf(
                    ModifierEntry(
                        ModifierType("layout.align"),
                        mapOf(
                            PropertyKey("alignment") to PropertyValue.Const(Value.Enum("Center")),
                        ),
                    ),
                )
            val session = sessionWith(modifiers = seeded)
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("modifier:0:layout.align-menu:alignment"))
            waitForIdle()
            onNodeWithTag("modifier:0:layout.align-menu:alignment").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Edit as expression").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Edit as expression").performClick()
            waitForIdle()
            onNodeWithTag("modifier:0:layout.align:alignment-control:alignment")
                .performTextReplacement("\"BottomLeft\"")
            onNodeWithTag("modifier:0:layout.align:alignment-control:alignment").performImeAction()
            waitForIdle()
            onNodeWithText("alignment has the wrong kind of value").assertExists()
            assertEquals(seeded, chain(session), "wrong-variant edit writes nothing")
            assertTrue(session.undo() == false, "wrong-variant edit pushes no undo entry")
        }

    @Test
    fun `catalog and chain targets stay at least 48dp at compact width`() =
        runComposeUiTest {
            var density = Density(1f)
            val session = sessionWith()
            setContent {
                density = LocalDensity.current
                MaterialTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        InspectorPane(session, session.selection.value)
                    }
                }
            }

            val addButton = onNodeWithTag("modifier-add").fetchSemanticsNode()
            assertTrue(
                addButton.boundsInRoot.height >= 48f * density.density,
                "add button is ${(addButton.boundsInRoot.height / density.density)}dp tall",
            )

            onNodeWithTag("modifier-add").performClick()
            waitForIdle()
            onNodeWithTag("modifier-search").performTextInput("pad")
            waitForIdle()
            val entry = onNodeWithTag("modifier-catalog:layout.padding").fetchSemanticsNode()
            assertTrue(
                entry.boundsInRoot.height >= 48f * density.density,
                "catalog entry is ${(entry.boundsInRoot.height / density.density)}dp tall",
            )
            onNodeWithText("In chain", substring = true).assertDoesNotExist()
        }
}
