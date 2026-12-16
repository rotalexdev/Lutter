package dev.rotalex.lutter.runtime

import androidx.compose.ui.Modifier
import dev.rotalex.lutter.analysis.resolved.PropOrigin
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.analysis.resolved.ResolvedProp
import dev.rotalex.lutter.analysis.resolved.ResolvedTheme
import dev.rotalex.lutter.interpreter.MapEvalScope
import dev.rotalex.lutter.interpreter.MapStateStore
import dev.rotalex.lutter.interpreter.env.Destination
import dev.rotalex.lutter.interpreter.env.Navigator
import dev.rotalex.lutter.interpreter.eval.Evaluator
import dev.rotalex.lutter.model.doc.TokenName
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.ExprType
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.expr.TypedExpr
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.type.TokenKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.PropertySpec
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.coroutines.CoroutineScope
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The render scope as a Kotest spec, mirroring `RenderScopeTest`
 * assertion for assertion: reads decode through the kind table,
 * absent is null, and constants resolve before evaluation.
 *
 * Tenth file of the T2 migration inside `:core:runtime`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class RenderScopeKotestTest :
    FunSpec({

        val count: StateId = StateId("s_count")
        val text: PropertySpec<String> = prop("text", TypeRef.Str, required = true)
        val spacing: PropertySpec<Float?> = prop("spacing", TypeRef.Nullable(TypeRef.Dp))
        val color: PropertySpec<ColorArgb?> = prop("color", TypeRef.Nullable(TypeRef.Color))
        val style: PropertySpec<TokenName?> =
            prop("style", TypeRef.Nullable(TypeRef.Token(TokenKind.Typography)))

        fun constOf(
            key: PropertyKey,
            value: Value,
        ): ResolvedProp = ResolvedProp(key, PropertyValue.Const(value), PropOrigin.Specified, null)

        fun expressions(): ExpressionSource = ExpressionSource(Evaluator(), MapEvalScope(MapStateStore()))

        fun textFromState(): ResolvedProp {
            val reference =
                Expr.Ref(RefTarget.State(count))
            val typed =
                TypedExpr(reference, ExprType.Of(TypeRef.Str), setOf(reference.target))

            return ResolvedProp(text.key, PropertyValue.Computed(reference), PropOrigin.Specified, null, typed)
        }

        fun reader(
            vararg props: ResolvedProp,
            scope: ExpressionSource = expressions(),
        ): PropertyReader = MapPropertyReader(props.associateBy { it.key }, scope)

        fun node(): ResolvedNode =
            ResolvedNode(
                id = NodeId("n_1"),
                type = ComponentType("m3.Text"),
                props = mapOf(text.key to constOf(text.key, Value.Str("Hi"))),
                modifiers = emptyList(),
                slots = emptyMap(),
                scopes = emptySet(),
            )

        fun scope(): RenderScope {
            val empty =
                UiRuntime(
                    RendererRegistryBuilder().build(),
                    ModifierApplierRegistryBuilder().build(),
                    Implementations.None,
                    Schema.build<ComponentSpec, ModifierSpec, String, String, String> {},
                )

            return DefaultRenderScope(
                RuntimeEnvironment(RenderScopeStubNavigator),
                DefaultThemeHandle(ResolvedTheme(null)),
                empty,
                null,
                expressions(),
                RenderScopeTestScope(),

                actionEnv = { args ->
                    val store = MapStateStore()
                    ScreenActionEnv(MapEvalScope(store), store, RuntimeEnvironment(RenderScopeStubNavigator), args)
                },
            )
        }

        test("typed reads decode their values") {
            val reader =
                reader(
                    constOf(text.key, Value.Str("Hi")),
                    constOf(spacing.key, Value.Dp(8f)),
                    constOf(color.key, Value.Color(ColorArgb.parse("#FF6200EE"))),
                    constOf(style.key, Value.Token(TokenKind.Typography, "headlineMedium")),
                )

            reader[text] shouldBe "Hi"
            reader[spacing] shouldBe 8f
            reader[color] shouldBe ColorArgb.parse("#FF6200EE")
            reader[style] shouldBe TokenName("headlineMedium")
        }

        test("an absent optional reads as null") {
            val reader =
                reader(constOf(text.key, Value.Str("Hi")))

            reader[color].shouldBeNull()
            reader[spacing].shouldBeNull()
        }

        test("a computed constant resolves without the evaluator") {
            val reader =
                reader(
                    ResolvedProp(
                        text.key,
                        PropertyValue.Computed(Expr.Const(Value.Str("Hi"))),
                        PropOrigin.Specified,
                        null,
                    ),
                )

            reader[text] shouldBe "Hi"
        }

        test("a computed property runs the evaluator against the scope") {
            val store: MapStateStore =
                MapStateStore(mapOf(count to Value.Str("Hi")))

            val reader =
                reader(textFromState(), scope = ExpressionSource(Evaluator(), MapEvalScope(store)))

            reader[text] shouldBe "Hi"
        }

        test("a write through the store is what the next read answers") {
            val store: MapStateStore =
                MapStateStore(mapOf(count to Value.Str("Hi")))
            val reader =
                reader(textFromState(), scope = ExpressionSource(Evaluator(), MapEvalScope(store)))
            store.set(count, Value.Str("Bye"))

            reader[text] shouldBe "Bye"
        }

        test("a computed property with no checked expression refuses naming pass 5") {
            val reader =
                reader(textFromState().copy(typed = null))

            val failure =
                shouldThrow<IllegalStateException> {
                    reader[text]
                }

            ("pass 5" in failure.message.orEmpty()) shouldBe true
        }

        test("a reader with no evaluation source names the modifier path") {
            val reader =
                MapPropertyReader(mapOf(text.key to textFromState()), null)

            val failure =
                shouldThrow<IllegalStateException> {
                    reader[text]
                }

            ("modifier argument" in failure.message.orEmpty()) shouldBe true
        }

        test("no modifiers folds to the bare modifier") {
            val scope =
                scope()
            val node =
                node()

            scope.modifierFor(node) shouldBeSameInstanceAs Modifier
        }
    })

/** Navigator stub for the render scope spec above. */
private object RenderScopeStubNavigator : Navigator {
    override val current: Destination = Destination(PageId("p_nowhere"), emptyMap())

    override fun navigate(
        page: PageId,
        args: Map<ParamName, Value>,
    ): Unit = Unit

    override fun back(): Boolean = false
}

/** Nothing to join: the dispatch test only reads the lookup, not a launched coroutine. */
private class RenderScopeTestScope : CoroutineScope {
    override val coroutineContext: CoroutineContext = EmptyCoroutineContext
}
