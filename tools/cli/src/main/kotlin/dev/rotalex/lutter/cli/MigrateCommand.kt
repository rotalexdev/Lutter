package dev.rotalex.lutter.cli

import dev.rotalex.lutter.model.CURRENT_SCHEMA_VERSION
import java.io.File

/**
 * `lutter migrate <document.json> [--out <file>]`.
 *
 * ### What it does, and what it does not
 *
 * It decodes one document, runs the registered migration chain, and writes the canonical
 * envelope at the current versions. Without `--out` the document goes to stdout and the
 * status line to stderr, so `lutter migrate old.json > new.json` is a pipeline with no flag
 * to remember. With `--out` the file is written and stdout stays empty.
 *
 * It does not edit in place. A migration that overwrote its input would be the one command
 * in this CLI whose failure mode is "the only copy is gone", and `--out` already covers the
 * overwrite a caller actually wants: `lutter migrate app.json --out app.json`.
 *
 * ### The status line goes to stderr, and why
 *
 * stdout is the document. A trailing sentence on it would make `lutter migrate old.json >
 * new.json` a file that no codec reads, so the human-facing fact — which version the
 * document came from — goes where findings go. A current document still says so: silence
 * would be indistinguishable from a command that did nothing.
 */
internal object MigrateCommand {

    /** What the usage prints and what `lutter migrate` dispatches to. */
    val spec: CommandSpec = CommandSpec(
        name = "migrate",
        signature = "migrate <document.json> [--out <file>]",
        summary = "carry a document to the current schema and write canonical bytes",
        positionals = listOf("document.json"),
        flags = mapOf(
            "--out" to Arity.Value,
            "--help" to Arity.None,
            "-h" to Arity.None,
        ),
        run = { line, out, err -> run(line, out, err) },
    )

    internal fun run(line: CommandLine, out: Appendable, err: Appendable): Int {
        val input: String = line.positional("document.json")
        val migrated = Engine.migrate(File(input), spec.name)
        val destination: String? = line.option("--out")

        if (destination == null) {
            // `migrated.text` already ends with the canonical trailing newline, so this is an
            // append rather than a line: `appendLine` would write a second one.
            out.append(migrated.text)
        } else {
            try {
                File(destination).writeText(migrated.text)
            } catch (failure: Exception) {
                throw CliFailure(
                    ExitCode.Unusable,
                    "lutter ${spec.name}: cannot write '$destination': ${failure.message}",
                )
            }
        }

        err.appendLine(statusLine(input, migrated.migratedFrom))
        return ExitCode.Ok
    }

    /** `migrated from 1 to 2`, or `already 2` when the chain did not move it. */
    private fun statusLine(path: String, migratedFrom: Int?): String =
        if (migratedFrom == null) {
            "lutter ${spec.name}: '$path' is already schemaVersion $CURRENT_SCHEMA_VERSION"
        } else {
            "lutter ${spec.name}: '$path' migrated from schemaVersion $migratedFrom " +
                "to $CURRENT_SCHEMA_VERSION"
        }
}
