package dev.rotalex.lutter.codegen

import dev.rotalex.lutter.analysis.diagnostic.DiagnosticCodes
import dev.rotalex.lutter.analysis.resolved.PropOrigin
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.analysis.resolved.ResolvedPage
import dev.rotalex.lutter.analysis.resolved.ResolvedProp
import dev.rotalex.lutter.analysis.resolved.ResolvedTheme
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.Positional
import dev.rotalex.lutter.schema.component.component
import dev.rotalex.lutter.schema.component.componentSpec
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A `text` property that holds a reference instead of a literal.
 *
 * This is §20's text path on the generated side: analysis accepts a `Value.Ref(kind=resource)`
 * wherever a property declares a `resourceKind` (`SchemaPass.checkValue`), so the generator must
 * spell what the document wrote. Two facts are pinned, and the second is what keeps the first
 * from widening: a reference on a property that **declares** a resource kind emits the
 * compose-resources call, and one on a property that does not still refuses — the same document
 * that would fail analysis must not slip through codegen.
 */
class StringResourceCodegenTest {

    private val textType: ComponentType = ComponentType("test.Text")
    private val plainTextType: ComponentType = ComponentType("test.PlainText")
    private val textKey: PropertyKey = PropertyKey("text")
    private val pageId: PageId = PageId("p_home")
    private val greetingId: ResourceId = ResourceId("r_greeting")

    private val greeting: ResourceDecl = ResourceDecl(
        id = greetingId,
        name = "Greeting",
        kind = ResourceKind.String,
        variants = listOf(ResourceVariant(emptySet(), ResourceSource.Text("Hello"))),
    )

    private val schema: Schema<ComponentSpec, ModifierSpec, String, FunctionSpec, String> = Schema.build {
        val resource = prop<String>("text", TypeRef.Str, required = true, resourceKind = ResourceKind.String)
        component(
            componentSpec(textType, 1) {
                metadata("Text", Category.Basic)
                property(resource)
                composeCall(KotlinSymbol("androidx.compose.material3", "Text")) {
                    param("text", from = resource, positional = Positional.WhenSole)
                }
            },
        )
        val plain = prop<String>("text", TypeRef.Str, required = true)
        component(
            componentSpec(plainTextType, 1) {
                metadata("PlainText", Category.Basic)
                property(plain)
                composeCall(KotlinSymbol("androidx.compose.material3", "Text")) {
                    param("text", from = plain, positional = Positional.WhenSole)
                }
            },
        )
    }

    @Test
    fun `a property that declares a resource kind spells the Res accessor`() {
        val result = generate(document(textType, greetingRef()), "com.example.app.resources")

        val screen = result.files.files.single { "stringResource" in it.content }.content
        assertTrue("stringResource(Res.string.Greeting)" in screen, screen)
        // The accessor is an extension on the empty `Res.string` object, so the import of the
        // name itself is load-bearing; `import …Res` alone leaves the call unresolved.
        assertTrue("import com.example.app.resources.Res" in screen, screen)
        assertTrue("import com.example.app.resources.Greeting" in screen, screen)
        assertTrue("import org.jetbrains.compose.resources.stringResource" in screen, screen)
        assertTrue(result.diagnostics.isEmpty(), "${result.diagnostics}")
    }

    @Test
    fun `a property that declares no resource kind still refuses the reference`() {
        val result = generate(document(plainTextType, greetingRef()), "com.example.app.resources")

        assertEquals(
            listOf(DiagnosticCodes.CodegenStrategyUnsupported.value),
            result.diagnostics.map { it.code.value },
        )
        assertFalse(result.files.files.any { "stringResource" in it.content })
    }

    @Test
    fun `a reference with no resources package is refused by name`() {
        val result = generate(document(textType, greetingRef()), resPackage = null)

        assertEquals(
            listOf(DiagnosticCodes.CodegenStrategyUnsupported.value),
            result.diagnostics.map { it.code.value },
        )
        assertTrue(
            result.diagnostics.single().message.contains("no resources package is configured"),
            result.diagnostics.single().message,
        )
    }

    @Test
    fun `a reference to a resource the document does not declare is refused`() {
        val result = generate(
            document(textType, Value.Ref(RefKind.Resource, "r_missing")),
            "com.example.app.resources",
        )

        assertEquals(
            listOf(DiagnosticCodes.CodegenStrategyUnsupported.value),
            result.diagnostics.map { it.code.value },
        )
    }

    private fun greetingRef(): Value = Value.Ref(RefKind.Resource, greetingId.value)

    private fun generate(document: ResolvedDocument, resPackage: String?): CodegenResult {
        val resources = resPackage?.let(::ComposeResourceStrategy) ?: ResourceStrategy.None
        return KotlinGenerator(schema, CodegenOptions("com.example.app", resources = resources))
            .generate(document)
    }

    private fun document(type: ComponentType, text: Value): ResolvedDocument {
        val node = ResolvedNode(
            NodeId("n_1"),
            type,
            mapOf(
                textKey to ResolvedProp(
                    textKey,
                    PropertyValue.Const(text),
                    PropOrigin.Specified,
                    null,
                ),
            ),
            emptyList(),
            emptyMap(),
            emptySet(),
        )
        val page = ResolvedPage(pageId, "Home", "home", node, emptyList())
        return ResolvedDocument(
            pages = mapOf(pageId to page),
            components = emptyMap(),
            nodes = mapOf(NodeId("n_1") to node),
            theme = ResolvedTheme(null),
            resources = mapOf(greetingId to greeting),
        )
    }
}
