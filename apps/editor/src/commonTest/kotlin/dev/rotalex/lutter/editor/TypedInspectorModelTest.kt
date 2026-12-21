package dev.rotalex.lutter.editor

import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.TextRole
import dev.rotalex.lutter.model.doc.ThemeDecl
import dev.rotalex.lutter.model.doc.TokenName
import dev.rotalex.lutter.model.expr.BinaryOp
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ThemeId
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
import dev.rotalex.lutter.schema.component.component
import dev.rotalex.lutter.schema.component.componentSpec
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.EnumTypeSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TypedInspectorModelTest {
    @Test
    fun `every builtin property and modifier parameter declares a compatible hint`() {
        val schema = BuiltinEngine.schema()
        val strChoiceExceptions =
            setOf(
                ComponentType("m3.Icon") to PropertyKey("set"),
                ComponentType("core.SlotOutlet") to PropertyKey("slot"),
            )

        for (component in schema.components.all()) {
            for (property in component.properties) {
                assertTrue(property.editor != EditorHints.None, "${component.type} ${property.key} has no hint")
                val inner = (property.type as? TypeRef.Nullable)?.inner ?: property.type
                if (property.editor is EditorHints.Choice && inner is TypeRef.Str) {
                    assertTrue(
                        (component.type to property.key) in strChoiceExceptions,
                        "${component.type} ${property.key} uses Choice on Str outside the two exceptions",
                    )
                } else {
                    assertTrue(
                        property.editor.isCompatibleWith(property.type, property.resourceKind),
                        "${component.type} ${property.key} hint ${property.editor} does not fit ${property.type}",
                    )
                }
            }
        }
        for (modifier in schema.modifiers.all()) {
            for (param in modifier.params) {
                assertTrue(param.editor != EditorHints.None, "${modifier.type} ${param.key} has no hint")
                assertTrue(
                    param.editor.isCompatibleWith(param.type, param.resourceKind),
                    "${modifier.type} ${param.key} hint ${param.editor} does not fit ${param.type}",
                )
            }
        }
    }

    @Test
    fun `derivation covers every type variant`() {
        assertEquals(EditorHints.Toggle, deriveHint(TypeRef.Bool))
        assertEquals(EditorHints.Color(), deriveHint(TypeRef.Color))
        assertEquals(
            EditorHints.Choice(),
            deriveHint(
                TypeRef.Enum(
                    dev.rotalex.lutter.model.ids
                        .TypeId("t"),
                ),
            ),
        )
        assertEquals(EditorHints.Numeric(step = 1.0), deriveHint(TypeRef.Int32))
        assertEquals(EditorHints.Numeric(step = 1.0), deriveHint(TypeRef.Int64))
        assertEquals(EditorHints.Numeric(step = 0.01), deriveHint(TypeRef.Float32))
        assertEquals(EditorHints.Numeric(step = 0.01), deriveHint(TypeRef.Float64))
        assertEquals(
            EditorHints.Numeric(step = 1.0, unit = EditorHints.Numeric.Unit.Dp),
            deriveHint(TypeRef.Dp),
        )
        assertEquals(
            EditorHints.Numeric(step = 1.0, unit = EditorHints.Numeric.Unit.Sp),
            deriveHint(TypeRef.Sp),
        )
        assertEquals(EditorHints.Text(), deriveHint(TypeRef.Str))
        assertEquals(EditorHints.Text(), deriveHint(TypeRef.Url))
        assertEquals(EditorHints.TokenPicker, deriveHint(TypeRef.Token(TokenKind.Color)))
        assertEquals(EditorHints.IconPicker, deriveHint(TypeRef.Icon(null)))
        assertEquals(EditorHints.StringList, deriveHint(TypeRef.ListOf(TypeRef.Str)))
        assertEquals(EditorHints.Expression, deriveHint(TypeRef.ListOf(TypeRef.Int32)))
        assertEquals(EditorHints.Expression, deriveHint(TypeRef.MapOf(TypeRef.Str)))
        assertEquals(
            EditorHints.Expression,
            deriveHint(
                TypeRef.Object(
                    dev.rotalex.lutter.model.ids
                        .TypeId("t"),
                ),
            ),
        )
        assertEquals(EditorHints.Expression, deriveHint(TypeRef.Ref(RefKind.Page)))
        assertEquals(EditorHints.Expression, deriveHint(TypeRef.Dimension))
        assertEquals(
            EditorHints.Numeric(step = 1.0, unit = EditorHints.Numeric.Unit.Dp),
            deriveHint(TypeRef.Nullable(TypeRef.Dp)),
        )
    }

    @Test
    fun `Choice on a plain Str outside the two exceptions degrades instead of being offered`() {
        val schema =
            Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
                component(
                    componentSpec(LABEL, 1) {
                        metadata("Label", Category.Basic)
                        property(
                            prop<String>(
                                "mode",
                                TypeRef.Str,
                                editor = EditorHints.Choice(),
                            ),
                        )
                        intrinsic()
                    },
                )
            }
        val model = assertNotNull(Inspector.of(editorDocument(), schema, LEAF))
        val row = model.properties.single { it.key == PropertyKey("mode") }
        assertTrue(row.hint !is EditorHints.Choice, "Choice on Str must not be offered: ${row.hint}")
    }

    @Test
    fun `a declared hint wins over derivation and numeric validation fires at construction`() {
        val declared =
            prop<String>(
                "custom",
                TypeRef.Str,
                editor = EditorHints.Text(multiline = true),
            )
        assertEquals(EditorHints.Text(multiline = true), resolveHint(declared))

        val derived = prop<Int>("other", TypeRef.Int32)
        assertEquals(EditorHints.Numeric(step = 1.0), resolveHint(derived))

        assertTrue(runCatching { EditorHints.Numeric(step = 0.0) }.isFailure)
        assertTrue(runCatching { EditorHints.Numeric(min = 2.0, max = 1.0) }.isFailure)
        assertTrue(runCatching { EditorHints.Numeric(slider = true) }.isFailure)
        assertTrue(runCatching { EditorHints.Text(maxLength = 0) }.isFailure)
    }

    @Test
    fun `rows distinguish absent, literal, computed, null and resource states`() {
        val leaf =
            Node(
                id = LEAF,
                type = LABEL,
                props =
                    mapOf(
                        TEXT to HELLO,
                        WEIGHT to
                            PropertyValue.Computed(
                                Expr.Binary(BinaryOp.Sub, Expr.Const(Value.Int32(3)), Expr.Const(Value.Int32(1))),
                            ),
                    ),
            )
        val model = assertNotNull(Inspector.of(editorDocument(leaf = leaf), editorSchema(), LEAF))

        assertEquals(
            PropertyRowState.Literal(Value.Str("Hello")),
            model.properties.single { it.key == TEXT }.state,
        )
        val computed = model.properties.single { it.key == WEIGHT }.state
        assertTrue(computed is PropertyRowState.Computed, "expected Computed, was $computed")

        val absent =
            assertNotNull(
                Inspector.of(
                    editorDocument(leaf = Node(id = LEAF, type = ComponentType("m3.Button"))),
                    BuiltinEngine.schema(),
                    LEAF,
                ),
            )
        val buttonRow = absent.properties.single { it.key == PropertyKey("a11yHidden") }
        assertEquals(PropertyRowState.AbsentDefault(Value.Bool(false)), buttonRow.state)
    }

    @Test
    fun `an explicit null is its own state, distinct from absent`() {
        val leaf =
            Node(
                id = LEAF,
                type = ComponentType("m3.Text"),
                props =
                    mapOf(
                        TEXT to HELLO,
                        PropertyKey("color") to PropertyValue.Const(Value.Null),
                    ),
            )
        val model =
            assertNotNull(
                Inspector.of(editorDocument(leaf = leaf), BuiltinEngine.schema(), LEAF),
            )

        assertEquals(
            PropertyRowState.ExplicitNull,
            model.properties.single { it.key == PropertyKey("color") }.state,
        )
    }

    @Test
    fun `a resource reference is its own state`() {
        val model =
            assertNotNull(
                Inspector.of(
                    editorDocument(
                        leaf =
                            Node(
                                id = LEAF,
                                type = IMAGE,
                                props =
                                    mapOf(
                                        SOURCE to PropertyValue.Const(Value.Ref(RefKind.Resource, "r_hero")),
                                    ),
                            ),
                    ).copy(),
                    editorSchema(withImage = true),
                    LEAF,
                ),
            )

        val state = model.properties.single { it.key == SOURCE }.state
        assertTrue(state is PropertyRowState.ResourceRef && state.id.value == "r_hero", "was $state")
    }

    @Test
    fun `enum options come from the schema registry`() {
        val schema = BuiltinEngine.schema()
        val leaf = Node(id = LEAF, type = ComponentType("core.Column"))
        val model = assertNotNull(Inspector.of(editorDocument(leaf = leaf), schema, LEAF))

        val arrangementId =
            (
                (model.properties.single { it.key == PropertyKey("verticalArrangement") }.type as TypeRef.Nullable)
                    .inner as TypeRef.Enum
            ).id
        val expected = (schema.types[arrangementId] as EnumTypeSpec).entries.map { it.name }
        val row = model.properties.single { it.key == PropertyKey("verticalArrangement") }

        assertEquals(expected, row.enumOptions.map { it.name })
        assertEquals("Enum<${arrangementId.value}>?", row.typeLabel)
    }

    @Test
    fun `icon options follow the sibling set property`() {
        val leaf =
            Node(
                id = LEAF,
                type = ComponentType("m3.Icon"),
                props =
                    mapOf(
                        PropertyKey("set") to PropertyValue.Const(Value.Str("material")),
                        PropertyKey("name") to PropertyValue.Const(Value.Str("home")),
                    ),
            )
        val model = assertNotNull(Inspector.of(editorDocument(leaf = leaf), BuiltinEngine.schema(), LEAF))

        val names =
            model.properties
                .single { it.key == PropertyKey("name") }
                .iconOptions
                .map { it.name }
        assertTrue("home" in names, "material set should offer home, offered $names")
        assertTrue("search" in names, "material set should offer search, offered $names")
    }

    @Test
    fun `token options follow the resolved theme, then Material`() {
        val themed =
            editorDocument(
                leaf = Node(id = LEAF, type = ComponentType("m3.Text"), props = mapOf(TEXT to HELLO)),
            ).copy(
                themes =
                    mapOf(
                        ThemeId("t_brand") to
                            ThemeDecl(
                                id = ThemeId("t_brand"),
                                name = "Brand",
                                typography = mapOf(TextRole("body") to mapOf(PropertyKey("fontSize") to Value.Sp(14f))),
                                custom = mapOf(TokenName("brand.accent") to Value.Color(ColorArgb.parse("#FFFFBB33"))),
                            ),
                    ),
                theme = ThemeId("t_brand"),
            )
        val themedModel = assertNotNull(Inspector.of(themed, BuiltinEngine.schema(), LEAF))
        val themedRow = themedModel.properties.single { it.key == PropertyKey("style") }

        assertTrue(
            themedRow.tokenOptions.any { it.name == "body" && it.source == "Theme" },
            "${themedRow.tokenOptions}",
        )
        assertTrue(
            themedRow.tokenOptions.any { it.name == "brand.accent" && it.source == "Custom" },
            "${themedRow.tokenOptions}",
        )

        val plainDocument =
            editorDocument(leaf = Node(id = LEAF, type = ComponentType("m3.Text"), props = mapOf(TEXT to HELLO)))
        val plainModel = assertNotNull(Inspector.of(plainDocument, BuiltinEngine.schema(), LEAF))
        val plainRow = plainModel.properties.single { it.key == PropertyKey("style") }

        assertTrue(
            plainRow.tokenOptions.any { it.name == "md.typography.bodyLarge" && it.source == "Material" },
            "${plainRow.tokenOptions}",
        )
    }

    @Test
    fun `a typed write equals the equivalent text write and undo is one step`() {
        val typed = session()
        val written = typed.setPropertyValue(LEAF, WEIGHT, PropertyValue.Const(Value.Int32(4)))
        assertTrue(written is PropertyWrite.Applied, "was $written")
        assertEquals(
            PropertyValue.Const(Value.Int32(4)),
            typed.document.nodes[LEAF]
                ?.props
                ?.get(WEIGHT),
        )
        val text = session()
        text.setProperty(LEAF, WEIGHT, "4")
        assertEquals(
            typed.document.nodes[LEAF]
                ?.props
                ?.get(WEIGHT),
            text.document.nodes[LEAF]
                ?.props
                ?.get(WEIGHT),
        )

        assertTrue(typed.undo())
        assertEquals(
            null,
            typed.document.nodes[LEAF]
                ?.props
                ?.get(WEIGHT),
        )
    }

    @Test
    fun `a colour writes exactly the value the grammar cannot spell`() {
        val session =
            EditorSession.open(
                editorDocument(
                    leaf = Node(id = LEAF, type = ComponentType("m3.Text"), props = mapOf(TEXT to HELLO)),
                ),
                BuiltinEngine.schema(),
            )
        val color = ColorArgb.parse("#FF6200EE")

        val written =
            session.setPropertyValue(
                LEAF,
                PropertyKey("color"),
                PropertyValue.Const(Value.Color(color)),
            )

        assertTrue(written is PropertyWrite.Applied, "was $written")
        assertEquals(
            PropertyValue.Const(Value.Color(color)),
            session.document.nodes[LEAF]
                ?.props
                ?.get(PropertyKey("color")),
        )
    }

    @Test
    fun `rendering the inspector never converts a computed value`() {
        val computed =
            PropertyValue.Computed(
                Expr.Binary(BinaryOp.Sub, Expr.Const(Value.Int32(3)), Expr.Const(Value.Int32(1))),
            )
        val session =
            EditorSession.open(
                editorDocument(
                    leaf = Node(id = LEAF, type = LABEL, props = mapOf(TEXT to HELLO, WEIGHT to computed)),
                ),
                editorSchema(),
            )

        session.inspector()

        assertEquals(
            computed,
            session.document.nodes[LEAF]
                ?.props
                ?.get(WEIGHT),
        )
    }

    @Test
    fun `clearing through the typed path removes the key in one step`() {
        val session = session()
        session.setPropertyValue(LEAF, WEIGHT, PropertyValue.Const(Value.Int32(4)))

        val cleared = session.setPropertyValue(LEAF, WEIGHT, null)

        assertTrue(cleared is PropertyWrite.Applied, "was $cleared")
        assertEquals(
            null,
            session.document.nodes[LEAF]
                ?.props
                ?.get(WEIGHT),
        )
        assertTrue(session.undo())
        assertEquals(
            PropertyValue.Const(Value.Int32(4)),
            session.document.nodes[LEAF]
                ?.props
                ?.get(WEIGHT),
        )
    }
}
