package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.CURRENT_SCHEMA_VERSION
import dev.rotalex.lutter.model.FORMAT_VERSION
import dev.rotalex.lutter.model.doc.UiDocument
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.cbor.Cbor

/**
 * The CBOR codec: the same envelope and the same model, in binary (PLAN §18.4, ADR-019).
 *
 * ### What it is, and what it is not
 *
 * It is a second [DocumentCodec] arm, not a second format: `formatId` is [FORMAT_ID], the
 * envelope carries the same four fields, and the payload is `UiDocument` through the same
 * serializers. A CBOR document and its JSON twin decode to equal models, and encoding either
 * one as JSON produces the same canonical bytes.
 *
 * It is **not** a migration target. Migrations operate on a JSON tree (ADR-006), so this
 * codec carries the current schema only: an older `schemaVersion` is refused with a message
 * naming `forge migrate`, and a newer one throws [UnsupportedFutureVersion]. That is the
 * whole of the binary contract — a cache or transport of what the engine can write *now*.
 *
 * ### The two reads
 *
 * The header is read first, with a permissive CBOR instance that skips every other key, so a
 * version disagreement fails on the versions and never on whether the payload happens to
 * decode. The strict second read then decodes the full envelope, so unknown payload keys
 * stay errors exactly as they are on JSON. Reading the header twice is cheap next to
 * producing a diagnostic from the wrong layer.
 */
@OptIn(ExperimentalSerializationApi::class)
public object CborDocumentCodec : DocumentCodec {
    override val formatId: String = FORMAT_ID

    // Definite lengths make the bytes a function of the value alone: an indefinite map or
    // array is legal CBOR but its terminator placement is a writer choice. `encodeDefaults`
    // is stated rather than left to default for the same reason it is false in `ForgeJson`:
    // a model default is not on the wire, and the two arms should agree on that.
    private val strict: Cbor = Cbor {
        encodeDefaults = false
        useDefiniteLengthEncoding = true
    }

    // Header-only: every key this class does not name is skipped, including the payload.
    private val headerReader: Cbor = Cbor {
        ignoreUnknownKeys = true
        useDefiniteLengthEncoding = true
    }

    override fun encode(document: UiDocument): ByteArray =
        strict.encodeToByteArray(
            Envelope.serializer(),
            Envelope(FORMAT_ID, FORMAT_VERSION, CURRENT_SCHEMA_VERSION, document),
        )

    /**
     * [DecodeResult] of [bytes], at the current schema.
     *
     * `migratedFrom` is always `null`: this codec never migrates. The field stays in the
     * result because it is the codec interface's, not this arm's.
     *
     * @throws UnsupportedFutureVersion newer payload; [SerializationException] for an older
     *   one, an unknown key, or malformed bytes.
     */
    override fun decode(bytes: ByteArray, options: DecodeOptions): DecodeResult {
        if (options.lenient) {
            // JSON's lenient door strips unknown *envelope* keys and rejoins the strict read.
            // CBOR has no such strip without decoding the payload first, and a binary file is
            // not the hand-edited header that door exists for. Refusing is honest; ignoring
            // unknown keys below the header would relax more than `DecodeOptions` promises.
            throw SerializationException("lenient decoding is not supported by the CBOR codec")
        }

        val header = headerReader.decodeFromByteArray(CborEnvelopeHeader.serializer(), bytes)
        if (header.format != FORMAT_ID) {
            throw SerializationException("unsupported format '${header.format}' (expected '$FORMAT_ID')")
        }
        if (header.formatVersion != FORMAT_VERSION) {
            throw SerializationException(
                "unsupported formatVersion ${header.formatVersion} (supported $FORMAT_VERSION)",
            )
        }
        if (header.schemaVersion > CURRENT_SCHEMA_VERSION) {
            throw UnsupportedFutureVersion(
                found = header.schemaVersion,
                supported = CURRENT_SCHEMA_VERSION,
            )
        }
        if (header.schemaVersion < CURRENT_SCHEMA_VERSION) {
            throw SerializationException(
                "schemaVersion ${header.schemaVersion} is not the current " +
                    "$CURRENT_SCHEMA_VERSION; CBOR carries the current schema only — " +
                    "migrate the JSON document with 'forge migrate'",
            )
        }

        val envelope = strict.decodeFromByteArray(Envelope.serializer(), bytes)
        return DecodeResult(document = envelope.payload)
    }
}

/**
 * The four envelope fields this codec needs before it can trust the rest.
 *
 * A private wire type rather than a second public one: it exists so the header can be read
 * without committing to the payload, and nothing outside this file should be able to name it.
 */
@Serializable
private data class CborEnvelopeHeader(
    val format: String,
    val formatVersion: Int,
    val schemaVersion: Int,
)
