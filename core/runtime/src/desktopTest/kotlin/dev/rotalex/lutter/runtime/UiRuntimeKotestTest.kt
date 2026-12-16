package dev.rotalex.lutter.runtime

import androidx.compose.runtime.Composable
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.interpreter.MapEvalScope
import dev.rotalex.lutter.interpreter.MapStateStore
import dev.rotalex.lutter.interpreter.eval.FunctionImpl
import dev.rotalex.lutter.interpreter.eval.FunctionImpls
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.ExprType
import dev.rotalex.lutter.model.expr.TypedExpr
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.component
import dev.rotalex.lutter.schema.component.componentSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * UiRuntime construction as a Kotest spec, mirroring `UiRuntimeTest`
 * assertion for assertion.
 *
 * Fourth file of the T2 migration inside `:core:runtime`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class UiRuntimeKotestTest :
    FunSpec({

        val column: ComponentType = ComponentType("core.Column")
        val text: ComponentType = ComponentType("m3.Text")
        val upperId: FunctionId = FunctionId("str.upper")

        fun upper(argument: String): TypedExpr {
            val body =
                Expr.Call(upperId, listOf(Expr.Const(Value.Str(argument))))

            return TypedExpr(body, ExprType.Of(TypeRef.Str), emptySet())
        }

        fun stub(type: ComponentType): ComponentSpec =
            componentSpec(type, version = 1) {
                metadata("Stub", Category.Basic)
                intrinsic()
            }

        fun builds(
            wired: List<ComponentType>,
            implementations: Implementations = Implementations.None,
        ): UiRuntime {
            val renderers =
                RendererRegistryBuilder()
                    .apply { for (type in wired) register(type, UiRuntimeStubRenderer) }
                    .build()
            val schema: Schema<ComponentSpec, ModifierSpec, String, String, String> =
                Schema.build {
                    component(stub(column))
                    component(stub(text))
                }

            return UiRuntime(
                renderers,
                ModifierApplierRegistryBuilder().build(),
                implementations,
                schema,
            )
        }

        test("full coverage constructs") {
            val runtime =
                builds(listOf(column, text))

            (column in runtime.renderers) shouldBe true
            (text in runtime.renderers) shouldBe true
        }

        test("a spec without a renderer fails naming the type") {
            val failure =
                shouldThrow<IllegalStateException> {
                    builds(listOf(text))
                }

            ("core.Column" in failure.message.orEmpty()) shouldBe true
        }

        test("the evaluator dispatches to the functions Implementations carries") {
            val implementations =
                Implementations(
                    FunctionImpls.of(
                        listOf(upperId to FunctionImpl { args -> Value.Str("!" + (args[0] as Value.Str).v) }),
                    ),
                )
            val runtime =
                builds(listOf(column, text), implementations)

            val evaluated =
                runtime.evaluator.eval(upper("Hi"), MapEvalScope(MapStateStore()))

            evaluated shouldBe Value.Str("!Hi")
        }

        test("an evaluator with no implementations refuses a call") {
            val runtime =
                builds(listOf(column, text))

            val failure =
                shouldThrow<IllegalStateException> {
                    runtime.evaluator.eval(upper("Hi"), MapEvalScope(MapStateStore()))
                }

            ("str.upper" in failure.message.orEmpty()) shouldBe true
        }
    })

/** Shared stub for the runtime spec above. */
private object UiRuntimeStubRenderer : ComponentRenderer {
    @Composable
    override fun Render(
        node: ResolvedNode,
        scope: RenderScope,
    ): Unit = Unit
}
