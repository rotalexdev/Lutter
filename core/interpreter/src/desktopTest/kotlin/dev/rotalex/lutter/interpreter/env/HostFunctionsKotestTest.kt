package dev.rotalex.lutter.interpreter.env

import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe

/**
 * Registered host functions as a Kotest spec, mirroring
 * `HostFunctionsTest` assertion for assertion: a registered name
 * resolves to what was registered; anything else is absent.
 *
 * First file of the T2 migration inside `:core:interpreter`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class HostFunctionsKotestTest :
    FunSpec({

        val double: HostFunction = { args -> Value.Int32((args.single() as Value.Int32).v * 2) }

        test("a registered name resolves to the function it was given") {
            val host =
                HostFunctions(mapOf("double" to double))

            host.find("double") shouldBe double
        }

        test("a name the application did not register resolves to nothing") {
            val host =
                HostFunctions(mapOf("double" to double))

            host.find("triple").shouldBeNull()
        }

        test("an environment with no host functions resolves nothing at all") {
            HostFunctions.None.find("double").shouldBeNull()
        }

        test("a later change to the caller's own map does not change what resolves") {
            val registered =
                mutableMapOf("double" to double)
            val host =
                HostFunctions(registered)

            registered["triple"] = double

            host.find("triple").shouldBeNull()
        }
    })
