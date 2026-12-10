package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.CURRENT_SCHEMA_VERSION
import dev.rotalex.lutter.model.FORMAT_VERSION
import dev.rotalex.lutter.model.doc.UiDocument
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Envelope `format` id (PLAN §18.1). The codec reuses it as its `formatId` in P2. */
public const val FORMAT_ID: String = "forge.ui-document"

/**
 * The envelope: format identity, two versions, and the payload (PLAN §18.1).
 *
 * `formatVersion` moves only with the envelope layout; `schemaVersion` versions the payload
 * and is owned here (§19.1). Both stay on the wire: defaults are never encoded (§18.2).
 */
@Serializable
public data class Envelope(
    /** The format id (`forge.ui-document`); a mismatch is an error, never a guess. */
    public val format: String,
    /** Envelope layout version (moves rarely; see `FORMAT_VERSION`). */
    public val formatVersion: Int,
    /** Payload schema version (owned by the migration chain). */
    public val schemaVersion: Int,
    /** The document itself. */
    public val payload: UiDocument,
)

/**
 * A document newer than this engine reads (PLAN §19.2).
 *
 * [MigrationChain.migrate] returns it as a value so a caller can match instead of catching;
 * the envelope boundary throws it because a decode has no payload to hand back. Carries both
 * numbers so the message never has to be parsed.
 */
public class UnsupportedFutureVersion public constructor(
    /** The `schemaVersion` the payload named. */
    public val found: Int,
    /** The newest version this engine reads. */
    public val supported: Int,
) : SerializationException("unsupported schemaVersion $found (supported $supported)")

/** Canonical envelope text of [document] at the current versions. */
public fun encodeEnvelope(document: UiDocument): String =
    CanonicalJsonWriter.encode(
        Envelope.serializer(),
        Envelope(FORMAT_ID, FORMAT_VERSION, CURRENT_SCHEMA_VERSION, document),
    )

/**
 * [UiDocument] from envelope [text], migrated to the current schema when older.
 *
 * The header is checked before the payload decodes, so a version disagreement fails on the
 * versions and never on a payload shape. Unknown envelope fields are errors (§19.4). An
 * older `schemaVersion` runs the registered [Migrations] chain; see [decodeEnvelopeResult]
 * when the version it came from matters.
 *
 * @throws UnsupportedFutureVersion newer payload; [SerializationException] for the rest.
 */
public fun decodeEnvelope(text: String): UiDocument = decodeEnvelopeResult(text).document

/**
 * The same decode as [decodeEnvelope], reporting the version the document started at.
 *
 * [DecodeResult.migratedFrom] is `null` when the envelope was already current and the
 * version it named when the chain carried it forward. This is the side of the decode the
 * CLI's `forge migrate` prints, and the only place a caller can tell a migrated document
 * from one that arrived current.
 *
 * @throws UnsupportedFutureVersion newer payload; [SerializationException] for the rest.
 */
public fun decodeEnvelopeResult(text: String): DecodeResult {
    val root = envelopeObject(text)
    return when (val result = Migrations.migrate(root)) {
        is MigrationResult.Current -> DecodeResult(document = decodePayload(result.payload))
        is MigrationResult.Migrated -> DecodeResult(
            document = decodePayload(result.payload),
            migratedFrom = result.migratedFrom,
        )
        is MigrationResult.TooNew -> throw result.failure
    }
}

// The four header keys §18.1 declares; anything else is an unknown envelope field. Parsed
// before [Migrations] runs so an envelope with an unknown key fails on the key, not on the
// payload shape the key happens to sit next to.
private fun envelopeObject(text: String): JsonObject {
    val root = ForgeJson.parseToJsonElement(text)
    if (root !is JsonObject) throw SerializationException("envelope must be a JSON object")
    val unknown = root.keys - ENVELOPE_KEYS
    if (unknown.isNotEmpty()) throw SerializationException("unknown envelope field(s): $unknown")
    val format = (root["format"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        ?: throw SerializationException("envelope has no string 'format'")
    if (format != FORMAT_ID) throw SerializationException("unsupported format '$format' (expected '$FORMAT_ID')")
    val formatVersion = (root["formatVersion"] as? JsonPrimitive)?.intOrNull
        ?: throw SerializationException("envelope has no integer 'formatVersion'")
    if (formatVersion != FORMAT_VERSION) {
        throw SerializationException("unsupported formatVersion $formatVersion (supported $FORMAT_VERSION)")
    }
    return root
}

private fun decodePayload(payload: JsonObject): UiDocument =
    ForgeJson.decodeFromJsonElement(UiDocument.serializer(), payload)

// The four header keys §18.1 declares; anything else is an unknown envelope field.
private val ENVELOPE_KEYS: Set<String> = setOf("format", "formatVersion", "schemaVersion", "payload")
