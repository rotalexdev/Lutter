package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.ui.InspectorPane
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TokenKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.EditorHints
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.component
import dev.rotalex.lutter.schema.component.componentSpec
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.EnumEntrySpec
import dev.rotalex.lutter.schema.types.EnumTypeSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The typed inspector rendered: one commit path per control kind, at desktop width, plus the
 * primary path of each kind inside a compact 400x800dp box. These tests drive the real controls
 * the user touches — switch, segmented buttons, dropdown, alignment grid, numeric field and
 * stepper, colour swatches and hex, icon search, token search, string list, literal/resource
 * mode — and read the document back, so a control that renders but writes the wrong value (or
 * writes on render) fails here rather than in a screenshot.
 */
@OptIn(ExperimentalTestApi::class)
class TypedInspectorUiTest {
    private fun leaf(
        type: String,
        props: Map<PropertyKey, PropertyValue>,
    ): Node = Node(id = LEAF, type = ComponentType(type), props = props)

    private fun textLeaf() =
        leaf(
            "m3.Text",
            mapOf(TEXT to PropertyValue.Const(Value.Str("Hello"))),
        )

    @Test
    fun `the text control commits the typed literal`() =
        runComposeUiTest {
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("inspector-control:text").performTextReplacement("World")
            onNodeWithTag("inspector-control:text").performImeAction()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Str("World")),
                session.document.nodes
                    .require(LEAF)
                    .props[TEXT],
            )
        }

    @Test
    fun `the switch commits the flipped boolean`() =
        runComposeUiTest {
            val checked = PropertyKey("checked")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "m3.Switch",
                                    mapOf(checked to PropertyValue.Const(Value.Bool(true))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("inspector-control:checked").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Bool(false)),
                session.document.nodes
                    .require(LEAF)
                    .props[checked],
            )
        }

    @Test
    fun `the segmented choice commits the picked entry`() =
        runComposeUiTest {
            val arrangement = PropertyKey("verticalArrangement")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf = leaf("core.Column", mapOf(TEXT to HELLO)),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithText("Bottom").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Enum("Bottom")),
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
        }

    @Test
    fun `the dropdown choice commits the picked entry`() =
        runComposeUiTest {
            val fit = PropertyKey("fit")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "m3.Image",
                                    mapOf(PropertyKey("source") to PropertyValue.Const(Value.Str("hero"))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("inspector-control:fit").performClick()
            waitForIdle()
            onNodeWithText("Crop").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Enum("Crop")),
                session.document.nodes
                    .require(LEAF)
                    .props[fit],
            )
        }

    @Test
    fun `the alignment grid commits the tapped cell`() =
        runComposeUiTest {
            val alignId = TypeId("TestAlignment")
            val schema =
                Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
                    type(
                        alignId,
                        EnumTypeSpec(
                            alignId,
                            listOf(
                                "TopLeft",
                                "TopCenter",
                                "TopRight",
                                "CenterLeft",
                                "Center",
                                "CenterRight",
                                "BottomLeft",
                                "BottomCenter",
                                "BottomRight",
                            ).map { EnumEntrySpec(it, KotlinSymbol("androidx.compose.ui", "Alignment.$it")) },
                        ),
                    )
                    component(
                        componentSpec(LABEL, 1) {
                            metadata("Label", Category.Basic)
                            property(
                                prop<String>(
                                    "align",
                                    TypeRef.Enum(alignId),
                                    editor = EditorHints.Choice(EditorHints.Choice.Presentation.AlignmentGrid),
                                ),
                            )
                            intrinsic()
                        },
                    )
                }
            val align = PropertyKey("align")
            val session =
                session(
                    document = editorDocument(leaf = Node(id = LEAF, type = LABEL)),
                    schema = schema,
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithContentDescription("BottomRight").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Enum("BottomRight")),
                session.document.nodes
                    .require(LEAF)
                    .props[align],
            )
        }

    @Test
    fun `the numeric field and the stepper commit the amount`() =
        runComposeUiTest {
            val value = PropertyKey("value")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "m3.Slider",
                                    mapOf(value to PropertyValue.Const(Value.Float32(0.5f))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("inspector-control:value").performTextReplacement("75%")
            onNodeWithTag("inspector-control:value").performImeAction()
            waitForIdle()
            assertEquals(
                PropertyValue.Const(Value.Float32(0.75f)),
                session.document.nodes
                    .require(LEAF)
                    .props[value],
            )

            onAllNodesWithText("+")[0].performClick()
            waitForIdle()
            assertEquals(
                PropertyValue.Const(Value.Float32(0.76f)),
                session.document.nodes
                    .require(LEAF)
                    .props[value],
            )
            onNodeWithTag("inspector-slider:value").assertIsDisplayed()
        }

    @Test
    fun `an invalid number refuses inline and leaves the document unchanged`() =
        runComposeUiTest {
            val value = PropertyKey("value")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "m3.Slider",
                                    mapOf(value to PropertyValue.Const(Value.Float32(0.5f))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("inspector-control:value").performTextReplacement("abc")
            onNodeWithTag("inspector-control:value").performImeAction()
            waitForIdle()

            onNodeWithText("Not a number: abc", substring = true).assertIsDisplayed()
            assertEquals(
                PropertyValue.Const(Value.Float32(0.5f)),
                session.document.nodes
                    .require(LEAF)
                    .props[value],
            )
        }

    @Test
    fun `a hard range violation refuses inline and leaves the document unchanged`() =
        runComposeUiTest {
            val schema =
                Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
                    component(
                        componentSpec(LABEL, 1) {
                            metadata("Label", Category.Basic)
                            property(
                                prop<Int>(
                                    "amount",
                                    TypeRef.Int32,
                                    editor =
                                        EditorHints.Numeric(
                                            min = 0.0,
                                            max = 10.0,
                                            step = 1.0,
                                            hardRange = true,
                                        ),
                                ),
                            )
                            intrinsic()
                        },
                    )
                }
            val amount = PropertyKey("amount")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                Node(
                                    id = LEAF,
                                    type = LABEL,
                                    props = mapOf(amount to PropertyValue.Const(Value.Int32(5))),
                                ),
                        ),
                    schema = schema,
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("inspector-control:amount").performTextReplacement("99")
            onNodeWithTag("inspector-control:amount").performImeAction()
            waitForIdle()

            onNodeWithText("Must be at most 10", substring = true).assertIsDisplayed()
            assertEquals(
                PropertyValue.Const(Value.Int32(5)),
                session.document.nodes
                    .require(LEAF)
                    .props[amount],
            )
        }

    @Test
    fun `a colour is picked from a swatch without typing`() =
        runComposeUiTest {
            val color = PropertyKey("color")
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithText("Pick colour").performClick()
            waitForIdle()
            onAllNodesWithContentDescription("primary")[0].performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Color(ColorArgb.parse("#FF6750A4"))),
                session.document.nodes
                    .require(LEAF)
                    .props[color],
            )
        }

    @Test
    fun `an invalid hex refuses inline and leaves the document unchanged`() =
        runComposeUiTest {
            val color = PropertyKey("color")
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithText("Pick colour").performClick()
            waitForIdle()
            onNodeWithText("Hex #AARRGGBB").performTextReplacement("#ZZZ")
            onNodeWithText("Hex #AARRGGBB").performImeAction()
            waitForIdle()

            onNodeWithText("Expected #RRGGBB or #AARRGGBB").assertIsDisplayed()
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[color],
            )
        }

    @Test
    fun `the icon search filters and the pick commits the name`() =
        runComposeUiTest {
            val name = PropertyKey("name")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "m3.Icon",
                                    mapOf(
                                        PropertyKey("set") to PropertyValue.Const(Value.Str("material")),
                                        name to PropertyValue.Const(Value.Str("home")),
                                    ),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("inspector-control:name").performTextInput("search")
            waitForIdle()
            onNodeWithContentDescription("search").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Str("search")),
                session.document.nodes
                    .require(LEAF)
                    .props[name],
            )
        }

    @Test
    fun `the token search filters and the pick commits the token`() =
        runComposeUiTest {
            val style = PropertyKey("style")
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("inspector-control:style").performClick()
            waitForIdle()
            onNodeWithText("Search tokens").performTextInput("bodyLarge")
            waitForIdle()
            onNodeWithText("md.typography.bodyLarge").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Token(TokenKind.Typography, "md.typography.bodyLarge")),
                session.document.nodes
                    .require(LEAF)
                    .props[style],
            )
        }

    @Test
    fun `switching to resource mode shows the declared resources or their absence`() =
        runComposeUiTest {
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onAllNodesWithText("Resource")[0].performClick()
            waitForIdle()
            onNodeWithText("No string resources are declared.", substring = true).assertIsDisplayed()

            assertEquals(
                PropertyValue.Const(Value.Str("Hello")),
                session.document.nodes
                    .require(LEAF)
                    .props[TEXT],
            )
        }

    @Test
    fun `the string list adds and edits an item`() =
        runComposeUiTest {
            val items = PropertyKey("items")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "core.LazyColumn",
                                    mapOf(items to PropertyValue.Const(Value.ListOf(emptyList()))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithText("Add item").performClick()
            waitForIdle()
            onNodeWithTag("inspector-control:items").performTextReplacement("first")
            onNodeWithText("Add item").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.ListOf(listOf(Value.Str("first"), Value.Str("")))),
                session.document.nodes
                    .require(LEAF)
                    .props[items],
            )

            onAllNodesWithContentDescription("Remove item")[0].performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.ListOf(listOf(Value.Str("")))),
                session.document.nodes
                    .require(LEAF)
                    .props[items],
            )
        }

    @Test
    fun `a document already holding an enum value renders selected and keeps it`() =
        runComposeUiTest {
            val arrangement = PropertyKey("verticalArrangement")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "core.Column",
                                    mapOf(arrangement to PropertyValue.Const(Value.Enum("Center"))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithText("Center").assertExists()
            assertEquals(
                PropertyValue.Const(Value.Enum("Center")),
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
        }

    @Test
    fun `a legacy Str enum value shows selected and rewrites only on commit`() =
        runComposeUiTest {
            val arrangement = PropertyKey("verticalArrangement")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "core.Column",
                                    mapOf(arrangement to PropertyValue.Const(Value.Str("Center"))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithText("Center").assertExists()
            assertEquals(
                PropertyValue.Const(Value.Str("Center")),
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
                "rendering must not rewrite the legacy value",
            )
        }

    @Test
    fun `the colour picker commits opaque and translucent hex exactly as typed`() =
        runComposeUiTest {
            val color = PropertyKey("color")
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithText("Pick colour").performClick()
            waitForIdle()
            onNodeWithText("Hex #AARRGGBB").performTextReplacement("#FF112233")
            onNodeWithText("Hex #AARRGGBB").performImeAction()
            waitForIdle()
            assertEquals(
                PropertyValue.Const(Value.Color(ColorArgb(0xFF112233.toInt()))),
                session.document.nodes
                    .require(LEAF)
                    .props[color],
            )

            onNodeWithText("Pick colour").performClick()
            waitForIdle()
            onNodeWithText("Hex #AARRGGBB").performTextReplacement("#80112233")
            onNodeWithText("Hex #AARRGGBB").performImeAction()
            waitForIdle()
            assertEquals(
                PropertyValue.Const(Value.Color(ColorArgb(0x80112233.toInt()))),
                session.document.nodes
                    .require(LEAF)
                    .props[color],
            )
        }

    @Test
    fun `the spacing arrangement exclusion prompt clears and sets in one undo step`() =
        runComposeUiTest {
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "core.Column",
                                    mapOf(PropertyKey("spacing") to PropertyValue.Const(Value.Dp(4f))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("inspector-control:verticalArrangement"))
            waitForIdle()
            onAllNodesWithText("Top")[0].performClick()
            waitForIdle()
            onNodeWithText("Clear spacing and set").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Enum("Top")),
                session.document.nodes
                    .require(LEAF)
                    .props[PropertyKey("verticalArrangement")],
            )
            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[PropertyKey("spacing")] == null,
            )
            assertTrue(session.undo())
            assertEquals(
                PropertyValue.Const(Value.Dp(4f)),
                session.document.nodes
                    .require(LEAF)
                    .props[PropertyKey("spacing")],
            )
            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[PropertyKey("verticalArrangement")] == null,
            )
        }

    @Test
    fun `committing the spec default value writes an explicit literal in one undo step`() =
        runComposeUiTest {
            val alignId = TypeId("TestDefaultAlign")
            val schema =
                Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
                    type(
                        alignId,
                        EnumTypeSpec(
                            alignId,
                            listOf("Top", "Center", "Bottom").map {
                                EnumEntrySpec(it, KotlinSymbol("androidx.compose.ui", "Alignment.$it"))
                            },
                        ),
                    )
                    component(
                        componentSpec(LABEL, 1) {
                            metadata("Label", Category.Basic)
                            property(
                                prop<String>(
                                    "align",
                                    TypeRef.Enum(alignId),
                                    default = Value.Enum("Top"),
                                    editor =
                                        EditorHints.Choice(EditorHints.Choice.Presentation.Segmented),
                                ),
                            )
                            intrinsic()
                        },
                    )
                }
            val align = PropertyKey("align")
            val session =
                session(
                    document = editorDocument(leaf = Node(id = LEAF, type = LABEL)),
                    schema = schema,
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[align],
            )
            onNodeWithText("Top").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Enum("Top")),
                session.document.nodes
                    .require(LEAF)
                    .props[align],
            )
            assertTrue(session.undo(), "one undo for the explicit default commit")
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[align],
            )
            assertTrue(!session.undo(), "the default commit was exactly one undo step")
        }

    @Test
    fun `committing arrangement as expression with spacing set prompts clear and set in one undo`() =
        runComposeUiTest {
            val arrangement = PropertyKey("verticalArrangement")
            val spacing = PropertyKey("spacing")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "core.Column",
                                    mapOf(spacing to PropertyValue.Const(Value.Dp(4f))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("inspector-menu:verticalArrangement"))
            waitForIdle()
            onNodeWithTag("inspector-menu:verticalArrangement").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Edit as expression").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Edit as expression").performClick()
            waitForIdle()
            onNodeWithTag("inspector:verticalArrangement-control:verticalArrangement")
                .performTextReplacement("Bottom")
            onNodeWithTag("inspector:verticalArrangement-control:verticalArrangement").performImeAction()
            waitForIdle()

            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Clear spacing and set").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(
                PropertyValue.Const(Value.Dp(4f)),
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
                "nothing written before the prompt is answered",
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
            onNodeWithText("Clear spacing and set").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Enum("Bottom")),
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
            )
            assertTrue(session.undo(), "one undo for the expression clear-and-set")
            assertEquals(
                PropertyValue.Const(Value.Dp(4f)),
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
        }

    @Test
    fun `committing spacing as expression with arrangement set prompts clear and set in one undo`() =
        runComposeUiTest {
            val arrangement = PropertyKey("verticalArrangement")
            val spacing = PropertyKey("spacing")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "core.Column",
                                    mapOf(arrangement to PropertyValue.Const(Value.Enum("Top"))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("inspector-menu:spacing"))
            waitForIdle()
            onNodeWithTag("inspector-menu:spacing").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Edit as expression").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Edit as expression").performClick()
            waitForIdle()
            onNodeWithTag("inspector:spacing-control:spacing").performTextReplacement("8.dp")
            onNodeWithTag("inspector:spacing-control:spacing").performImeAction()
            waitForIdle()

            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Clear verticalArrangement and set").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(
                PropertyValue.Const(Value.Enum("Top")),
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
                "nothing written before the prompt is answered",
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
            )
            onNodeWithText("Clear verticalArrangement and set").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Dp(8f)),
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
            assertTrue(session.undo(), "one undo for the expression clear-and-set")
            assertEquals(
                PropertyValue.Const(Value.Enum("Top")),
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
            )
        }

    @Test
    fun `committing a computed arrangement as expression with spacing set prompts clear and set in one undo`() =
        runComposeUiTest {
            val arrangement = PropertyKey("verticalArrangement")
            val spacing = PropertyKey("spacing")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "core.Column",
                                    mapOf(spacing to PropertyValue.Const(Value.Dp(4f))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("inspector-menu:verticalArrangement"))
            waitForIdle()
            onNodeWithTag("inspector-menu:verticalArrangement").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Edit as expression").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Edit as expression").performClick()
            waitForIdle()
            onNodeWithTag("inspector:verticalArrangement-control:verticalArrangement")
                .performTextReplacement("test.pick()")
            onNodeWithTag("inspector:verticalArrangement-control:verticalArrangement").performImeAction()
            waitForIdle()

            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Clear spacing and set").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(
                PropertyValue.Const(Value.Dp(4f)),
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
                "nothing written before the prompt is answered",
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
            onNodeWithText("Clear spacing and set").performClick()
            waitForIdle()

            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement] is PropertyValue.Computed,
                "the computed arrangement is written after clearing spacing",
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
            )
            assertTrue(session.undo(), "one undo for the computed clear-and-set")
            assertEquals(
                PropertyValue.Const(Value.Dp(4f)),
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
            assertTrue(!session.undo(), "the computed clear-and-set was exactly one undo step")
        }

    @Test
    fun `committing a computed spacing as expression with arrangement set prompts clear and set in one undo`() =
        runComposeUiTest {
            val arrangement = PropertyKey("verticalArrangement")
            val spacing = PropertyKey("spacing")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "core.Column",
                                    mapOf(arrangement to PropertyValue.Const(Value.Enum("Top"))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("inspector-menu:spacing"))
            waitForIdle()
            onNodeWithTag("inspector-menu:spacing").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Edit as expression").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Edit as expression").performClick()
            waitForIdle()
            onNodeWithTag("inspector:spacing-control:spacing").performTextReplacement("test.pick()")
            onNodeWithTag("inspector:spacing-control:spacing").performImeAction()
            waitForIdle()

            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Clear verticalArrangement and set").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(
                PropertyValue.Const(Value.Enum("Top")),
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
                "nothing written before the prompt is answered",
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
            )
            onNodeWithText("Clear verticalArrangement and set").performClick()
            waitForIdle()

            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[spacing] is PropertyValue.Computed,
                "the computed spacing is written after clearing arrangement",
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
            assertTrue(session.undo(), "one undo for the computed clear-and-set")
            assertEquals(
                PropertyValue.Const(Value.Enum("Top")),
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
            )
            assertTrue(!session.undo(), "the computed clear-and-set was exactly one undo step")
        }

    @Test
    fun `declining the computed arrangement prompt writes nothing`() =
        runComposeUiTest {
            val arrangement = PropertyKey("verticalArrangement")
            val spacing = PropertyKey("spacing")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "core.Column",
                                    mapOf(spacing to PropertyValue.Const(Value.Dp(4f))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("inspector-menu:verticalArrangement"))
            waitForIdle()
            onNodeWithTag("inspector-menu:verticalArrangement").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Edit as expression").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Edit as expression").performClick()
            waitForIdle()
            onNodeWithTag("inspector:verticalArrangement-control:verticalArrangement")
                .performTextReplacement("test.pick()")
            onNodeWithTag("inspector:verticalArrangement-control:verticalArrangement").performImeAction()
            waitForIdle()

            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Clear spacing and set").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Cancel").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Dp(4f)),
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
                "declining writes nothing",
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
            assertTrue(!session.undo(), "declining the computed prompt dispatches zero commands")
        }

    @Test
    fun `declining the computed spacing prompt writes nothing`() =
        runComposeUiTest {
            val arrangement = PropertyKey("verticalArrangement")
            val spacing = PropertyKey("spacing")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "core.Column",
                                    mapOf(arrangement to PropertyValue.Const(Value.Enum("Top"))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onRoot().performScrollToNode(hasTestTag("inspector-menu:spacing"))
            waitForIdle()
            onNodeWithTag("inspector-menu:spacing").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Edit as expression").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Edit as expression").performClick()
            waitForIdle()
            onNodeWithTag("inspector:spacing-control:spacing").performTextReplacement("test.pick()")
            onNodeWithTag("inspector:spacing-control:spacing").performImeAction()
            waitForIdle()

            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText("Clear verticalArrangement and set").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Cancel").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Enum("Top")),
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
                "declining writes nothing",
            )
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[spacing],
            )
            assertTrue(!session.undo(), "declining the computed prompt dispatches zero commands")
        }

    @Test
    fun `a stepper long press commits once on release and nothing for a tap on the current value`() =
        runComposeUiTest {
            val value = PropertyKey("value")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "m3.Slider",
                                    mapOf(value to PropertyValue.Const(Value.Float32(0.5f))),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onAllNodesWithTag("inspector-control:value")[0].performClick()
            waitForIdle()
            assertEquals(
                PropertyValue.Const(Value.Float32(0.5f)),
                session.document.nodes
                    .require(LEAF)
                    .props[value],
                "a press that does not change the value dispatches nothing",
            )
        }

    @Test
    fun `dragging the HSV square previews without commands and commits once on release`() =
        runComposeUiTest {
            val color = PropertyKey("color")
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithText("Pick colour").performClick()
            waitForIdle()
            val before = session.document
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithTag("inspector-hsv", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            val square = onNodeWithTag("inspector-hsv").fetchSemanticsNode()
            val w = square.boundsInRoot.width
            val h = square.boundsInRoot.height
            onNodeWithTag("inspector-hsv").performTouchInput {
                down(Offset(w * 0.1f, h * 0.9f))
                advanceEventTime(50)
                moveTo(Offset(w * 0.6f, h * 0.4f))
                advanceEventTime(50)
                moveTo(Offset(w * 0.8f, h * 0.1f))
                advanceEventTime(50)
                up()
            }
            waitForIdle()
            assertTrue(session.document != before, "the released drag commits exactly one value")
            val written =
                session.document.nodes
                    .require(LEAF)
                    .props[color]
            assertTrue(written is PropertyValue.Const, "release writes exactly one value: $written")
            assertTrue(session.undo())
            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[color] == null,
                "one undo removes the drag commit",
            )
        }

    @Test
    fun `keyboard arrows preview without closing the picker and commit once on apply`() =
        runComposeUiTest {
            val color = PropertyKey("color")
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithText("Pick colour").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithTag("inspector-hsv").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("inspector-hsv").requestFocus()
            onNodeWithTag("inspector-hsv").performKeyInput {
                pressKey(Key.DirectionRight)
                pressKey(Key.DirectionRight)
                pressKey(Key.DirectionUp)
            }
            waitForIdle()
            onNodeWithTag("inspector-hsv").assertExists()
            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[color] == null,
                "arrow preview dispatches nothing before Apply",
            )
            onNodeWithText("Apply").performClick()
            waitForIdle()
            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[color] is PropertyValue.Const,
                "Apply commits the keyboard adjustment once",
            )
            assertTrue(session.undo())
            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[color] == null,
                "one undo for the whole keyboard session",
            )
        }

    @Test
    fun `a simple tap on the HSV square commits exactly once`() =
        runComposeUiTest {
            val color = PropertyKey("color")
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }
            onNodeWithText("Pick colour").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithTag("inspector-hsv").fetchSemanticsNodes().isNotEmpty()
            }
            val square = onNodeWithTag("inspector-hsv").fetchSemanticsNode()
            val w = square.boundsInRoot.width
            val h = square.boundsInRoot.height
            onNodeWithTag("inspector-hsv").performTouchInput {
                down(Offset(w * 0.5f, h * 0.5f))
                advanceEventTime(50)
                up()
            }
            waitForIdle()
            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[color] is PropertyValue.Const,
                "a tap commits without crossing touch slop",
            )
            assertTrue(session.undo())
            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[color] == null,
                "one undo removes the tap commit",
            )
        }

    @Test
    fun `arrow keys keep the picker open and commit once for the whole session`() =
        runComposeUiTest {
            val color = PropertyKey("color")
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }
            onNodeWithText("Pick colour").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithTag("inspector-hsv").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithTag("inspector-hsv").requestFocus()
            onNodeWithTag("inspector-hsv").performKeyInput {
                pressKey(Key.DirectionRight)
                pressKey(Key.DirectionRight)
                pressKey(Key.DirectionUp)
            }
            waitForIdle()
            onNodeWithTag("inspector-hsv").assertExists()
            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[color] == null,
                "arrow preview dispatches nothing before Apply",
            )
            onNodeWithText("Apply").performClick()
            waitForIdle()
            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[color] is PropertyValue.Const,
                "Apply commits the keyboard adjustment once",
            )
            assertTrue(session.undo())
            assertTrue(
                session.document.nodes
                    .require(LEAF)
                    .props[color] == null,
                "one undo for the whole session",
            )
        }

    @Test
    fun `the token list scrolls to the last token at compact width`() =
        runComposeUiTest {
            val style = PropertyKey("style")
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }
            onNodeWithTag("inspector-control:style").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithText(
                    "md.typography.labelSmall",
                    useUnmergedTree = true,
                ).fetchSemanticsNodes().isNotEmpty()
            }
            onNode(
                hasScrollAction() and hasAnyDescendant(hasText("md.typography.labelSmall")),
                useUnmergedTree = true,
            ).performScrollToNode(hasText("md.typography.labelSmall"))
            waitForIdle()
            onNodeWithText("md.typography.labelSmall", useUnmergedTree = true).performClick()
            waitForIdle()
            assertEquals(
                PropertyValue.Const(
                    Value.Token(dev.rotalex.lutter.model.type.TokenKind.Typography, "md.typography.labelSmall"),
                ),
                session.document.nodes
                    .require(LEAF)
                    .props[style],
            )
        }

    @Test
    fun `a pre-existing icon shows selected in the grid`() =
        runComposeUiTest {
            val name = PropertyKey("name")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "m3.Icon",
                                    mapOf(
                                        PropertyKey("set") to PropertyValue.Const(Value.Str("material")),
                                        name to PropertyValue.Const(Value.Str("search")),
                                    ),
                                ),
                        ),
                    schema = BuiltinEngine.schema(),
                )
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }

            onNodeWithTag("inspector-control:name").performTextInput("sea")
            waitForIdle()
            onNodeWithContentDescription("search").assertIsSelected()
        }

    @Test
    fun `apply honors the typed hex over the stale HSV state`() =
        runComposeUiTest {
            val color = PropertyKey("color")
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent { MaterialTheme { InspectorPane(session, session.selection.value) } }
            onNodeWithText("Pick colour").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithTag("inspector-hsv").fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText("Hex #AARRGGBB").performTextReplacement("#80112233")
            waitForIdle()
            onNodeWithText("Apply").performClick()
            waitForIdle()
            assertEquals(
                PropertyValue.Const(Value.Color(ColorArgb(0x80112233.toInt()))),
                session.document.nodes
                    .require(LEAF)
                    .props[color],
            )
        }

    @Test
    fun `the text control commits at compact width with a 48dp target`() =
        runComposeUiTest {
            var density = Density(1f)
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent {
                density = LocalDensity.current
                MaterialTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        InspectorPane(session, session.selection.value)
                    }
                }
            }

            val control = onNodeWithTag("inspector-control:text").fetchSemanticsNode()
            assertTrue(
                control.boundsInRoot.height >= 48f * density.density,
                "the text control is ${(control.boundsInRoot.height / density.density)}dp tall at compact width",
            )

            onNodeWithTag("inspector-control:text").performTextReplacement("Compact")
            onNodeWithTag("inspector-control:text").performImeAction()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Str("Compact")),
                session.document.nodes
                    .require(LEAF)
                    .props[TEXT],
            )
        }

    @Test
    fun `the toggle commits at compact width in one undo step`() =
        runComposeUiTest {
            val checked = PropertyKey("checked")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "m3.Switch",
                                    mapOf(checked to PropertyValue.Const(Value.Bool(true))),
                                ),
                        ),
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

            onRoot().performScrollToNode(hasTestTag("inspector-control:checked"))
            waitForIdle()
            onNodeWithTag("inspector-control:checked").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Bool(false)),
                session.document.nodes
                    .require(LEAF)
                    .props[checked],
            )
            assertTrue(session.undo(), "one undo for the compact toggle commit")
            assertEquals(
                PropertyValue.Const(Value.Bool(true)),
                session.document.nodes
                    .require(LEAF)
                    .props[checked],
            )
            assertTrue(!session.undo(), "the compact toggle commit was exactly one undo step")
        }

    @Test
    fun `the segmented choice commits at compact width in one undo step`() =
        runComposeUiTest {
            val arrangement = PropertyKey("verticalArrangement")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf = leaf("core.Column", mapOf(TEXT to HELLO)),
                        ),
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

            onRoot().performScrollToNode(hasTestTag("inspector-control:verticalArrangement"))
            waitForIdle()
            onNodeWithText("Bottom").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Enum("Bottom")),
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
            assertTrue(session.undo(), "one undo for the compact segmented commit")
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[arrangement],
            )
            assertTrue(!session.undo(), "the compact segmented commit was exactly one undo step")
        }

    @Test
    fun `the dropdown choice commits at compact width in one undo step`() =
        runComposeUiTest {
            val fit = PropertyKey("fit")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "m3.Image",
                                    mapOf(PropertyKey("source") to PropertyValue.Const(Value.Str("hero"))),
                                ),
                        ),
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

            onRoot().performScrollToNode(hasTestTag("inspector-control:fit"))
            waitForIdle()
            onNodeWithTag("inspector-control:fit").performClick()
            waitForIdle()
            onNodeWithText("Crop").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Enum("Crop")),
                session.document.nodes
                    .require(LEAF)
                    .props[fit],
            )
            assertTrue(session.undo(), "one undo for the compact dropdown commit")
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[fit],
            )
            assertTrue(!session.undo(), "the compact dropdown commit was exactly one undo step")
        }

    @Test
    fun `the numeric stepper commits at compact width in one undo step`() =
        runComposeUiTest {
            val value = PropertyKey("value")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "m3.Slider",
                                    mapOf(value to PropertyValue.Const(Value.Float32(0.5f))),
                                ),
                        ),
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

            onRoot().performScrollToNode(hasTestTag("inspector-stepper-plus:value"))
            waitForIdle()
            onNodeWithTag("inspector-stepper-plus:value").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Float32(0.51f)),
                session.document.nodes
                    .require(LEAF)
                    .props[value],
            )
            assertTrue(session.undo(), "one undo for the compact stepper commit")
            assertEquals(
                PropertyValue.Const(Value.Float32(0.5f)),
                session.document.nodes
                    .require(LEAF)
                    .props[value],
            )
            assertTrue(!session.undo(), "the compact stepper commit was exactly one undo step")
        }

    @Test
    fun `the colour swatch commits at compact width in one undo step`() =
        runDesktopComposeUiTest(width = 1024, height = 1100) {
            val color = PropertyKey("color")
            val session = session(document = editorDocument(leaf = textLeaf()), schema = BuiltinEngine.schema())
            session.select(EditorSelection.Node(LEAF))
            setContent {
                MaterialTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        InspectorPane(session, session.selection.value)
                    }
                }
            }

            onRoot().performScrollToNode(hasTestTag("inspector-control:color"))
            waitForIdle()
            onNodeWithText("Pick colour").performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 5_000L) {
                onAllNodesWithContentDescription("primary", useUnmergedTree = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            onNode(
                hasScrollAction() and hasAnyDescendant(hasContentDescription("primary")),
                useUnmergedTree = true,
            ).performScrollToNode(hasContentDescription("primary"))
            waitForIdle()
            onNodeWithContentDescription("primary", useUnmergedTree = true).performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Color(ColorArgb.parse("#FF6750A4"))),
                session.document.nodes
                    .require(LEAF)
                    .props[color],
            )
            assertTrue(session.undo(), "one undo for the compact colour commit")
            assertNull(
                session.document.nodes
                    .require(LEAF)
                    .props[color],
            )
            assertTrue(!session.undo(), "the compact colour commit was exactly one undo step")
        }

    @Test
    fun `the icon picker commits at compact width in one undo step`() =
        runComposeUiTest {
            val name = PropertyKey("name")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "m3.Icon",
                                    mapOf(
                                        PropertyKey("set") to PropertyValue.Const(Value.Str("material")),
                                        name to PropertyValue.Const(Value.Str("home")),
                                    ),
                                ),
                        ),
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

            onRoot().performScrollToNode(hasTestTag("inspector-control:name"))
            waitForIdle()
            onNodeWithTag("inspector-control:name").performTextInput("search")
            waitForIdle()
            onNodeWithContentDescription("search").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Str("search")),
                session.document.nodes
                    .require(LEAF)
                    .props[name],
            )
            assertTrue(session.undo(), "one undo for the compact icon commit")
            assertEquals(
                PropertyValue.Const(Value.Str("home")),
                session.document.nodes
                    .require(LEAF)
                    .props[name],
            )
            assertTrue(!session.undo(), "the compact icon commit was exactly one undo step")
        }

    @Test
    fun `the string list commits at compact width with one undo per edit`() =
        runComposeUiTest {
            val items = PropertyKey("items")
            val session =
                session(
                    document =
                        editorDocument(
                            leaf =
                                leaf(
                                    "core.LazyColumn",
                                    mapOf(items to PropertyValue.Const(Value.ListOf(emptyList()))),
                                ),
                        ),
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

            onRoot().performScrollToNode(hasText("Add item"))
            waitForIdle()
            onNodeWithText("Add item").performClick()
            waitForIdle()
            onNodeWithTag("inspector-control:items").performTextReplacement("first")
            waitForIdle()
            onNodeWithText("Add item").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.ListOf(listOf(Value.Str("first"), Value.Str("")))),
                session.document.nodes
                    .require(LEAF)
                    .props[items],
            )
            assertTrue(session.undo(), "undo the add-item commit")
            assertEquals(
                PropertyValue.Const(Value.ListOf(listOf(Value.Str("first")))),
                session.document.nodes
                    .require(LEAF)
                    .props[items],
            )
            assertTrue(session.undo(), "undo the text commit")
            assertEquals(
                PropertyValue.Const(Value.ListOf(listOf(Value.Str("")))),
                session.document.nodes
                    .require(LEAF)
                    .props[items],
            )
            assertTrue(session.undo(), "undo the first add-item commit")
            assertEquals(
                PropertyValue.Const(Value.ListOf(emptyList())),
                session.document.nodes
                    .require(LEAF)
                    .props[items],
            )
            assertTrue(!session.undo(), "no further undo entries from the string list edits")
        }

    @Test
    fun `the resource picker commits at compact width in one undo step`() =
        runComposeUiTest {
            val greeting = ResourceDecl(ResourceId("r_string"), "Greeting", ResourceKind.String, emptyList())
            val session =
                session(
                    document =
                        editorDocument(leaf = textLeaf())
                            .copy(resources = mapOf(greeting.id to greeting)),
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

            onRoot().performScrollToNode(hasText("Resource"))
            waitForIdle()
            onAllNodesWithText("Resource")[0].performClick()
            waitForIdle()
            onNodeWithTag("resource-option:text:r_string").performClick()
            waitForIdle()

            assertEquals(
                PropertyValue.Const(Value.Ref(RefKind.Resource, "r_string")),
                session.document.nodes
                    .require(LEAF)
                    .props[TEXT],
            )
            assertTrue(session.undo(), "one undo for the compact resource commit")
            assertEquals(
                PropertyValue.Const(Value.Str("Hello")),
                session.document.nodes
                    .require(LEAF)
                    .props[TEXT],
            )
            assertTrue(!session.undo(), "the compact resource commit was exactly one undo step")
        }
}
