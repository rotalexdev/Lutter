package dev.rotalex.lutter.cli

import dev.rotalex.lutter.model.CURRENT_SCHEMA_VERSION
import dev.rotalex.lutter.serialization.decodeEnvelope
import dev.rotalex.lutter.serialization.decodeEnvelopeResult
import dev.rotalex.lutter.serialization.encodeEnvelope
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * `lutter migrate`, and the two format facts a script can observe.
 *
 * ### Why the migration is asserted through the CLI
 *
 * `MigrationTests` already proves the chain against the frozen corpus. What only the CLI can
 * say is that the command exists, that stdout carries the document and stderr the status
 * line, and that `lutter check` answers a future version as a finding rather than a usage
 * error. Those are the parts PLAN §32 Phase 25 writes as the command's contract.
 *
 * ### Why generation is compared here as well
 *
 * "Migrated output generates byte-identically to the same document authored at current" is a
 * codegen claim, and codegen is reachable from this module. The two input files differ only
 * in `schemaVersion`; if the migration dropped or invented a field, the emitted trees would
 * differ. Comparing every emitted file is the whole assertion — a spot check would pass on a
 * broken tree that happened to keep one file identical.
 */
class MigrateCliTest {

    @TempDir
    lateinit var directory: File

    private class Invocation {
        var code: Int = 0
        val out: StringBuilder = StringBuilder()
        val err: StringBuilder = StringBuilder()
    }

    private fun invoke(vararg args: String): Invocation =
        Invocation().also { it.code = execute(args.toList(), it.out, it.err) }

    @Test
    fun `migrate writes the current canonical document to stdout and the status line to stderr`() {
        val document = write(V1, "v1.json")
        val invocation = invoke("migrate", document.path)

        assertEquals(ExitCode.Ok, invocation.code)
        assertEquals(
            "lutter migrate: '${document.path}' migrated from schemaVersion 1 " +
                "to $CURRENT_SCHEMA_VERSION\n",
            invocation.err.toString(),
        )

        val migrated = invocation.out.toString()
        assertEquals(
            encodeEnvelope(decodeEnvelope(V1)),
            migrated,
            "stdout must be the canonical current envelope, and nothing else",
        )
        assertEquals(null, decodeEnvelopeResult(migrated).migratedFrom, "the output must be current")
    }

    @Test
    fun `a current document is reported as current and still rewritten canonically`() {
        val document = write(V2.replace(Regex("\\s+"), " "), "compact.json")
        val invocation = invoke("migrate", document.path)

        assertEquals(ExitCode.Ok, invocation.code)
        assertEquals(
            "lutter migrate: '${document.path}' is already schemaVersion $CURRENT_SCHEMA_VERSION\n",
            invocation.err.toString(),
        )
        assertEquals(encodeEnvelope(decodeEnvelope(V2)), invocation.out.toString())
    }

    @Test
    fun `--out writes the file and leaves stdout empty`() {
        val document = write(V1, "v1.json")
        val output = File(directory, "migrated.json")
        val invocation = invoke("migrate", document.path, "--out", output.path)

        assertEquals(ExitCode.Ok, invocation.code)
        assertEquals("", invocation.out.toString(), "the document went to the file, not to stdout")
        assertEquals(encodeEnvelope(decodeEnvelope(V1)), output.readText())
        assertTrue(
            invocation.err.toString().contains("migrated from schemaVersion 1"),
            invocation.err.toString(),
        )
    }

    @Test
    fun `a missing or unreadable document is unusable`() {
        val absent = invoke("migrate", File(directory, "absent.json").path)
        assertEquals(ExitCode.Unusable, absent.code)

        val broken = write("{ not json", "broken.json")
        assertEquals(ExitCode.Unusable, invoke("migrate", broken.path).code)
    }

    @Test
    fun `a newer schema version is a format diagnostic and a rejection`() {
        val document = write(FUTURE, "future.json")
        val invocation = invoke("check", document.path)

        assertEquals(ExitCode.Rejected, invocation.code)
        assertEquals(
            "Error format.unsupported at document: schemaVersion ${CURRENT_SCHEMA_VERSION + 1} " +
                "is newer than supported schemaVersion $CURRENT_SCHEMA_VERSION\n",
            invocation.err.toString(),
        )
        assertEquals(
            "lutter check: 1 errors, 0 warnings, 0 info in '${document.path}'\n",
            invocation.out.toString(),
        )
    }

    @Test
    fun `migrated and current documents generate the same bytes`() {
        val old = write(V1, "v1.json")
        val current = write(V2, "v2.json")
        val oldOut = File(directory, "out-v1").also { it.mkdirs() }
        val currentOut = File(directory, "out-v2").also { it.mkdirs() }

        assertEquals(
            ExitCode.Ok,
            invoke("generate", old.path, "--out", oldOut.path).code,
        )
        assertEquals(
            ExitCode.Ok,
            invoke("generate", current.path, "--out", currentOut.path).code,
        )

        val oldTree = tree(oldOut)
        assertTrue(oldTree.isNotEmpty(), "the generator emitted nothing, so the comparison proves nothing")
        assertEquals(oldTree, tree(currentOut))
    }

    private fun tree(root: File): Map<String, String> =
        root.walkTopDown()
            .filter { it.isFile }
            .associate { it.relativeTo(root).path to it.readText() }

    private fun write(text: String, name: String): File =
        File(directory, name).apply { writeText(text) }

    private companion object {

        /**
         * The same shape `LutterCliTest` uses: a built-in `core.Column` holding two
         * `m3.Text` rows. Kept inline because this module has no test-scoped edge to the
         * fixture modules (see the class KDoc there).
         */
        const val V1: String = """
            {
              "format": "lutter.ui-document",
              "formatVersion": 1,
              "schemaVersion": 1,
              "payload": {
                "app": {"packageName": "com.example.cli", "startPage": "p_home"},
                "components": {},
                "meta": {"name": "CliMigrate"},
                "nodes": {
                  "n_a": {
                    "id": "n_a",
                    "type": "m3.Text",
                    "props": {"text": {"type": "const", "value": {"type": "str", "v": "Hello"}}}
                  },
                  "n_b": {
                    "id": "n_b",
                    "type": "m3.Text",
                    "props": {"text": {"type": "const", "value": {"type": "str", "v": "World"}}}
                  },
                  "n_root": {
                    "id": "n_root",
                    "type": "core.Column",
                    "props": {"spacing": {"type": "const", "value": {"type": "dp", "v": 8}}},
                    "slots": {"children": ["n_a", "n_b"]}
                  }
                },
                "pages": {
                  "p_home": {
                    "id": "p_home",
                    "name": "Home",
                    "route": "home",
                    "root": "n_root"
                  }
                }
              }
            }
        """

        /** [V1] authored at the current version. The only difference is `schemaVersion`. */
        val V2: String = V1.replace("\"schemaVersion\": 1,", "\"schemaVersion\": 2,")

        /** [V1] claiming a schema this engine does not implement. */
        val FUTURE: String = V1.replace("\"schemaVersion\": 1,", "\"schemaVersion\": 3,")
    }
}
