package dev.rotalex.lutter.schema.registry

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The registry contract as a Kotest spec, mirroring `RegistryTest` assertion for assertion.
 *
 * First module of the T2 migration (odd/tasks/test-stack-modernization.md): the
 * kotlin.test original stays until this spec has proven parity on the desktop
 * target, then the original is deleted in its own commit.
 */
class RegistryKotestTest :
    FunSpec({

        test("duplicate registration throws naming the key") {
            val builder = RegistryBuilder<String, String>()
            builder.register("a", "1")

            val failure = shouldThrow<DuplicateKeyException> { builder.register("a", "2") }

            ("a" in failure.message.orEmpty()) shouldBe true
        }

        test("registerAll stops at the first duplicate and names it") {
            val builder = RegistryBuilder<String, String>()

            val failure =
                shouldThrow<DuplicateKeyException> {
                    builder.registerAll(listOf("a" to "1", "b" to "2", "a" to "3"))
                }

            ("a" in failure.message.orEmpty()) shouldBe true
            ("b" in builder.build()) shouldBe true
        }

        test("unknown keys fail naming the key") {
            val registry = RegistryBuilder<String, String>().build()

            registry["missing"] shouldBe null
            ("missing" in registry) shouldBe false
            val failure =
                shouldThrow<NoSuchElementException> { registry.require("missing") }

            ("missing" in failure.message.orEmpty()) shouldBe true
        }

        test("all iterates values sorted by key") {
            val builder = RegistryBuilder<String, String>()
            builder.register("b", "2")
            builder.register("c", "3")
            builder.register("a", "1")

            builder.build().all() shouldBe listOf("1", "2", "3")
        }

        test("built registries ignore later builder writes") {
            val builder = RegistryBuilder<String, String>()
            builder.register("a", "1")
            val registry = builder.build()
            builder.register("b", "2")

            registry.all() shouldBe listOf("1")
            ("b" in registry) shouldBe false
        }

        test("empty registry reads empty") {
            val registry = RegistryBuilder<String, String>().build()

            registry.all() shouldBe emptyList()
            ("a" in registry) shouldBe false
        }

    })
