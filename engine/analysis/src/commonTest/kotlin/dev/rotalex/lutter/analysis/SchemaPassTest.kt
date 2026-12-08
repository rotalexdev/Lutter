package dev.rotalex.lutter.analysis

import dev.rotalex.lutter.analysis.diagnostic.DiagnosticCodes
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.doc.EnumEntryDecl
import dev.rotalex.lutter.model.doc.BreakpointClass
import dev.rotalex.lutter.model.doc.BreakpointRow
import dev.rotalex.lutter.model.doc.BreakpointSet
import dev.rotalex.lutter.model.doc.EnumTypeDecl
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.PluralCategory
import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.dsl.PageScope
import dev.rotalex.lutter.model.dsl.ThemeScope
import dev.rotalex.lutter.model.dsl.buildDocument
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.Cardinality
import dev.rotalex.lutter.schema.component.SlotSpec
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.ModifierPolicy
import dev.rotalex.lutter.schema.component.ValueEmit
import dev.rotalex.lutter.schema.component.component
import dev.rotalex.lutter.schema.component.componentSpec
import dev.rotalex.lutter.schema.component.prop as schemaProp
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.IconSet
import dev.rotalex.lutter.schema.types.TypeSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Pass 3: every schema violation fails visibly, with its catalogued code. */
class SchemaPassTest {

    private val analyzer: Analyzer<String, String, String> = Analyzer(testSchema())

    /** Bound to `TypeSpec`, so the schema's own `EnumTypeSpec` is the vocabulary under test. */
    private val enumAnalyzer: Analyzer<String, String, TypeSpec> = Analyzer(enumSchema())

    private fun codesOf(block: PageScope.() -> Unit): List<String> =
        analyzer.analyze(homeDocument(block = block)).diagnostics.map { it.code.value }

    /** A Text carrying [entry] on its enum-typed property, against [declared] if given. */
    private fun enumCodesOf(entry: String, declared: List<String> = emptyList()): List<String> {
        val document = homeDocument {
            node(TextType) {
                prop("text", Value.Str("Hi"))
                prop("align", Value.Enum(entry))
            }
        }
        val withEnum = if (declared.isEmpty()) {
            document
        } else {
            document.copy(
                enums = mapOf(
                    TypeId("Align") to EnumTypeDecl(
                        TypeId("Align"),
                        "Align",
                        declared.map { EnumEntryDecl(it) },
                    ),
                ),
            )
        }
        return enumAnalyzer.analyze(withEnum).diagnostics.map { it.code.value }
    }

    @Test
    fun `unregistered component reports component unknown`() {
        val codes = codesOf { node("core.Ghost") }

        assertTrue(codes.contains(DiagnosticCodes.ComponentUnknown.value), "got $codes")
    }

    @Test
    fun `undeclared slot reports slot unknown`() {
        val codes = codesOf {
            node(ColumnType) {
                val title = node(TextType) { prop("text", Value.Str("Hi")) }
                slot("bogus", listOf(title))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.ComponentSlotUnknown.value), "got $codes")
    }

    @Test
    fun `two children in a single slot reports cardinality`() {
        val codes = codesOf {
            node(CardType) {
                val first = node(TextType) { prop("text", Value.Str("a")) }
                val second = node(TextType) { prop("text", Value.Str("b")) }
                slot("content", listOf(first, second))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.ComponentSlotCardinality.value), "got $codes")
    }

    @Test
    fun `rejected child type reports child not allowed`() {
        val codes = codesOf {
            node(CardType) {
                val nested = node(ColumnType) {
                    val title = node(TextType) { prop("text", Value.Str("Hi")) }
                    slot("children", listOf(title))
                }
                slot("content", listOf(nested))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.ComponentChildNotAllowed.value), "got $codes")
    }

    @Test
    fun `exclusive properties together report conflicting properties`() {
        val codes = codesOf {
            node(ColumnType) {
                prop("spacing", Value.Dp(8f))
                prop("axis", Value.Str("vertical"))
                val title = node(TextType) { prop("text", Value.Str("Hi")) }
                slot("children", listOf(title))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.ComponentConflictingProperties.value), "got $codes")
    }

    @Test
    fun `undeclared property reports prop unknown`() {
        val codes = codesOf {
            node(TextType) {
                prop("text", Value.Str("Hi"))
                prop("bogus", Value.Str("x"))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.PropUnknown.value), "got $codes")
    }

    @Test
    fun `absent required property reports required missing`() {
        val codes = codesOf { node(TextType) }

        assertTrue(codes.contains(DiagnosticCodes.PropRequiredMissing.value), "got $codes")
    }

    @Test
    fun `wrong value variant reports type mismatch`() {
        val codes = codesOf {
            node(TextType) { prop("text", Value.Int32(3)) }
        }

        assertTrue(codes.contains(DiagnosticCodes.PropTypeMismatch.value), "got $codes")
    }

    @Test
    fun `unknown enum entry reports enum entry invalid`() {
        val document = homeDocument {
            node(TextType) {
                prop("text", Value.Str("Hi"))
                prop("align", Value.Enum("Sideways"))
            }
        }.copy(enums = mapOf(TypeId("Align") to AlignDecl))

        val codes = analyzer.analyze(document).diagnostics.map { it.code.value }

        assertTrue(codes.contains(DiagnosticCodes.PropEnumEntryInvalid.value), "got $codes")
    }

    @Test
    fun `a schema-registered enum needs no declaration in the document`() {
        val codes = enumCodesOf("Center")

        assertTrue(codes.none { it == DiagnosticCodes.PropEnumEntryInvalid.value }, "got $codes")
    }

    @Test
    fun `the schema vocabulary wins over the document's`() {
        // `Sideways` is the only entry the document declares and the schema declares it as
        // nobody: one owner per `TypeId`, and the schema's is the one that counts.
        val codes = enumCodesOf("Sideways", declared = listOf("Sideways"))

        assertTrue(codes.contains(DiagnosticCodes.PropEnumEntryInvalid.value), "got $codes")
    }

    @Test
    fun `an enum neither side declares reports enum entry invalid`() {
        val codes = enumCodesOf("Sideways")

        assertTrue(codes.contains(DiagnosticCodes.PropEnumEntryInvalid.value), "got $codes")
    }

    @Test
    fun `out of range number reports range`() {
        val codes = codesOf {
            node(TextType) {
                prop("text", Value.Str("Hi"))
                prop("maxLines", Value.Int32(0))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.PropRange.value), "got $codes")
    }

    @Test
    fun `computed value on a refusing property reports not bindable`() {
        val codes = codesOf {
            node(TextType) {
                prop("text", Value.Str("Hi"))
                computed("tag", Expr.Const(Value.Str("x")))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.PropNotBindable.value), "got $codes")
    }

    @Test
    fun `non-finite number reports non-finite`() {
        val codes = codesOf {
            node(ColumnType) {
                prop("spacing", Value.Dp(Float.NaN))
                val title = node(TextType) { prop("text", Value.Str("Hi")) }
                slot("children", listOf(title))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.ValueNonFinite.value), "got $codes")
    }

    @Test
    fun `unregistered modifier reports modifier unknown`() {
        val codes = codesOf {
            node(ColumnType) {
                modifier("layout.ghost")
                val title = node(TextType) { prop("text", Value.Str("Hi")) }
                slot("children", listOf(title))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.ModifierUnknown.value), "got $codes")
    }

    @Test
    fun `scoped modifier outside its scope reports scope missing`() {
        val codes = codesOf {
            node(ColumnType) {
                modifier(WeightType, mapOf(PropertyKey("weight") to constOf(Value.Float32(1f))))
                val title = node(TextType) { prop("text", Value.Str("Hi")) }
                slot("children", listOf(title))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.ModifierScopeMissing.value), "got $codes")
    }

    @Test
    fun `scoped modifier inside its scope reports nothing`() {
        val codes = codesOf {
            node(ColumnType) {
                val title = node(TextType) {
                    prop("text", Value.Str("Hi"))
                    modifier(WeightType, mapOf(PropertyKey("weight") to constOf(Value.Float32(1f))))
                }
                slot("children", listOf(title))
            }
        }

        assertTrue(codes.none { it == DiagnosticCodes.ModifierScopeMissing.value }, "got $codes")
    }

    @Test
    fun `a scope reaches a grandchild, not only a direct child`() {
        val codes = codesOf {
            node(ColumnType) {
                val middle = node(ColumnType) {
                    val deep = node(TextType) {
                        prop("text", Value.Str("Deep"))
                        modifier(WeightType, mapOf(PropertyKey("weight") to constOf(Value.Float32(1f))))
                    }
                    slot("children", listOf(deep))
                }
                slot("children", listOf(middle))
            }
        }

        assertTrue(codes.none { it == DiagnosticCodes.ModifierScopeMissing.value }, "got $codes")
    }

    @Test
    fun `undeclared modifier argument reports arg invalid`() {
        val codes = codesOf {
            node(ColumnType) {
                modifier(PaddingType, mapOf(PropertyKey("bogus") to constOf(Value.Dp(4f))))
                val title = node(TextType) { prop("text", Value.Str("Hi")) }
                slot("children", listOf(title))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.ModifierArgInvalid.value), "got $codes")
    }

    @Test
    fun `a required modifier argument the document omits reports arg invalid`() {
        val codes = codesOf {
            node(ColumnType) {
                // `layout.size` needs both axes; one is the case the applier and codegen cannot
                // survive, so the pass has to name it rather than let it reach Compose.
                modifier(SizeType, mapOf(PropertyKey("width") to constOf(Value.Dp(10f))))
                val title = node(TextType) { prop("text", Value.Str("Hi")) }
                slot("children", listOf(title))
            }
        }

        assertTrue(codes.contains(DiagnosticCodes.ModifierArgInvalid.value), "got $codes")
    }

    @Test
    fun `both axes present leaves nothing to report`() {
        val codes = codesOf {
            node(ColumnType) {
                modifier(
                    SizeType,
                    mapOf(
                        PropertyKey("width") to constOf(Value.Dp(10f)),
                        PropertyKey("height") to constOf(Value.Dp(20f)),
                    ),
                )
                val title = node(TextType) { prop("text", Value.Str("Hi")) }
                slot("children", listOf(title))
            }
        }

        assertTrue(codes.none { it == DiagnosticCodes.ModifierArgInvalid.value }, "got $codes")
    }

    @Test
    fun `clean schema reports nothing`() {
        val codes = codesOf {
            node(ColumnType) {
                modifier(PaddingType, mapOf(PropertyKey("all") to constOf(Value.Dp(4f))))
                val title = node(TextType) {
                    prop("text", Value.Str("Hi"))
                    prop("maxLines", Value.Int32(3))
                }
                slot("children", listOf(title))
            }
        }

        assertTrue(codes.isEmpty(), "got $codes")
    }

    @Test
    fun `the valid schema view emits none of the code family`() {
        val codes = codesOf {
            node(ColumnType) {
                modifier(PaddingType, mapOf(PropertyKey("all") to constOf(Value.Dp(4f))))
                val title = node(TextType) {
                    prop("text", Value.Str("Hi"))
                    prop("maxLines", Value.Int32(3))
                }
                slot("children", listOf(title))
            }
        }

        assertTrue(codes.none { it == DiagnosticCodes.ComponentUnknown.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ComponentSlotUnknown.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ComponentSlotCardinality.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ComponentChildNotAllowed.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ComponentConflictingProperties.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.PropUnknown.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.PropRequiredMissing.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.PropTypeMismatch.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.PropEnumEntryInvalid.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.PropRange.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.PropNotBindable.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ValueNonFinite.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ModifierUnknown.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ModifierScopeMissing.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ModifierArgInvalid.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ModifierNotAllowed.value }, "got $codes")
    }

    @Test
    fun `a modifier on a component that refuses modifiers reports not allowed`() {
        val sealedType = ComponentType("test.Sealed")
        val sealedSchema =
            Schema.build<ComponentSpec, ModifierSpec, String, String, String> {
                walkingSkeleton()
                component(
                    componentSpec(sealedType, 1) {
                        metadata("Sealed", Category.Basic)
                        modifiers(ModifierPolicy.None)
                        composeCall(KotlinSymbol("test", "Sealed"))
                    },
                )
            }
        val sealedAnalyzer: Analyzer<String, String, String> = Analyzer(sealedSchema)

        fun sealedCodes(withModifier: Boolean): List<String> =
            sealedAnalyzer.analyze(
                homeDocument {
                    node(sealedType) {
                        if (withModifier) {
                            modifier(PaddingType, mapOf(PropertyKey("all") to constOf(Value.Dp(4f))))
                        }
                    }
                },
            ).diagnostics.map { it.code.value }

        assertTrue(
            sealedCodes(true).contains(DiagnosticCodes.ModifierNotAllowed.value),
            "got ${sealedCodes(true)}",
        )
        assertTrue(
            sealedCodes(false).none { it == DiagnosticCodes.ModifierNotAllowed.value },
            "got ${sealedCodes(false)}",
        )
    }

    @Test
    fun `an icon in the registered set is accepted and a stranger is refused`() {
        // §10:796: the (set, name) pair resolves through the schema's icon registry — the
        // case-shaped lookup no text pattern can spell, so the registry is the whole check.
        val setProp = schemaProp<String>("set", TypeRef.Str, required = true)
        val nameProp = schemaProp<String>("name", TypeRef.Str, required = true)
        val iconType = ComponentType("test.Icon")
        val iconSchema =
            Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
                iconSet(
                    IconSet(
                        "material",
                        mapOf("Home" to KotlinSymbol("androidx.compose.material.icons.filled", "Home")),
                    ),
                )
                component(
                    componentSpec(iconType, 1) {
                    metadata("Icon", Category.Basic)
                    property(setProp)
                    property(nameProp)
                    composeCall(KotlinSymbol("test", "Icon")) {
                        param(
                            "imageVector",
                            from = listOf(setProp.key, nameProp.key),
                            emit = ValueEmit.Icon(setProp.key, nameProp.key),
                        )
                    }
                },
            )
        }
        val iconAnalyzer = Analyzer(iconSchema)

        fun iconCodesOf(name: String): List<String> =
            iconAnalyzer.analyze(
                homeDocument {
                    node(iconType) {
                        prop("set", Value.Str("material"))
                        prop("name", Value.Str(name))
                    }
                },
            ).diagnostics.map { it.code.value }

        assertTrue(
            iconCodesOf("Home").none { it == DiagnosticCodes.PropIconUnregistered.value },
            "a registered icon was refused: got ${iconCodesOf("Home")}",
        )
        assertTrue(
            iconCodesOf("Ghost").contains(DiagnosticCodes.PropIconUnregistered.value),
            "got ${iconCodesOf("Ghost")}",
        )
    }

    @Test
    fun `an icon name reference resolves through its alias text`() {
        // The alias carries both parts of the pair, so the registry answer is the same one
        // the constant pair gets; a missing or malformed alias is the same refusal.
        val setProp = schemaProp<String>("set", TypeRef.Str, required = true)
        val nameProp = schemaProp<String>("name", TypeRef.Str, required = true, resourceKind = ResourceKind.Icon)
        val iconType = ComponentType("test.Icon")
        val iconSchema =
            Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
                iconSet(
                    IconSet(
                        "material",
                        mapOf("Home" to KotlinSymbol("androidx.compose.material.icons.filled", "Home")),
                    ),
                )
                component(
                    componentSpec(iconType, 1) {
                        metadata("Icon", Category.Basic)
                        property(setProp)
                        property(nameProp)
                        composeCall(KotlinSymbol("test", "Icon")) {
                            param(
                                "imageVector",
                                from = listOf(setProp.key, nameProp.key),
                                emit = ValueEmit.Icon(setProp.key, nameProp.key),
                            )
                        }
                    },
                )
            }
        val iconAnalyzer = Analyzer(iconSchema)

        fun aliasCodesOf(aliasText: String?): List<String> {
            val variants: List<ResourceVariant> =
                if (aliasText == null) {
                    emptyList()
                } else {
                    listOf(ResourceVariant(emptySet(), ResourceSource.Text(aliasText)))
                }
            val resources = mapOf(
                ResourceId("r_home_icon") to ResourceDecl(
                    ResourceId("r_home_icon"),
                    "home_icon",
                    ResourceKind.Icon,
                    variants,
                ),
            )
            return iconAnalyzer.analyze(
                homeDocument {
                    node(iconType) {
                        prop("set", Value.Str("material"))
                        prop("name", Value.Ref(RefKind.Resource, "r_home_icon"))
                    }
                }.copy(resources = resources),
            ).diagnostics.map { it.code.value }
        }

        assertTrue(
            aliasCodesOf("material/Home").none { it == DiagnosticCodes.PropIconUnregistered.value },
            "got ${aliasCodesOf("material/Home")}",
        )
        assertTrue(
            aliasCodesOf("material/Ghost").contains(DiagnosticCodes.PropIconUnregistered.value),
            "got ${aliasCodesOf("material/Ghost")}",
        )
        assertTrue(
            aliasCodesOf("Home").contains(DiagnosticCodes.PropIconUnregistered.value),
            "got ${aliasCodesOf("Home")}",
        )
        assertTrue(
            aliasCodesOf(null).contains(DiagnosticCodes.PropIconUnregistered.value),
            "got ${aliasCodesOf(null)}",
        )
    }

    @Test
    fun `breakpoint rows are checked against nodes slots and properties`() {
        // Rows reference nodes and declared slots/props; each broken reference is its own
        // diagnostic, and a valid set is carried onto the resolved document.
        var rootId: NodeId? = null
        val document = homeDocument {
            val root = node(ColumnType) {
                prop("spacing", Value.Dp(8f))
                val child = node(TextType) { prop("text", Value.Str("Hi")) }
                slot("children", listOf(child))
            }
            rootId = root
        }
        val root: NodeId = rootId!!

        fun codesOf(set: BreakpointSet?): List<String> =
            analyzer.analyze(document.copy(breakpoints = set)).diagnostics.map { it.code.value }

        val valid = BreakpointSet(
            listOf(
                BreakpointRow(
                    BreakpointClass.Expanded,
                    slotSelections = mapOf(root to setOf(SlotName("children"))),
                    propertyOverrides = mapOf(
                        root to mapOf(PropertyKey("spacing") to PropertyValue.Const(Value.Dp(16f))),
                    ),
                ),
            ),
        )
        val validResult = analyzer.analyze(document.copy(breakpoints = valid))
        assertTrue(
            validResult.diagnostics.none { it.code.value.startsWith("breakpoint.") },
            "got ${validResult.diagnostics}",
        )
        assertEquals(valid, validResult.resolved?.breakpoints)
        val validCodes: List<String> = validResult.diagnostics.map { it.code.value }
        assertTrue(validCodes.none { it == DiagnosticCodes.BreakpointRowOrder.value }, "got $validCodes")
        assertTrue(validCodes.none { it == DiagnosticCodes.BreakpointUnknownNode.value }, "got $validCodes")
        assertTrue(validCodes.none { it == DiagnosticCodes.BreakpointUnknownSlot.value }, "got $validCodes")
        assertTrue(validCodes.none { it == DiagnosticCodes.BreakpointUnknownProperty.value }, "got $validCodes")
        assertTrue(validCodes.none { it == DiagnosticCodes.BreakpointNonConstOverride.value }, "got $validCodes")

        fun rowWith(
            selections: Map<NodeId, Set<SlotName>> = emptyMap(),
            overrides: Map<NodeId, Map<PropertyKey, PropertyValue>> = emptyMap(),
        ): BreakpointSet = BreakpointSet(
            listOf(
                BreakpointRow(
                    BreakpointClass.Expanded,
                    slotSelections = selections,
                    propertyOverrides = overrides,
                ),
            ),
        )

        assertTrue(
            codesOf(rowWith(selections = mapOf(root to setOf(SlotName("nope")))))
                .contains(DiagnosticCodes.BreakpointUnknownSlot.value),
            "got ${codesOf(rowWith(selections = mapOf(root to setOf(SlotName("nope")))))}",
        )
        assertTrue(
            codesOf(
                rowWith(
                    overrides = mapOf(
                        root to mapOf(PropertyKey("nope") to PropertyValue.Const(Value.Dp(16f))),
                    ),
                ),
            ).contains(DiagnosticCodes.BreakpointUnknownProperty.value),
            "got ${codesOf(rowWith(overrides = mapOf(root to mapOf(PropertyKey("nope") to PropertyValue.Const(Value.Dp(16f))))))}",
        )
        assertTrue(
            codesOf(
                rowWith(
                    overrides = mapOf(
                        root to mapOf(
                            PropertyKey("spacing") to PropertyValue.Computed(Expr.Const(Value.Dp(16f))),
                        ),
                    ),
                ),
            ).contains(DiagnosticCodes.BreakpointNonConstOverride.value),
            "got ${codesOf(rowWith(overrides = mapOf(root to mapOf(PropertyKey("spacing") to PropertyValue.Computed(Expr.Const(Value.Dp(16f)))))))}",
        )
        assertTrue(
            codesOf(rowWith(selections = mapOf(NodeId("n_absent") to setOf(SlotName("children")))))
                .contains(DiagnosticCodes.BreakpointUnknownNode.value),
            "got ${codesOf(rowWith(selections = mapOf(NodeId("n_absent") to setOf(SlotName("children")))))}",
        )
        val unordered = BreakpointSet(
            listOf(BreakpointRow(BreakpointClass.Expanded), BreakpointRow(BreakpointClass.Compact)),
        )
        assertTrue(
            codesOf(unordered).contains(DiagnosticCodes.BreakpointRowOrder.value),
            "got ${codesOf(unordered)}",
        )
    }

    @Test
    fun `accessibility role and label are checked against the spec`() {
        // The rule reads the expected role off the spec's own default, so a local schema with
        // the same keys exercises it without the builtins pack.
        val actionType = ComponentType("test.Action")
        val glyphType = ComponentType("test.Glyph")
        val a11ySchema =
            Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
                component(
                    componentSpec(actionType, 1) {
                        metadata("Action", Category.Basic)
                        property(schemaProp<String?>("a11yLabel", TypeRef.Nullable(TypeRef.Str)))
                        property(
                            schemaProp<String>(
                                "a11yRole",
                                TypeRef.Str,
                                default = Value.Str("Button"),
                            ),
                        )
                        slot(SlotSpec(SlotName("content"), Cardinality.Many))
                        intrinsic()
                    },
                )
                component(
                    componentSpec(glyphType, 1) {
                        metadata("Glyph", Category.Basic)
                        property(
                            schemaProp<String?>(
                                "contentDescription",
                                TypeRef.Nullable(TypeRef.Str),
                            ),
                        )
                        intrinsic()
                    },
                )
            }
        val a11yAnalyzer = Analyzer(a11ySchema)

        fun codesOf(label: String?, role: String?): List<String> {
            val document = buildDocument("A11y") {
                page("Home", route = "home") {
                    node(actionType) {
                        if (label != null) prop("a11yLabel", Value.Str(label))
                        if (role != null) prop("a11yRole", Value.Str(role))
                        val glyph = node(glyphType) {}
                        slot("content", listOf(glyph))
                    }
                }
            }
            return a11yAnalyzer.analyze(document).diagnostics.map { it.code.value }
        }

        val unlabelled: List<String> = codesOf(null, null)
        assertTrue(
            unlabelled.contains(DiagnosticCodes.A11yLabelMissing.value),
            "icon-only action without a label warns, got $unlabelled",
        )
        assertTrue(unlabelled.none { it == DiagnosticCodes.A11yRoleMismatch.value }, "got $unlabelled")
        assertTrue(
            codesOf("Save", null).none { it == DiagnosticCodes.A11yLabelMissing.value },
            "an authored label answers the warning",
        )
        val contradicting: List<String> = codesOf("Save", "Checkbox")
        assertTrue(
            contradicting.contains(DiagnosticCodes.A11yRoleMismatch.value),
            "a role the spec does not default to is an error, got $contradicting",
        )
        assertTrue(
            codesOf("Save", "Button").none { it == DiagnosticCodes.A11yRoleMismatch.value },
            "the spec's own role is no contradiction",
        )
    }

    @Test
    fun `resource declarations carry a default locale and well-formed plural forms`() {
        fun codesOf(build: dev.rotalex.lutter.model.dsl.DocumentScope.() -> Unit): List<String> {
            val document = buildDocument("demo") {
                page(name = "Home", route = "home", id = PageId("p_home")) {
                    node(TextType) { prop("text", Value.Str("Hi")) }
                }
                build()
            }
            return analyzer.analyze(document).diagnostics.map { it.code.value }
        }

        val valid: List<String> = codesOf {
            resource("r_title", "Title", ResourceKind.String) {
                variant(emptySet(), ResourceSource.Text("Title"))
                variant(setOf(Qualifier.Locale("es")), ResourceSource.Text("Titulo"))
            }
            resource("r_items", "Items", ResourceKind.Plural) {
                variant(
                    emptySet(),
                    ResourceSource.Text(""),
                    plurals = mapOf(
                        PluralCategory.One to "one item",
                        PluralCategory.Other to "many items",
                    ),
                )
            }
        }
        assertTrue(valid.none { it == DiagnosticCodes.ResourceDefaultLocaleMissing.value }, "got $valid")
        assertTrue(valid.none { it == DiagnosticCodes.ResourcePluralOtherMissing.value }, "got $valid")
        assertTrue(valid.none { it == DiagnosticCodes.ResourcePluralsMisplaced.value }, "got $valid")
        assertTrue(valid.none { it == DiagnosticCodes.ResourceLocaleMalformed.value }, "got $valid")

        val noDefault: List<String> = codesOf {
            resource("r_title", "Title", ResourceKind.String) {
                variant(setOf(Qualifier.Locale("es")), ResourceSource.Text("Titulo"))
            }
        }
        assertTrue(
            noDefault.contains(DiagnosticCodes.ResourceDefaultLocaleMissing.value),
            "a string with only a locale variant has no floor, got $noDefault",
        )

        val noOther: List<String> = codesOf {
            resource("r_items", "Items", ResourceKind.Plural) {
                variant(
                    emptySet(),
                    ResourceSource.Text(""),
                    plurals = mapOf(PluralCategory.One to "one item"),
                )
            }
        }
        assertTrue(
            noOther.contains(DiagnosticCodes.ResourcePluralOtherMissing.value),
            "a plural without other strands every unlisted count, got $noOther",
        )

        val misplaced: List<String> = codesOf {
            resource("r_title", "Title", ResourceKind.String) {
                variant(
                    emptySet(),
                    ResourceSource.Text("Title"),
                    plurals = mapOf(PluralCategory.Other to "Titles"),
                )
            }
        }
        assertTrue(
            misplaced.contains(DiagnosticCodes.ResourcePluralsMisplaced.value),
            "forms on a string declaration are a second spelling, got $misplaced",
        )

        val malformed: List<String> = codesOf {
            resource("r_title", "Title", ResourceKind.String) {
                variant(emptySet(), ResourceSource.Text("Title"))
                variant(setOf(Qualifier.Locale("es--MX")), ResourceSource.Text("Titulo"))
            }
        }
        assertTrue(
            malformed.contains(DiagnosticCodes.ResourceLocaleMalformed.value),
            "a tag no platform could parse is refused where it is written, got $malformed",
        )
    }

    @Test
    fun `an async-bound state read in a modifier argument is refused`() {
        // The applier evaluates synchronously with no scope to suspend in, so the read that
        // is legal on a property would be a settled-value lie there (D47).
        val resultId = StateId("s_result")
        fun codesOf(readInModifier: Boolean): List<String> {
            val document = buildDocument("demo") {
                hostFunction("fetch", returns = TypeRef.Str, suspend = true)
                page(
                    name = "Home",
                    route = "home",
                    id = PageId("p_home"),
                    state = listOf(
                        StateDecl(resultId, "result", TypeRef.Str, initial = Value.Str("")),
                        StateDecl(StateId("s_plain"), "plain", TypeRef.Float32, initial = Value.Float32(1f)),
                    ),
                ) {
                    node(ColumnType) {
                        val trigger = node(TextType) {
                            prop("text", Value.Str("Fetch"))
                            event(
                                "onClick",
                                ActionSequence(
                                    listOf(
                                        ActionStep(
                                            ActionId("host.call"),
                                            args = mapOf(
                                                PropertyKey("name") to
                                                    PropertyValue.Const(Value.Str("fetch")),
                                                PropertyKey("result") to PropertyValue.Computed(
                                                    Expr.Ref(RefTarget.State(resultId)),
                                                ),
                                            ),
                                        ),
                                    ),
                                ),
                            )
                        }
                        val read = node(TextType) {
                            prop("text", Value.Str("Body"))
                            if (readInModifier) {
                                modifier(
                                    "layout.weight",
                                    mapOf(
                                        PropertyKey("weight") to PropertyValue.Computed(
                                            Expr.Ref(RefTarget.State(resultId)),
                                        ),
                                    ),
                                )
                            } else {
                                computed("text", Expr.Ref(RefTarget.State(resultId)))
                            }
                        }
                        slot("children", listOf(trigger, read))
                    }
                }
            }
            return analyzer.analyze(document).diagnostics.map { it.code.value }
        }

        val inModifier: List<String> = codesOf(readInModifier = true)
        assertTrue(
            inModifier.contains(DiagnosticCodes.AsyncNonSuspendRead.value),
            "the modifier read is refused, got $inModifier",
        )
        assertTrue(
            codesOf(readInModifier = false).none { it == DiagnosticCodes.AsyncNonSuspendRead.value },
            "the same read on a property is the document's to make",
        )
    }

    @Test
    fun `a resource reference whose kind disagrees with its property is refused`() {
        // §10:795's resource row: a resource-typed property takes a resource reference only
        // when the reference's kind is the one the spec declared; a matching one just passes.
        val titleProp = schemaProp<String>("title", TypeRef.Str, required = true, resourceKind = ResourceKind.String)
        val bannerType = ComponentType("test.Banner")
        val bannerSchema =
            Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
                component(
                    componentSpec(bannerType, 1) {
                        metadata("Banner", Category.Basic)
                        property(titleProp)
                        composeCall(KotlinSymbol("test", "Banner")) {
                            param("title", from = titleProp)
                        }
                    },
                )
            }
        val bannerAnalyzer = Analyzer(bannerSchema)

        fun bannerCodesOf(declKind: ResourceKind): List<String> {
            val resources = mapOf(
                ResourceId("r_welcome") to ResourceDecl(
                    ResourceId("r_welcome"),
                    "Welcome",
                    declKind,
                    listOf(ResourceVariant(emptySet(), ResourceSource.Text("Hello"))),
                ),
            )
            return bannerAnalyzer.analyze(
                homeDocument {
                    node(bannerType) {
                        prop("title", Value.Ref(RefKind.Resource, "r_welcome"))
                    }
                }.copy(resources = resources),
            ).diagnostics.map { it.code.value }
        }

        assertTrue(
            bannerCodesOf(ResourceKind.String).none { it == DiagnosticCodes.ResourceKindMismatch.value },
            "a matching resource was refused: got ${bannerCodesOf(ResourceKind.String)}",
        )
        assertTrue(
            bannerCodesOf(ResourceKind.Image).contains(DiagnosticCodes.ResourceKindMismatch.value),
            "got ${bannerCodesOf(ResourceKind.Image)}",
        )
    }

    // ---------------------------------------------------------------------------------
    // theme.component_unknown / theme.default_unknown / theme.default_type_mismatch /
    // theme.default_not_const / prop.default_shadowed — §14.2's defaults against the schema
    // ---------------------------------------------------------------------------------

    /** A document whose single theme carries [themeBlock] and whose page carries [pageBlock]. */
    private fun themedDocument(
        themeBlock: ThemeScope.() -> Unit,
        pageBlock: PageScope.() -> Unit = { node(ColumnType) { slot("children", emptyList()) } },
    ): UiDocument = buildDocument("demo") {
        theme("t", "Light", block = themeBlock)
        page(name = "Home", route = "home", id = PageId("p_home"), block = pageBlock)
    }

    private fun themeCodesOf(
        themeBlock: ThemeScope.() -> Unit,
        pageBlock: PageScope.() -> Unit = { node(ColumnType) { slot("children", emptyList()) } },
    ): List<String> =
        analyzer.analyze(themedDocument(themeBlock, pageBlock)).diagnostics.map { it.code.value }

    @Test
    fun `a default naming an unregistered component reports theme component unknown`() {
        val codes = themeCodesOf(themeBlock = {
            componentDefaults("m3.Ghost") {
                prop("spacing", Value.Dp(4f))
            }
        })

        assertTrue(codes.contains(DiagnosticCodes.ThemeComponentUnknown.value), "got $codes")
    }

    @Test
    fun `a default naming an undeclared property reports theme default unknown`() {
        val codes = themeCodesOf(themeBlock = {
            componentDefaults("core.Column") {
                prop("nope", Value.Dp(4f))
            }
        })

        assertTrue(codes.contains(DiagnosticCodes.ThemeDefaultUnknown.value), "got $codes")
    }

    @Test
    fun `a default of the wrong type reports theme default type mismatch`() {
        val codes = themeCodesOf(themeBlock = {
            componentDefaults("core.Column") {
                prop("spacing", Value.Str("big"))
            }
        })

        assertTrue(codes.contains(DiagnosticCodes.ThemeDefaultTypeMismatch.value), "got $codes")
    }

    @Test
    fun `a default whose value is not a constant reports theme default not const`() {
        val computed = PropertyValue.Computed(Expr.Ref(RefTarget.State(dev.rotalex.lutter.model.ids.StateId("s_x"))))
        val document = themedDocument(themeBlock = {
            componentDefaults("core.Column") {
                prop("spacing", Value.Dp(4f))
            }
        })
        val withComputed = document.copy(
            themes = document.themes.mapValues { (_, theme) ->
                theme.copy(
                    componentDefaults = mapOf(
                        ComponentType("core.Column") to mapOf(
                            PropertyKey("spacing") to computed,
                        ),
                    ),
                )
            },
        )

        val codes = analyzer.analyze(withComputed).diagnostics.map { it.code.value }

        assertTrue(codes.contains(DiagnosticCodes.ThemeDefaultNotConst.value), "got $codes")
    }

    @Test
    fun `a default the document shadows reports prop default shadowed`() {
        val codes = themeCodesOf(
            themeBlock = {
                componentDefaults("core.Column") {
                    prop("spacing", Value.Dp(12f))
                }
            },
            pageBlock = {
                node(ColumnType) {
                    prop("spacing", Value.Dp(4f))
                    slot("children", emptyList())
                }
            },
        )

        assertTrue(codes.contains(DiagnosticCodes.PropDefaultShadowed.value), "got $codes")
    }

    @Test
    fun `a theme default the document accepts reports nothing`() {
        val codes = themeCodesOf(themeBlock = {
            componentDefaults("core.Column") {
                prop("spacing", Value.Dp(12f))
                prop("axis", Value.Str("vertical"))
            }
        })

        assertTrue(codes.none { it == DiagnosticCodes.ThemeComponentUnknown.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ThemeDefaultUnknown.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ThemeDefaultTypeMismatch.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.ThemeDefaultNotConst.value }, "got $codes")
        assertTrue(codes.none { it == DiagnosticCodes.PropDefaultShadowed.value }, "got $codes")
    }
}
