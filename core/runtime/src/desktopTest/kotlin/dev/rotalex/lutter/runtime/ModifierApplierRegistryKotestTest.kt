package dev.rotalex.lutter.runtime

import androidx.compose.ui.Modifier
import dev.rotalex.lutter.model.ids.ModifierType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs

/**
 * The modifier applier registry as a Kotest spec, mirroring
 * `ModifierApplierRegistryTest` assertion for assertion.
 *
 * Second file of the T2 migration inside `:core:runtime`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ModifierApplierRegistryKotestTest :
    FunSpec({

        test("an unknown modifier resolves to nothing, not a throw") {
            val registry =
                ModifierApplierRegistryBuilder().build()

            registry[ModifierType("layout.ghost")] shouldBe null
        }

        test("a registered applier reads back out") {
            val registry =
                ModifierApplierRegistryBuilder()
                    .apply { register(ModifierType("layout.padding"), StubApplier) }
                    .build()

            registry[ModifierType("layout.padding")] shouldBeSameInstanceAs StubApplier
            (ModifierType("layout.padding") in registry) shouldBe true
        }

        test("a second registration for one type fails naming it") {
            val failure =
                shouldThrow<IllegalArgumentException> {
                    ModifierApplierRegistryBuilder().apply {
                        register(ModifierType("layout.padding"), StubApplier)
                        register(ModifierType("layout.padding"), StubApplier)
                    }
                }

            ("layout.padding" in failure.message.orEmpty()) shouldBe true
        }
    })

/** Shared stub for the registry spec above. */
private object StubApplier : ModifierApplier {
    override fun apply(
        modifier: Modifier,
        args: ResolvedArgs,
        scopes: ScopeBag,
    ): Modifier = modifier
}
