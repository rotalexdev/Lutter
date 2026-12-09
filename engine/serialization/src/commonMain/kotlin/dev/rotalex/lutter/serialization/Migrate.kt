package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.doc.UiDocument

/**
 * A document read through the migration chain, ready to be written back (PLAN §32 Phase 25).
 *
 * @property text the canonical envelope at the current versions. Always canonical, even when
 *   the input arrived current with different whitespace: `forge migrate` is the command that
 *   normalizes bytes, and a document it did not touch is still a document it rewrote.
 * @property document the decoded model, for a caller that wants to inspect before writing.
 * @property migratedFrom the `schemaVersion` the input named when the chain carried it
 *   forward, or `null` when the input was already at the current version.
 */
public data class MigratedDocument(
    public val text: String,
    public val document: UiDocument,
    public val migratedFrom: Int?,
)

/**
 * [text] decoded, migrated to the current schema, and re-encoded canonically.
 *
 * This is the engine half of `forge migrate`: the CLI owns the file and the status line, and
 * this owns the version transition, so a script and a host use the same chain. Unknown
 * envelope or model fields stay errors — a migration is not a lenient read — and a version
 * newer than this engine supports throws [UnsupportedFutureVersion] with both numbers.
 *
 * @throws UnsupportedFutureVersion a payload newer than this engine; any other decode
 *   failure is a serialization error.
 */
public fun migrateEnvelope(text: String): MigratedDocument {
    val result = decodeEnvelopeResult(text)
    return MigratedDocument(
        text = encodeEnvelope(result.document),
        document = result.document,
        migratedFrom = result.migratedFrom,
    )
}
