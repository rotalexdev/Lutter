package dev.rotalex.lutter.runtime

import androidx.compose.runtime.Composable
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.model.ids.ComponentType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The renderer registry as a Kotest spec, mirroring `RendererRegistryTest`
 * assertion for assertion.
 *
 * First file of the T2 migration inside `:core:runtime`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class RendererRegistryKotestTest :
    FunSpec({

        test("an unknown type resolves to nothing, not a throw") {
            val registry =
                RendererRegistryBuilder().build()

            registry[ComponentType("core.Ghost")] shouldBe null
        }

        test("a registered renderer reads back out") {
            val registry =
                RendererRegistryBuilder()
                    .apply { register(ComponentType("m3.Text"), RegistryStubRenderer) }
                    .build()

            registry[ComponentType("m3.Text")] shouldBeSameInstanceAs RegistryStubRenderer
            (ComponentType("m3.Text") in registry) shouldBe true
        }

        test("a second registration for one type fails naming it") {
            val failure =
                shouldThrow<IllegalArgumentException> {
                    RendererRegistryBuilder().apply {
                        register(ComponentType("m3.Text"), RegistryStubRenderer)
                        register(ComponentType("m3.Text"), RegistryStubRenderer)
                    }
                }

            ("m3.Text" in failure.message.orEmpty()) shouldBe true
        }
    })

/** Shared stub for the registry spec above. */
private object RegistryStubRenderer : ComponentRenderer {
    @Composable
    override fun Render(
        node: ResolvedNode,
        scope: RenderScope,
    ): Unit = Unit
}
