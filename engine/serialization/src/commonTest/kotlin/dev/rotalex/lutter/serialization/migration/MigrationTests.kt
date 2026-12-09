package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.CURRENT_SCHEMA_VERSION
import dev.rotalex.lutter.testsupport.Golden
import dev.rotalex.lutter.testsupport.classpathGoldenSource
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * The `resources/migrations` policy of §19.5, made real for the versions that exist today.
 *
 * `v1.json` is kept forever and never moves. `v1.migrated.json` is what the registered chain
 * produces from it; `v2.json` and `v2.migrated.json` are the same document authored at the
 * current version and its pass-through golden. All four files carry the same payload; only
 * `v1.json` names a different `schemaVersion`, and the other three are byte-identical — that
 * is the identity `1 → 2` step stated as bytes.
 *
 * ### Why the fixture's bytes are the committed canonical golden's
 *
 * They are copied from `goldens/counter-document.golden`, whose bytes
 * `CanonicalJsonGoldenTest` already pins against the writer. Nothing here hand-types a new
 * shape: the fixture only has to be a valid envelope at the version it claims, and copying a
 * byte-proven one keeps every row's failure meaning a real defect instead of a typo in
 * fixture text. The rows still judge the copied bytes themselves — the canonical row has
 * the codec rewrite them and compare, so a wrong copy fails loudly rather than passing by
 * construction.
 *
 * ### Why a future-version row runs on the committed envelope
 *
 * `MigrationChainTest` covers the chain's behavior with envelopes the test builds from
 * `encodeEnvelope`. The row here bumps the version on the committed fixture's envelope, so
 * the refusal is exercised on bytes a maintainer was handed rather than bytes the test
 * assembled: the same header a real v3 file would carry, through the codec's throwing path.
 */
class MigrationTests {

    @Test
    fun `every fixture in the corpus migrates to the golden committed next to it`() {
        for (case in CORPUS) {
            val migrated = migrateEnvelope(Golden.read(case.input, classpathGoldenSource()))

            assertEquals(case.migratedFrom, migrated.migratedFrom, "migratedFrom for ${case.input}")
            Golden.assertEquals(case.golden, migrated.text, classpathGoldenSource())
        }
    }

    @Test
    fun `the migrated v1 output is the document authored at the current version`() {
        val migrated = migrateEnvelope(Golden.read(V1, classpathGoldenSource()))

        assertEquals(1, migrated.migratedFrom)
        assertEquals(
            Golden.read(V2, classpathGoldenSource()),
            migrated.text,
            "the identity 1->2 step must produce the bytes a current document has",
        )
    }

    @Test
    fun `every committed fixture is canonical text the codec rewrites as its golden`() {
        for (case in CORPUS) {
            val text = Golden.read(case.input, classpathGoldenSource())
            val encoded = encodeEnvelope(decodeEnvelope(text))

            Golden.assertEquals(case.golden, encoded, classpathGoldenSource())
        }
    }

    @Test
    fun `the v1 fixture never moves and reports the version it came from`() {
        val envelope = fixture(V1)

        assertEquals(1, (envelope["schemaVersion"] as JsonPrimitive).int)
        assertEquals(1, decodeEnvelopeResult(Golden.read(V1, classpathGoldenSource())).migratedFrom)
        assertNull(decodeEnvelopeResult(Golden.read(V2, classpathGoldenSource())).migratedFrom)
    }

    @Test
    fun `a future schemaVersion on the fixture envelope is refused with UnsupportedFutureVersion`() {
        val envelope = fixture(V1)
        val tooNew = JsonObject(
            envelope.toMap() + ("schemaVersion" to JsonPrimitive(CURRENT_SCHEMA_VERSION + 1)),
        )

        val failure = assertFailsWith<UnsupportedFutureVersion> { decodeEnvelope(CanonicalJsonWriter.write(tooNew)) }

        assertEquals(CURRENT_SCHEMA_VERSION + 1, failure.found)
        assertEquals(CURRENT_SCHEMA_VERSION, failure.supported)
    }

    /** The fixture at [name], or the test-authoring error [Golden.read] raises when absent. */
    private fun fixture(name: String): JsonObject =
        assertIs<JsonObject>(
            ForgeJson.parseToJsonElement(Golden.read(name, classpathGoldenSource())),
            "$name must be a JSON envelope object",
        )

    /** One corpus row: the input, the canonical output, and where the input started. */
    private class Fixture(
        val input: String,
        val golden: String,
        val migratedFrom: Int?,
    )

    private companion object {
        const val V1 = "migrations/v1.json"
        const val V1_MIGRATED = "migrations/v1.migrated.json"
        const val V2 = "migrations/v2.json"
        const val V2_MIGRATED = "migrations/v2.migrated.json"

        val CORPUS: List<Fixture> = listOf(
            Fixture(V1, V1_MIGRATED, migratedFrom = 1),
            Fixture(V2, V2_MIGRATED, migratedFrom = null),
        )
    }
}
