package dev.rotalex.lutter.editor

import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editor.ui.PaddingShape
import dev.rotalex.lutter.editor.ui.paddingShapeWrite
import dev.rotalex.lutter.editor.ui.validateBuffer
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.ModifierEntry
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.BinaryOp
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.ModifierPolicy
import dev.rotalex.lutter.schema.component.component
import dev.rotalex.lutter.schema.component.componentSpec
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierEmit
import dev.rotalex.lutter.schema.modifier.ModifierMetadata
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.modifier.modifier
import dev.rotalex.lutter.schema.types.TypeSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The modifier catalog as a model: every registered modifier is addable, editable,
 * reorderable and removable in a context where it is legal — the registry-driven proof the
 * phase's acceptance asks for — and legality (policy, scopes, the align rule) is decided
 * before any composable renders. Duplicates are addressed by index throughout, unknown
 * entries survive unrelated writes verbatim, and what the pane writes is the record a
 * gesture writes.
 */
class ModifierCatalogModelTest {
    private val schema = BuiltinEngine.schema()

    private fun documentWith(
        parentType: String,
        slot: String = "children",
        leafModifiers: List<ModifierEntry> = emptyList(),
    ): UiDocument {
        val leaf =
            Node(
                id = LEAF,
                type = ComponentType("m3.Text"),
                props = mapOf(TEXT to HELLO),
                modifiers = leafModifiers,
            )
        val root =
            Node(
                id = ROOT,
                type = ComponentType(parentType),
                slots = mapOf(SlotName(slot) to listOf(LEAF)),
            )
        return UiDocument(
            meta = DocumentMeta("Catalog"),
            app = AppSpec("com.example.catalog", HOME),
            pages = mapOf(HOME to Page(id = HOME, name = "Home", route = "/home", root = ROOT)),
            components = emptyMap(),
            nodes = NodeTable.EMPTY.with(root).with(leaf),
        )
    }

    private fun differentValue(
        row: PropertyRow,
        seeded: Value,
    ): Value =
        when (seeded) {
            is Value.Dp -> {
                Value.Dp(if (seeded.v >= 124f) seeded.v - 4f else seeded.v + 4f)
            }

            is Value.Sp -> {
                Value.Sp(seeded.v + 1f)
            }

            is Value.Float32 -> {
                if (seeded.v == 1f) Value.Float32(0.5f) else Value.Float32(seeded.v + 1f)
            }

            is Value.Float64 -> {
                Value.Float64(seeded.v + 1.0)
            }

            is Value.Int32 -> {
                Value.Int32(seeded.v + 1)
            }

            is Value.Int64 -> {
                Value.Int64(seeded.v + 1L)
            }

            is Value.Bool -> {
                Value.Bool(!seeded.v)
            }

            is Value.Color -> {
                Value.Color(ColorArgb.parse("#FF112233"))
            }

            is Value.Enum -> {
                Value.Enum(row.enumOptions.first { it.name != seeded.entry }.name)
            }

            is Value.Str -> {
                Value.Str(seeded.v + "x")
            }

            is Value.Token -> {
                row.tokenOptions
                    .firstOrNull { it.name != seeded.name }
                    ?.let { Value.Token(seeded.kind, it.name) }
                    ?: seeded
            }

            is Value.ListOf -> {
                Value.ListOf(listOf(Value.Str("a")))
            }

            is Value.Icon -> {
                row.iconOptions
                    .firstOrNull()
                    ?.let { Value.Icon(it.set, it.name) }
                    ?: seeded
            }

            else -> {
                seeded
            }
        }

    /**
     * Applies a padding shape through the production write (`paddingShapeWrite`, the function
     * `shapeCommit` delegates to), seeding the committed pair the way the shape selector does:
     * the first shaped key already present, at its current value.
     */
    private fun applyPaddingShape(
        session: EditorSession,
        shape: PaddingShape,
        index: Int,
    ): PropertyWrite {
        val current = chain(session, LEAF)[index]
        val seedKey =
            current.args.keys.firstOrNull { it.value in shape.keys }
                ?: PropertyKey(shape.keys.first())
        val seededValue = current.args[seedKey]
        val written =
            if (seededValue != null) {
                paddingShapeWrite(current.args, shape, seedKey, seededValue)
            } else {
                paddingShapeWrite(current.args, shape, PropertyKey("none"), null)
            }
        return session.replaceModifierAt(LEAF, index, ModifierEntry(current.type, written))
    }

    private fun seededValue(row: PropertyRow): Value? =
        when (val state = row.state) {
            is PropertyRowState.Literal -> state.value
            is PropertyRowState.AbsentDefault -> state.value
            else -> null
        }

    private fun chain(
        session: EditorSession,
        at: NodeId = LEAF,
    ): List<ModifierEntry> =
        session.document.nodes
            .require(at)
            .modifiers

    @Test
    fun `every registered modifier can be added edited reordered and removed where it is legal`() {
        for (spec in schema.modifiers.all()) {
            val type = spec.type
            // A legal context: Row opens the weight scope and every align scopeEntry.
            val doc = documentWith("core.Row")
            val session = EditorSession.open(doc, schema)
            val model = assertNotNull(Inspector.of(doc, schema, LEAF), "model for $type")
            val entry = model.modifierCatalog.single { it.type == type }
            assertTrue(entry.available, "$type should be available in a Row: ${entry.unavailableReason}")

            val seededArgs: Map<PropertyKey, PropertyValue> =
                if (type == PADDING) {
                    mapOf(ALL to PropertyValue.Const(Value.Dp(8f)))
                } else {
                    entry.args.associate { row ->
                        val seeded =
                            assertNotNull(seededValue(row), "no seed for $type.${row.key.value}")
                        row.key to PropertyValue.Const(seeded)
                    }
                }
            assertTrue(
                session.addModifier(LEAF, ModifierEntry(type, seededArgs)) is PropertyWrite.Applied,
                "adding $type",
            )
            assertEquals(type, chain(session).last().type)

            val analysis = Analyzer(schema).analyze(session.document)
            val resolved =
                assertNotNull(analysis.resolved, "added $type must analyze clean: ${analysis.diagnostics}")
            assertTrue(
                generatedCode(schema, resolved, "com.example.catalog").files.isNotEmpty(),
                "added $type must generate",
            )

            val index = chain(session).lastIndex
            for (row in entry.args) {
                if (type == PADDING && row.key != ALL) {
                    val cleaned =
                        session.replaceModifierAt(
                            LEAF,
                            index,
                            ModifierEntry(
                                type,
                                mapOf(row.key to PropertyValue.Const(Value.Dp(4f))),
                            ),
                        )
                    assertTrue(
                        cleaned is PropertyWrite.Applied,
                        "editing padding axis $type.${row.key.value} to a clean single-axis shape",
                    )
                    assertEquals(
                        mapOf(row.key to PropertyValue.Const(Value.Dp(4f))),
                        chain(session)[index].args,
                        "exact written shape for padding axis $type.${row.key.value}",
                    )
                    val axisAnalysis = Analyzer(schema).analyze(session.document)
                    val axisResolved =
                        assertNotNull(
                            axisAnalysis.resolved,
                            "padding axis $type.${row.key.value} must analyze clean: ${axisAnalysis.diagnostics}",
                        )
                    val axisFiles =
                        generatedCode(schema, axisResolved, "com.example.catalog").files
                    assertTrue(
                        axisFiles.isNotEmpty() &&
                            axisFiles.any { it.content.contains("4.0.dp") },
                        "edited padding axis $type.${row.key.value} must generate 4.0.dp",
                    )
                } else {
                    val seeded = assertNotNull(seededValue(row), "no seed for $type.${row.key.value}")
                    val edited = differentValue(row, seeded)
                    assertTrue(edited != seeded, "edit variant for $type.${row.key.value} must differ from the seed")
                    assertTrue(
                        session.setModifierArgAt(
                            LEAF,
                            index,
                            row.key,
                            PropertyValue.Const(edited),
                        ) is PropertyWrite.Applied,
                        "editing $type.${row.key.value}",
                    )
                    assertEquals(
                        PropertyValue.Const(edited),
                        chain(session)[index].args[row.key],
                        "edit $type.${row.key.value}",
                    )
                    val afterEdit = Analyzer(schema).analyze(session.document)
                    val afterResolved =
                        assertNotNull(
                            afterEdit.resolved,
                            "edited $type.${row.key.value} must analyze clean: ${afterEdit.diagnostics}",
                        )
                    assertTrue(
                        generatedCode(schema, afterResolved, "com.example.catalog").files.isNotEmpty(),
                        "edited $type.${row.key.value} must generate",
                    )
                }
            }

            val other =
                if (type == ModifierType("layout.fillMaxSize")) {
                    ModifierEntry(
                        ModifierType("layout.padding"),
                        mapOf(PropertyKey("all") to PropertyValue.Const(Value.Dp(8f))),
                    )
                } else {
                    ModifierEntry(ModifierType("layout.fillMaxSize"), emptyMap())
                }
            assertTrue(session.addModifier(LEAF, other) is PropertyWrite.Applied, "second entry for $type")
            assertTrue(session.moveModifier(LEAF, 0, 1) is PropertyWrite.Applied, "reordering $type")
            assertEquals(other.type, chain(session)[0].type)
            assertEquals(type, chain(session)[1].type)

            assertTrue(session.removeModifierAt(LEAF, 1) is PropertyWrite.Applied, "removing $type")
            assertEquals(listOf(other.type), chain(session).map { it.type })
        }
    }

    @Test
    fun `a Dialog offers no addable modifier and says why`() {
        val doc =
            UiDocument(
                meta = DocumentMeta("Dialog"),
                app = AppSpec("com.example.catalog", HOME),
                pages = mapOf(HOME to Page(id = HOME, name = "Home", route = "/home", root = ROOT)),
                components = emptyMap(),
                nodes =
                    NodeTable.EMPTY.with(
                        Node(id = ROOT, type = ComponentType("m3.Dialog"), props = mapOf(TEXT to HELLO)),
                    ),
            )
        val model = assertNotNull(Inspector.of(doc, schema, ROOT))
        assertTrue(!model.acceptsModifiers)
        assertTrue(model.modifierCatalog.isNotEmpty())
        assertTrue(model.modifierCatalog.none { it.available })
        assertTrue(model.modifierCatalog.all { it.unavailableReason == "Not allowed on Dialog" })
    }

    @Test
    fun `Only and Except policies gate the catalog on a synthetic spec`() {
        fun synthetic(policy: ModifierPolicy) =
            Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
                component(
                    componentSpec(LABEL, 1) {
                        metadata("Label", Category.Basic)
                        property(prop<String>(TEXT.value, TypeRef.Str, required = true))
                        modifiers(policy)
                        intrinsic()
                    },
                )
                modifier(
                    ModifierSpec(
                        type = PADDING,
                        metadata = ModifierMetadata("Padding"),
                        params = listOf(prop<Float>(ALL.value, TypeRef.Dp)),
                        emit = ModifierEmit(KotlinSymbol("androidx.compose.foundation.layout", "padding")),
                    ),
                )
                modifier(
                    ModifierSpec(
                        type = ModifierType("layout.fillMaxSize"),
                        metadata = ModifierMetadata("Fill"),
                        params = emptyList(),
                        emit = ModifierEmit(KotlinSymbol("androidx.compose.foundation.layout", "fillMaxSize")),
                    ),
                )
            }

        val onlyDoc = editorDocument()
        val onlyModel =
            assertNotNull(Inspector.of(onlyDoc, synthetic(ModifierPolicy.Only(setOf(PADDING))), LEAF))
        assertTrue(onlyModel.modifierCatalog.single { it.type == PADDING }.available)
        assertTrue(!onlyModel.modifierCatalog.single { it.type.value == "layout.fillMaxSize" }.available)

        val exceptModel =
            assertNotNull(Inspector.of(onlyDoc, synthetic(ModifierPolicy.Except(setOf(PADDING))), LEAF))
        assertTrue(!exceptModel.modifierCatalog.single { it.type == PADDING }.available)
        assertTrue(exceptModel.modifierCatalog.single { it.type.value == "layout.fillMaxSize" }.available)
    }

    @Test
    fun `weight needs a Row parent and align needs an aligning ancestor`() {
        val weight = ModifierType("layout.weight")
        val align = ModifierType("layout.align")

        val inColumn = assertNotNull(Inspector.of(documentWith("core.Column"), schema, LEAF))
        assertTrue(!inColumn.modifierCatalog.single { it.type == weight }.available)
        assertEquals(
            "Needs a Row parent",
            inColumn.modifierCatalog.single { it.type == weight }.unavailableReason,
        )
        assertTrue(inColumn.modifierCatalog.single { it.type == align }.available)

        val inRow = assertNotNull(Inspector.of(documentWith("core.Row"), schema, LEAF))
        assertTrue(inRow.modifierCatalog.single { it.type == weight }.available)

        val inFlowRow = assertNotNull(Inspector.of(documentWith("core.FlowRow"), schema, LEAF))
        assertTrue(inFlowRow.modifierCatalog.single { it.type == weight }.available)

        val rootDoc =
            UiDocument(
                meta = DocumentMeta("Root"),
                app = AppSpec("com.example.catalog", HOME),
                pages = mapOf(HOME to Page(id = HOME, name = "Home", route = "/home", root = ROOT)),
                components = emptyMap(),
                nodes =
                    NodeTable.EMPTY.with(
                        Node(id = ROOT, type = ComponentType("m3.Text"), props = mapOf(TEXT to HELLO)),
                    ),
            )
        val atRoot = assertNotNull(Inspector.of(rootDoc, schema, ROOT))
        assertTrue(!atRoot.modifierCatalog.single { it.type == align }.available)

        val inCard =
            assertNotNull(
                Inspector.of(documentWith("m3.Card", slot = "content"), schema, LEAF),
            )
        assertTrue(inCard.modifierCatalog.single { it.type == align }.available)

        val inBox = assertNotNull(Inspector.of(documentWith("core.Box"), schema, LEAF))
        assertTrue(inBox.modifierCatalog.single { it.type == align }.available)

        val inBoxWithConstraints =
            assertNotNull(
                Inspector.of(documentWith("core.BoxWithConstraints", slot = "content"), schema, LEAF),
            )
        assertTrue(inBoxWithConstraints.modifierCatalog.single { it.type == align }.available)
    }

    @Test
    fun `catalog search filters and groups in prefix order`() {
        val doc = documentWith("core.Row")
        val model = assertNotNull(Inspector.of(doc, schema, LEAF))
        val groups = model.modifierCatalog.map { it.group }.distinct()
        assertEquals(listOf("layout", "decoration", "interaction"), groups)

        assertEquals(
            listOf(ModifierType("layout.padding")),
            Inspector.filterCatalog(model.modifierCatalog, "pad").map { it.type },
        )
        assertTrue(Inspector.filterCatalog(model.modifierCatalog, "zzz").isEmpty())
        assertEquals(model.modifierCatalog.size, Inspector.filterCatalog(model.modifierCatalog, "  ").size)
        assertTrue(
            Inspector.filterCatalog(model.modifierCatalog, "width").any {
                it.type == ModifierType("layout.size")
            },
        )
    }

    @Test
    fun `the second of two same-type entries edits removes moves and duplicates independently`() {
        val first =
            ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(8f))))
        val second =
            ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(16f))))
        val session =
            EditorSession.open(
                documentWith("core.Column", leafModifiers = listOf(first, second)),
                schema,
            )

        assertEquals(
            2,
            assertNotNull(Inspector.of(session.document, schema, LEAF))
                .modifierCatalog
                .single {
                    it.type ==
                        PADDING
                }.inChain,
        )

        assertTrue(
            session.setModifierArgAt(LEAF, 1, ALL, PropertyValue.Const(Value.Dp(24f))) is PropertyWrite.Applied,
        )
        assertEquals(PropertyValue.Const(Value.Dp(8f)), chain(session)[0].args[ALL])
        assertEquals(PropertyValue.Const(Value.Dp(24f)), chain(session)[1].args[ALL])

        assertTrue(session.duplicateModifierAt(LEAF, 1) is PropertyWrite.Applied)
        assertEquals(3, chain(session).size)
        assertEquals(chain(session)[1], chain(session)[2])

        assertTrue(session.moveModifier(LEAF, 2, 0) is PropertyWrite.Applied)
        assertEquals(PropertyValue.Const(Value.Dp(24f)), chain(session)[0].args[ALL])

        assertTrue(session.removeModifierAt(LEAF, 0) is PropertyWrite.Applied)
        assertEquals(
            listOf(
                ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(8f)))),
                ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(24f)))),
            ),
            chain(session),
        )
    }

    @Test
    fun `an unknown entry renders as expressions and survives unrelated chain writes verbatim`() {
        val unknownType = ModifierType("plugin.customGlow")
        val computed =
            PropertyValue.Computed(
                Expr.Binary(
                    op = BinaryOp.Add,
                    left =
                        Expr.Ref(
                            RefTarget.State(
                                dev.rotalex.lutter.model.ids
                                    .StateId("s_glow"),
                            ),
                        ),
                    right = Expr.Const(Value.Int32(1)),
                ),
            )
        val unknown = ModifierEntry(unknownType, mapOf(PropertyKey("strength") to computed))
        val padding = ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(8f))))
        val session =
            EditorSession.open(
                documentWith("core.Column", leafModifiers = listOf(unknown, padding)),
                schema,
            )

        val model = assertNotNull(Inspector.of(session.document, schema, LEAF))
        val row = model.modifiers.single { it.type == unknownType }
        assertTrue(!row.known)
        assertEquals(listOf("strength"), row.args.map { it.key.value })

        assertTrue(session.setModifierArgAt(LEAF, 1, ALL, PropertyValue.Const(Value.Dp(12f))) is PropertyWrite.Applied)
        assertEquals(unknown, chain(session)[0])

        assertTrue(session.moveModifier(LEAF, 1, 0) is PropertyWrite.Applied)
        assertEquals(unknown, chain(session)[1])

        assertTrue(session.removeModifierAt(LEAF, 0) is PropertyWrite.Applied)
        assertEquals(listOf(unknown), chain(session))
    }

    @Test
    fun `a pane-written offset is the record a gesture writes`() {
        val offset = ModifierType("layout.offset")
        val x = PropertyKey("x")
        val y = PropertyKey("y")
        val gestureArgs =
            mapOf<PropertyKey, PropertyValue>(
                x to PropertyValue.Const(Value.Dp(3f)),
                y to PropertyValue.Const(Value.Dp(4f)),
            )

        val gestureSession = EditorSession.open(documentWith("core.Column"), schema)
        assertTrue(gestureSession.moveBy(LEAF, 3f, 4f) is CommandResult.Ok)
        val gestureEntry = chain(gestureSession).single()
        assertEquals(ModifierEntry(offset, gestureArgs), gestureEntry)

        val gestureModel = assertNotNull(Inspector.of(gestureSession.document, schema, LEAF))
        val paneRow = gestureModel.modifiers.single { it.type == offset }
        assertEquals(
            Value.Dp(3f),
            (paneRow.args.single { it.key == x }.state as PropertyRowState.Literal).value,
        )

        val paneSession = EditorSession.open(documentWith("core.Column"), schema)
        assertTrue(paneSession.addModifier(LEAF, ModifierEntry(offset, gestureArgs)) is PropertyWrite.Applied)
        assertEquals(gestureEntry, chain(paneSession).single())

        assertTrue(
            paneSession.setModifierArgAt(LEAF, 0, x, PropertyValue.Const(Value.Dp(9f))) is PropertyWrite.Applied,
        )
        assertEquals(
            ModifierEntry(offset, gestureArgs + (x to PropertyValue.Const(Value.Dp(9f)))),
            chain(paneSession).single(),
        )

        val resizeSession = EditorSession.open(documentWith("core.Column"), schema)
        assertTrue(resizeSession.resizeBy(LEAF, 120f, 90f, 0f, 0f) is CommandResult.Ok)
        val sizeEntry = chain(resizeSession).single()
        assertEquals(ModifierType("layout.size"), sizeEntry.type)
        val paneResizeSession = EditorSession.open(documentWith("core.Column"), schema)
        assertTrue(paneResizeSession.addModifier(LEAF, sizeEntry) is PropertyWrite.Applied)
        assertEquals(sizeEntry, chain(paneResizeSession).single())
    }

    @Test
    fun `a UI-built chain generates and resolves like the hand-built document`() {
        val built = ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(12f))))
        val filled = ModifierEntry(ModifierType("layout.fillMaxWidth"), emptyMap())
        val handBuilt = documentWith("core.Column", leafModifiers = listOf(built, filled))

        val session = EditorSession.open(documentWith("core.Column"), schema)
        assertTrue(
            session.addModifier(
                LEAF,
                ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(8f)))),
            ) is PropertyWrite.Applied,
        )
        assertTrue(
            session.setModifierArgAt(LEAF, 0, ALL, PropertyValue.Const(Value.Dp(12f))) is PropertyWrite.Applied,
        )
        assertTrue(session.addModifier(LEAF, filled) is PropertyWrite.Applied)

        fun resolved(document: UiDocument) = assertNotNull(Analyzer(schema).analyze(document).resolved)

        val typedFiles =
            generatedCode(schema, resolved(session.document), "com.example.catalog").files.map { it.path to it.content }
        val handFiles =
            generatedCode(schema, resolved(handBuilt), "com.example.catalog").files.map { it.path to it.content }
        assertEquals(handFiles, typedFiles)

        val handResolved = resolved(handBuilt)
        assertEquals(
            handResolved,
            resolved(session.document).copy(schemaRevision = handResolved.schemaRevision),
        )
    }

    @Test
    fun `catalog seeds carry the enum variant for enum parameters`() {
        val model = assertNotNull(Inspector.of(documentWith("core.Row"), schema, LEAF))
        val align = model.modifierCatalog.single { it.type.value == "layout.align" }
        assertEquals(
            Value.Enum("Center"),
            seededValue(align.args.single()),
            "align seed",
        )
        val clip = model.modifierCatalog.single { it.type.value == "decoration.clip" }
        assertEquals(
            Value.Enum("Rectangle"),
            seededValue(clip.args.single { it.key.value == "shape" }),
            "clip seed",
        )
    }

    @Test
    fun `seeded padding axis falls back to the surviving axis`() {
        assertEquals(
            PropertyValue.Const(Value.Dp(20f)),
            dev.rotalex.lutter.editor.ui.seededPaddingAxis(
                mapOf(PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(20f))),
                "vertical",
            ),
        )
        assertEquals(
            PropertyValue.Const(Value.Dp(12f)),
            dev.rotalex.lutter.editor.ui.seededPaddingAxis(
                mapOf(PropertyKey("vertical") to PropertyValue.Const(Value.Dp(12f))),
                "horizontal",
            ),
        )
    }

    @Test
    fun `add validation blocks a wrong variant in a typed parameter`() {
        val model = assertNotNull(Inspector.of(documentWith("core.Row"), schema, LEAF))
        val align = model.modifierCatalog.single { it.type.value == "layout.align" }
        val problems =
            validateBuffer(
                align,
                mapOf(
                    PropertyKey("alignment") to PropertyValue.Const(Value.Str("BottomLeft")),
                ),
                false,
                PaddingShape.All,
            )
        assertEquals(listOf("alignment has the wrong kind of value"), problems)
    }

    @Test
    fun `every provides mapping gates weight and align where the slot provides them`() {
        val weight = ModifierType("layout.weight")
        val align = ModifierType("layout.align")

        fun availability(
            parent: String,
            slot: String,
        ): Pair<Boolean, Boolean> {
            val model = assertNotNull(Inspector.of(documentWith(parent, slot = slot), schema, LEAF))
            return model.modifierCatalog.single { it.type == weight }.available to
                model.modifierCatalog.single { it.type == align }.available
        }

        assertEquals(false to true, availability("m3.NavigationRail", "content"))
        assertEquals(true to true, availability("m3.NavigationBar", "content"))
        assertEquals(false to true, availability("core.FlowColumn", "children"))
        assertEquals(true to true, availability("m3.Button", "content"))
        assertEquals(false to true, availability("m3.BottomSheet", "content"))
    }

    @Test
    fun `weight stays available with a Row grandparent behind a Column parent`() {
        val column =
            Node(
                id = ROOT,
                type = ComponentType("core.Row"),
                slots = mapOf(CHILDREN to listOf(NodeId("n_mid"))),
            )
        val mid =
            Node(
                id = NodeId("n_mid"),
                type = ComponentType("core.Column"),
                slots = mapOf(CHILDREN to listOf(LEAF)),
            )
        val leaf =
            Node(
                id = LEAF,
                type = ComponentType("m3.Text"),
                props = mapOf(TEXT to HELLO),
            )
        val doc =
            UiDocument(
                meta = DocumentMeta("Nested"),
                app = AppSpec("com.example.catalog", HOME),
                pages = mapOf(HOME to Page(id = HOME, name = "Home", route = "/home", root = ROOT)),
                components = emptyMap(),
                nodes =
                    NodeTable.EMPTY
                        .with(column)
                        .with(mid)
                        .with(leaf),
            )
        val model = assertNotNull(Inspector.of(doc, schema, LEAF))
        assertTrue(
            model.modifierCatalog.single { it.type.value == "layout.weight" }.available,
            "scopes union along the ancestor chain, as ScopeAnalysis computes them",
        )
        assertTrue(model.modifierCatalog.single { it.type.value == "layout.align" }.available)
    }

    @Test
    fun `a plugin prefix modifier groups after the builtin prefixes and is searchable`() {
        val custom =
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
                        type = PADDING,
                        metadata = ModifierMetadata("Padding"),
                        params = listOf(prop<Float>(ALL.value, TypeRef.Dp)),
                        emit = ModifierEmit(KotlinSymbol("androidx.compose.foundation.layout", "padding")),
                    ),
                )
                modifier(
                    ModifierSpec(
                        type = ModifierType("plugin.docker"),
                        metadata = ModifierMetadata("Docker", "A plugin modifier"),
                        params = emptyList(),
                        emit = ModifierEmit(KotlinSymbol("com.example.plugin", "docker")),
                    ),
                )
            }
        val model = assertNotNull(Inspector.of(editorDocument(), custom, LEAF))
        assertEquals(listOf("layout", "plugin"), model.modifierCatalog.map { it.group }.distinct())
        assertEquals(
            listOf(ModifierType("plugin.docker")),
            Inspector.filterCatalog(model.modifierCatalog, "docker").map { it.type },
        )
    }

    @Test
    fun `a cyclic document cannot hang the inspector scope walk`() {
        val midId = NodeId("n_mid")
        val root =
            Node(
                id = ROOT,
                type = ComponentType("core.Row"),
                slots = mapOf(CHILDREN to listOf(midId)),
            )
        val mid =
            Node(
                id = midId,
                type = ComponentType("core.Column"),
                slots = mapOf(CHILDREN to listOf(ROOT, LEAF)),
            )
        val leaf =
            Node(
                id = LEAF,
                type = ComponentType("m3.Text"),
                props = mapOf(TEXT to HELLO),
            )
        val doc =
            UiDocument(
                meta = DocumentMeta("Cyclic"),
                app = AppSpec("com.example.catalog", HOME),
                pages = mapOf(HOME to Page(id = HOME, name = "Home", route = "/home", root = ROOT)),
                components = emptyMap(),
                nodes =
                    NodeTable.EMPTY
                        .with(root)
                        .with(mid)
                        .with(leaf),
            )
        val model = assertNotNull(Inspector.of(doc, schema, LEAF))
        assertTrue(model.modifierCatalog.single { it.type.value == "layout.weight" }.available)
    }

    @Test
    fun `padding all sixteen to horizontal plus vertical writes both axes at sixteen`() {
        val session =
            EditorSession.open(
                documentWith(
                    "core.Column",
                    leafModifiers =
                        listOf(ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(16f))))),
                ),
                schema,
            )
        assertTrue(
            applyPaddingShape(session, PaddingShape.HorizontalVertical, 0) is PropertyWrite.Applied,
        )
        assertEquals(
            mapOf(
                PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(16f)),
                PropertyKey("vertical") to PropertyValue.Const(Value.Dp(16f)),
            ),
            chain(session).single().args,
        )
    }

    @Test
    fun `padding all sixteen to horizontal writes only horizontal sixteen`() {
        val session =
            EditorSession.open(
                documentWith(
                    "core.Column",
                    leafModifiers =
                        listOf(ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(16f))))),
                ),
                schema,
            )
        assertTrue(
            applyPaddingShape(session, PaddingShape.Horizontal, 0) is PropertyWrite.Applied,
        )
        assertEquals(
            mapOf(PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(16f))),
            chain(session).single().args,
        )
    }

    @Test
    fun `padding horizontal twenty to horizontal plus vertical seeds vertical from the surviving axis`() {
        val session =
            EditorSession.open(
                documentWith(
                    "core.Column",
                    leafModifiers =
                        listOf(
                            ModifierEntry(
                                PADDING,
                                mapOf(PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(20f))),
                            ),
                        ),
                ),
                schema,
            )
        assertTrue(
            applyPaddingShape(session, PaddingShape.HorizontalVertical, 0) is PropertyWrite.Applied,
        )
        assertEquals(
            mapOf(
                PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(20f)),
                PropertyKey("vertical") to PropertyValue.Const(Value.Dp(20f)),
            ),
            chain(session).single().args,
        )
    }

    @Test
    fun `padding vertical twelve to horizontal plus vertical seeds horizontal from the surviving axis`() {
        val session =
            EditorSession.open(
                documentWith(
                    "core.Column",
                    leafModifiers =
                        listOf(
                            ModifierEntry(
                                PADDING,
                                mapOf(PropertyKey("vertical") to PropertyValue.Const(Value.Dp(12f))),
                            ),
                        ),
                ),
                schema,
            )
        assertTrue(
            applyPaddingShape(session, PaddingShape.HorizontalVertical, 0) is PropertyWrite.Applied,
        )
        assertEquals(
            mapOf(
                PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(12f)),
                PropertyKey("vertical") to PropertyValue.Const(Value.Dp(12f)),
            ),
            chain(session).single().args,
        )
    }

    @Test
    fun `padding horizontal twenty to all writes all twenty`() {
        val session =
            EditorSession.open(
                documentWith(
                    "core.Column",
                    leafModifiers =
                        listOf(
                            ModifierEntry(
                                PADDING,
                                mapOf(PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(20f))),
                            ),
                        ),
                ),
                schema,
            )
        assertTrue(applyPaddingShape(session, PaddingShape.All, 0) is PropertyWrite.Applied)
        assertEquals(
            mapOf(PropertyKey("all") to PropertyValue.Const(Value.Dp(20f))),
            chain(session).single().args,
        )
    }

    @Test
    fun `padding shape commit with a shadowed all writes the exact shape and no all`() {
        val session =
            EditorSession.open(
                documentWith(
                    "core.Column",
                    leafModifiers =
                        listOf(
                            ModifierEntry(
                                PADDING,
                                mapOf(
                                    ALL to PropertyValue.Const(Value.Dp(16f)),
                                    PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(20f)),
                                ),
                            ),
                        ),
                ),
                schema,
            )
        assertTrue(
            applyPaddingShape(session, PaddingShape.HorizontalVertical, 0) is PropertyWrite.Applied,
        )
        assertEquals(
            mapOf(
                PropertyKey("horizontal") to PropertyValue.Const(Value.Dp(20f)),
                PropertyKey("vertical") to PropertyValue.Const(Value.Dp(16f)),
            ),
            chain(session).single().args,
            "the shadowed all is gone; vertical seeds from all before the surviving axis",
        )
    }

    @Test
    fun `one completed chain operation is one undo step`() {
        val session = EditorSession.open(documentWith("core.Column"), schema)
        assertTrue(
            session.addModifier(
                LEAF,
                ModifierEntry(PADDING, mapOf(ALL to PropertyValue.Const(Value.Dp(8f)))),
            ) is PropertyWrite.Applied,
        )
        assertEquals(1, chain(session).size)
        assertTrue(session.undo())
        assertTrue(chain(session).isEmpty())
    }
}
