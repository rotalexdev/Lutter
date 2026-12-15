package dev.rotalex.lutter.scaffold

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The scaffold version invariants as a Kotest spec, mirroring
 * `ScaffoldVersionsTest` assertion for assertion.
 *
 * First file of the T2 migration inside `:core:scaffold`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ScaffoldVersionsKotestTest :
    FunSpec({

        val pluginVersions: Map<String, String> =
            mapOf(
                "KOTLIN" to ScaffoldVersions.KOTLIN,
                "AGP" to ScaffoldVersions.AGP,
                "COMPOSE" to ScaffoldVersions.COMPOSE,
            )

        test("every emitted plugin version is a dotted version") {
            pluginVersions.forEach { (name, value) ->
                Regex("""^\d+\.\d+(\.\d+)?(-[A-Za-z0-9.\-]+)?$""").matches(value) shouldBe true
            }
        }

        test("the compose compiler is the one of this kotlin") {
            ScaffoldVersions.COMPOSE_COMPILER shouldBe ScaffoldVersions.KOTLIN
        }

        test("the sdk levels are integers in a range a device has") {
            (
                ScaffoldVersions.ANDROID_MIN_SDK.toInt() in
                    21..ScaffoldVersions.ANDROID_COMPILE_SDK.toInt()
            ) shouldBe true
        }

        test("the jvm target is a version a desktop app can run") {
            (ScaffoldVersions.JVM_TARGET.toIntOrNull() in setOf(11, 17, 21)) shouldBe true
        }
    })
