package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.CURRENT_SCHEMA_VERSION
import dev.rotalex.lutter.testsupport.Golden
import dev.rotalex.lutter.testsupport.classpathGoldenSource
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int

/**
 * The committed migration fixtures as a Kotest spec, mirroring
 * `MigrationTests` assertion for assertion: `v1.json` is kept
 * forever and never moves, and the registered chain produces the
 * golden committed next to it.
 *
 * Fifth file of the T2 migration inside `:core:serialization`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class MigrationKotestTest :
    FunSpec({

        val v1 = "migrations/v1.json"
        val v1Migrated = "migrations/v1.migrated.json"
        val v2 = "migrations/v2.json"
        val v2Migrated = "migrations/v2.migrated.json"
        val corpus: List<SpecFixture> =
            listOf(
                SpecFixture(v1, v1Migrated, migratedFrom = 1),
                SpecFixture(v2, v2Migrated, migratedFrom = null),
            )

        fun fixture(name: String): JsonObject =
            LutterJson
                .parseToJsonElement(Golden.read(name, classpathGoldenSource()))
                .shouldBeInstanceOf<JsonObject>()

        test("every fixture in the corpus migrates to the golden committed next to it") {
            for (case in corpus) {
                val migrated =
                    migrateEnvelope(Golden.read(case.input, classpathGoldenSource()))

                migrated.migratedFrom shouldBe case.migratedFrom
                Golden.assertEquals(case.golden, migrated.text, classpathGoldenSource())
            }
        }

        test("the migrated v1 output is the document authored at the current version") {
            val migrated =
                migrateEnvelope(Golden.read(v1, classpathGoldenSource()))

            migrated.migratedFrom shouldBe 1
            migrated.text shouldBe Golden.read(v2, classpathGoldenSource())
        }

        test("every committed fixture is canonical text the codec rewrites as its golden") {
            for (case in corpus) {
                val text =
                    Golden.read(case.input, classpathGoldenSource())
                val encoded =
                    encodeEnvelope(decodeEnvelope(text))

                Golden.assertEquals(case.golden, encoded, classpathGoldenSource())
            }
        }

        test("the v1 fixture never moves and reports the version it came from") {
            val envelope =
                fixture(v1)

            (envelope["schemaVersion"] as JsonPrimitive).int shouldBe 1
            decodeEnvelopeResult(Golden.read(v1, classpathGoldenSource())).migratedFrom shouldBe 1
            decodeEnvelopeResult(Golden.read(v2, classpathGoldenSource())).migratedFrom.shouldBeNull()
        }

        test("a future schemaVersion on the fixture envelope is refused with UnsupportedFutureVersion") {
            val envelope =
                fixture(v1)
            val tooNew =
                JsonObject(
                    envelope.toMap() + ("schemaVersion" to JsonPrimitive(CURRENT_SCHEMA_VERSION + 1)),
                )

            val failure =
                shouldThrow<UnsupportedFutureVersion> {
                    decodeEnvelope(CanonicalJsonWriter.write(tooNew))
                }

            failure.found shouldBe CURRENT_SCHEMA_VERSION + 1
            failure.supported shouldBe CURRENT_SCHEMA_VERSION
        }
    })

/** One corpus row: the input, the canonical output, and where the input started. */
private class SpecFixture(
    val input: String,
    val golden: String,
    val migratedFrom: Int?,
)
