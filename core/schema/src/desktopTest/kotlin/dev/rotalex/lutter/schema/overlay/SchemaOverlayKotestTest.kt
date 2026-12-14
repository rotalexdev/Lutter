package dev.rotalex.lutter.schema.overlay

import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.doc.SlotDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.component.Cardinality
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.CodegenBinding
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.SpecOrigin
import dev.rotalex.lutter.schema.component.component
import dev.rotalex.lutter.schema.component.componentSpec
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The overlay contract as a Kotest spec, mirroring `SchemaOverlayTest`
 * assertion for assertion.
 *
 * Seventh file of the T2 migration inside `:core:schema`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class SchemaOverlayKotestTest :
    FunSpec({

        val columnSpec: ComponentSpec =
            componentSpec(ComponentType("core.Column"), version = 1) {
                metadata(displayName = "Column", category = Category.Layout)
                intrinsic()
            }

        val cardDecl: ComponentDecl =
            ComponentDecl(
                id = ComponentDeclId("card"),
                name = "Card",
                params = listOf(ParamDecl(ParamName("title"), TypeRef.Str)),
                slots = listOf(SlotDecl(SlotName("content"))),
                root = NodeId("n1"),
            )

        fun document(
            decl: ComponentDecl = cardDecl,
            versions: Map<ComponentType, Int> = emptyMap(),
        ): UiDocument =
            UiDocument(
                meta = DocumentMeta(name = "test", componentVersions = versions),
                app = AppSpec(packageName = "com.example", startPage = PageId("home")),
                pages = emptyMap(),
                components = mapOf(decl.id to decl),
                nodes = NodeTable.EMPTY,
            )

        fun overlay(document: UiDocument = document()): SchemaOverlay<String, String, String, String> {
            val schema: Schema<ComponentSpec, String, String, String, String> =
                Schema.build<ComponentSpec, String, String, String, String> {
                    component(columnSpec)
                    modifier(ModifierType("layout.padding"), "padding")
                }
            return SchemaOverlay(schema, document)
        }

        test("a declaration synthesizes beside the static schema") {
            val view =
                overlay()

            view.components.require(ComponentType("core.Column")) shouldBeSameInstanceAs columnSpec
            val card =
                view.components.require(ComponentType("doc.card"))
            card.properties.map { it.key } shouldBe listOf(PropertyKey("title"))
            card.properties.single().required shouldBe true
            card.slots.single().cardinality shouldBe Cardinality.Many
            card.slots.single().provides shouldBe emptySet()
            card.codegen.shouldBeInstanceOf<CodegenBinding.Intrinsic>()
            card.origin shouldBe SpecOrigin.Document(ComponentDeclId("card"))
            card.version shouldBe 1
        }

        test("the recorded contract version wins over the default") {
            val view =
                overlay(document(versions = mapOf(ComponentType("doc.card") to 3)))

            view.components.require(ComponentType("doc.card")).version shouldBe 3
        }

        test("the other four registries delegate untouched") {
            val view =
                overlay()

            view.modifiers.require(ModifierType("layout.padding")) shouldBe "padding"
            view.actions.all() shouldBe emptyList()
            view.functions.all() shouldBe emptyList()
            view.types.all() shouldBe emptyList()
        }

        test("a static doc key fails naming the reservation") {
            val shadow: ComponentSpec =
                componentSpec(ComponentType("doc.card"), version = 1) {
                    metadata(displayName = "Shadow", category = Category.Basic)
                    intrinsic()
                }
            val schema: Schema<ComponentSpec, String, String, String, String> =
                Schema.build<ComponentSpec, String, String, String, String> {
                    component(shadow)
                }

            val failure =
                shouldThrow<IllegalStateException> {
                    SchemaOverlay(schema, document())
                }

            ("doc.card" in failure.message.orEmpty()) shouldBe true
        }

        test("an unknown component fails at read time") {
            val view =
                overlay()

            shouldThrow<NoSuchElementException> {
                view.components.require(ComponentType("doc.missing"))
            }
        }
    })
