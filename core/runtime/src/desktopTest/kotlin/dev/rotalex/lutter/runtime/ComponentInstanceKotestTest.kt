package dev.rotalex.lutter.runtime

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.analysis.resolved.PropOrigin
import dev.rotalex.lutter.analysis.resolved.ResolvedModifier
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.analysis.resolved.ResolvedProp
import dev.rotalex.lutter.analysis.resolved.ResolvedTheme
import dev.rotalex.lutter.interpreter.MapEvalScope
import dev.rotalex.lutter.interpreter.MapStateStore
import dev.rotalex.lutter.interpreter.RuntimeDiagnostic
import dev.rotalex.lutter.interpreter.action.ActionEnv
import dev.rotalex.lutter.interpreter.env.Destination
import dev.rotalex.lutter.interpreter.env.Navigator
import dev.rotalex.lutter.interpreter.eval.Evaluator
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.ExprType
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.expr.TypedExpr
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.PropertySpec
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.kotest.matchers.types.shouldNotBeSameInstanceAs
import kotlinx.coroutines.CoroutineScope
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Component instantiation as a Kotest spec, mirroring
 * `ComponentInstanceTest` assertion for assertion, at the seam
 * `DefaultRenderScope.expand` decides it.
 *
 * Eleventh file of the T2 migration inside `:core:runtime`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ComponentInstanceKotestTest :
    FunSpec({

        val decl: ComponentDeclId = ComponentDeclId("c_badge")
        val badge: ComponentType = ComponentType("doc.c_badge")
        val column: ComponentType = ComponentType("core.Column")
        val text: PropertySpec<String> = prop("text", TypeRef.Str, required = true)
        val padded: ModifierType = ModifierType("layout.padding")
        val children: SlotName = SlotName("children")
        val content: SlotName = SlotName("content")
        val label: PropertyKey = PropertyKey("label")
        val labelName: ParamName = ParamName("label")

        fun constant(
            key: PropertyKey,
            value: Value,
        ): ResolvedProp = ResolvedProp(key, PropertyValue.Const(value), PropOrigin.Specified, null)

        fun heading(id: String): ResolvedNode {
            val reference =
                Expr.Ref(RefTarget.Param(labelName))
            val typed =
                TypedExpr(reference, ExprType.Of(TypeRef.Str), setOf(reference.target))

            return ResolvedNode(
                id = NodeId(id),
                type = ComponentType("m3.Text"),
                props =
                    mapOf(
                        text.key to
                            ResolvedProp(
                                text.key,
                                PropertyValue.Computed(reference),
                                PropOrigin.Specified,
                                null,
                                typed,
                            ),
                    ),
                modifiers = emptyList(),
                slots = emptyMap(),
                scopes = emptySet(),
            )
        }

        fun leaf(
            id: String,
            body: String,
        ): ResolvedNode =
            ResolvedNode(
                id = NodeId(id),
                type = ComponentType("m3.Text"),
                props = mapOf(text.key to constant(text.key, Value.Str(body))),
                modifiers = emptyList(),
                slots = emptyMap(),
                scopes = emptySet(),
            )

        fun columnOf(
            id: String,
            kids: List<ResolvedNode>,
        ): ResolvedNode =
            ResolvedNode(
                id = NodeId(id),
                type = column,
                props = emptyMap(),
                modifiers = emptyList(),
                slots = mapOf(children to kids),
                scopes = emptySet(),
            )

        fun instance(
            id: NodeId = NodeId("n_instance"),
            type: ComponentType = badge,
            props: Map<PropertyKey, ResolvedProp> = mapOf(label to constant(label, Value.Str("Live"))),
            slots: Map<SlotName, List<ResolvedNode>> = emptyMap(),
            modifiers: List<ResolvedModifier> = emptyList(),
        ): ResolvedNode =
            ResolvedNode(
                id = id,
                type = type,
                props = props,
                modifiers = modifiers,
                slots = slots,
                scopes = emptySet(),
            )

        fun scope(
            declarations: Map<ComponentDeclId, ResolvedNode> =
                mapOf(decl to columnOf("n_decl_root", listOf(heading("n_heading")))),
            applier: ModifierApplier? = null,
            reported: MutableList<RuntimeDiagnostic> = mutableListOf(),
        ): DefaultRenderScope {
            val modifiers =
                ModifierApplierRegistryBuilder()
                    .apply {
                        if (applier != null) register(padded, applier)
                    }.build()
            val runtime =
                UiRuntime(
                    RendererRegistryBuilder().build(),
                    modifiers,
                    Implementations.None,
                    Schema.build<ComponentSpec, ModifierSpec, String, String, String> {},
                )
            val environment =
                RuntimeEnvironment(
                    ComponentInstanceStubNavigator,
                    diagnostics = { finding -> reported += finding },
                )
            val actions: (Map<String, Value>) -> ActionEnv = { args ->
                val store = MapStateStore()
                ScreenActionEnv(MapEvalScope(store), store, environment, args)
            }

            return DefaultRenderScope(
                environment,
                DefaultThemeHandle(ResolvedTheme(null)),
                runtime,
                null,
                ExpressionSource(Evaluator(), MapEvalScope(MapStateStore())),
                ComponentInstanceNoScope(),
                actions,
                declarations,
            )
        }

        test("an instance expands to its declaration body with the instance's params bound") {
            val expanded =
                scope().expand(instance()).shouldNotBeNull()

            expanded.root.type shouldBe column

            val heading =
                expanded.root.slots
                    .getValue(children)
                    .single()

            expanded.scope.props(heading)[text] shouldBe "Live"
        }

        test("the outlet reaches the instance, and the instance holds the filled slot") {
            val filled =
                leaf("n_body", "body")
            val expanded =
                scope().expand(instance(slots = mapOf(content to listOf(filled)))).shouldNotBeNull()

            scope().instance.shouldBeNull()
            expanded.scope.instance
                ?.slots
                ?.get(content)
                ?.single() shouldBeSameInstanceAs filled
        }

        test("a component that instantiates itself reports and expands to nothing") {
            val reported =
                mutableListOf<RuntimeDiagnostic>()
            val recursing =
                instance(id = NodeId("n_recursion"))
            val scope =
                scope(
                    declarations = mapOf(decl to columnOf("n_decl_root", listOf(recursing))),
                    reported = reported,
                )
            val outer =
                scope.expand(instance(id = NodeId("n_outer"))).shouldNotBeNull()

            outer.scope.expand(recursing).shouldBeNull()
            reported.size shouldBe 1
            reported.single().nodeId shouldBe NodeId("n_recursion")
            ("instantiates itself" in reported.single().message) shouldBe true
        }

        test("an instance whose declaration the document does not carry reports") {
            val reported =
                mutableListOf<RuntimeDiagnostic>()
            val ghost =
                instance(id = NodeId("n_ghost"), type = ComponentType("doc.c_ghost"))

            scope(reported = reported).expand(ghost).shouldBeNull()
            ("c_ghost" in reported.single().message) shouldBe true
        }

        test("a type that names no document component reports rather than drawing nothing") {
            val reported =
                mutableListOf<RuntimeDiagnostic>()

            scope(reported = reported).expand(leaf("n_leaf", "hello")).shouldBeNull()
            reported.single().message shouldBe "No renderer for 'm3.Text' and it names no document component"
        }

        test("the instance's modifier lands on the declaration root and nowhere else") {
            val applier =
                ComponentInstancePadding()
            val node =
                instance(modifiers = listOf(ResolvedModifier(padded, emptyMap())))
            val expanded =
                scope(applier = applier).expand(node).shouldNotBeNull()

            expanded.scope.modifierFor(expanded.root).shouldNotBeSameInstanceAs(Modifier)
            val heading =
                expanded.root.slots
                    .getValue(children)
                    .single()

            expanded.scope.modifierFor(heading) shouldBeSameInstanceAs Modifier
            applier.applied shouldBe 1
        }

        test("a body reading a param the instance did not bind refuses rather than reading the page's") {
            val scope =
                InstanceScope(
                    MapEvalScope(MapStateStore(), mapOf(labelName to Value.Str("page"))),
                    mapOf(ParamName("title") to Value.Str("instance")),
                )

            scope.read(RefTarget.Param(ParamName("title"))) shouldBe Value.Str("instance")
            val failure =
                shouldThrow<IllegalStateException> {
                    scope.read(RefTarget.Param(labelName))
                }

            ("whole input surface" in failure.message.orEmpty()) shouldBe true
        }
    })

/** Applier stub for the component instance spec above. */
private class ComponentInstancePadding : ModifierApplier {
    var applied: Int = 0

    override fun apply(
        modifier: Modifier,
        args: ResolvedArgs,
        scopes: ScopeBag,
    ): Modifier {
        applied += 1
        return modifier.then(Modifier.padding(1.dp))
    }
}

/** Navigator stub for the component instance spec above. */
private object ComponentInstanceStubNavigator : Navigator {
    override val current: Destination = Destination(PageId("p_nowhere"), emptyMap())

    override fun navigate(
        page: PageId,
        args: Map<ParamName, Value>,
    ): Unit = Unit

    override fun back(): Boolean = false
}

/** Nothing to join: no test here dispatches a handler. */
private class ComponentInstanceNoScope : CoroutineScope {
    override val coroutineContext: CoroutineContext = EmptyCoroutineContext
}
