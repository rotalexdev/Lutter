package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.CURRENT_SCHEMA_VERSION
import dev.rotalex.lutter.model.FORMAT_VERSION
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.value.Value
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.cbor.Cbor
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The CBOR arm: the same envelope and the same model, in binary (ADR-019).
 *
 * The document is deliberately the canonical-numeric corpus rather than a trivial one:
 * `dp`, `sp`, `f32`, `f64` and a colour all cross the codec, so the binary arm of
 * `CanonicalFloat`/`CanonicalDouble` is exercised rather than assumed. Sealed `Value` tags
 * prove the polymorphic encoding works under a non-JSON format, and a second round trip
 * proves the bytes are a function of the value.
 */
@OptIn(ExperimentalSerializationApi::class)
class CborDocumentCodecTest {

    private val document = UiDocument(
        meta = DocumentMeta("Counter"),
        app = AppSpec("com.example.counter", PageId("p_home")),
        pages = mapOf(
            PageId("p_home") to Page(
                id = PageId("p_home"),
                name = "HomeScreen",
                route = "/home",
                root = NodeId("n_root"),
            ),
        ),
        components = emptyMap(),
        nodes = NodeTable.EMPTY
            .with(
                Node(
                    id = NodeId("n_total"),
                    type = ComponentType("m3.Text"),
                    props = mapOf(
                        PropertyKey("text") to PropertyValue.Const(Value.Str("Total")),
                        PropertyKey("f32") to PropertyValue.Const(Value.Float32(0.1f)),
                        PropertyKey("f64") to PropertyValue.Const(Value.Float64(0.1235)),
                        PropertyKey("color") to
                            PropertyValue.Const(Value.Color(ColorArgb.of(255, 98, 0, 238))),
                    ),
                ),
            )
            .with(
                Node(
                    id = NodeId("n_root"),
                    type = ComponentType("core.Column"),
                    props = mapOf(
                        PropertyKey("spacing") to PropertyValue.Const(Value.Dp(0.1f)),
                        PropertyKey("padding") to PropertyValue.Const(Value.Dp(16.5f)),
                        PropertyKey("width") to PropertyValue.Const(Value.Dp(320f)),
                    ),
                    slots = mapOf(SlotName("children") to listOf(NodeId("n_total"))),
                ),
            ),
    )

    // A writer the test owns, so it can build envelopes the codec would never write.
    private val writer: Cbor = Cbor { useDefiniteLengthEncoding = true }

    @Test
    fun `CBOR and JSON decode to the same document and JSON re-encodes the same bytes`() {
        val cborBytes = CborDocumentCodec.encode(document)
        val fromCbor = CborDocumentCodec.decode(cborBytes)

        assertEquals(document, fromCbor.document)
        assertNull(fromCbor.migratedFrom, "the CBOR arm never migrates")
        assertContentEquals(
            JsonDocumentCodec.encode(document),
            JsonDocumentCodec.encode(fromCbor.document),
            "CBOR -> model -> JSON must produce the canonical JSON bytes",
        )

        val fromJson = JsonDocumentCodec.decode(JsonDocumentCodec.encode(document))
        assertEquals(document, fromJson.document)
        // This document's maps were built in insertion order and the canonical JSON round
        // trip reordered them. Equal values must still write equal bytes, so the CBOR arm
        // applies the JSON writer's canonical order instead of the map's own.
        assertContentEquals(
            cborBytes,
            CborDocumentCodec.encode(fromJson.document),
            "JSON -> model -> CBOR must reproduce the same CBOR bytes",
        )
    }

    @Test
    fun `CBOR encoding is deterministic, current and not JSON`() {
        assertEquals(FORMAT_ID, CborDocumentCodec.formatId)
        assertContentEquals(CborDocumentCodec.encode(document), CborDocumentCodec.encode(document))
        assertFalse(
            CborDocumentCodec.encode(document).contentEquals(JsonDocumentCodec.encode(document)),
            "a binary encoding that equals the JSON bytes is not an encoding",
        )
    }

    @Test
    fun `an older schema version is refused and names forge migrate`() {
        val bytes = writer.encodeToByteArray(
            Envelope.serializer(),
            Envelope(FORMAT_ID, FORMAT_VERSION, 1, document),
        )

        val failure = assertFailsWith<SerializationException> { CborDocumentCodec.decode(bytes) }
        assertTrue(
            "forge migrate" in (failure.message ?: ""),
            "the refusal must name the command that can carry the document forward: ${failure.message}",
        )
    }

    @Test
    fun `a newer schema version throws UnsupportedFutureVersion with both numbers`() {
        val bytes = writer.encodeToByteArray(
            Envelope.serializer(),
            Envelope(FORMAT_ID, FORMAT_VERSION, CURRENT_SCHEMA_VERSION + 1, document),
        )

        val failure = assertFailsWith<UnsupportedFutureVersion> { CborDocumentCodec.decode(bytes) }

        assertEquals(CURRENT_SCHEMA_VERSION + 1, failure.found)
        assertEquals(CURRENT_SCHEMA_VERSION, failure.supported)
    }

    @Test
    fun `a wrong format or layout version is refused`() {
        val wrongFormat = writer.encodeToByteArray(
            Envelope.serializer(),
            Envelope("other.format", FORMAT_VERSION, CURRENT_SCHEMA_VERSION, document),
        )
        assertFailsWith<SerializationException> { CborDocumentCodec.decode(wrongFormat) }

        val wrongLayout = writer.encodeToByteArray(
            Envelope.serializer(),
            Envelope(FORMAT_ID, FORMAT_VERSION + 1, CURRENT_SCHEMA_VERSION, document),
        )
        assertFailsWith<SerializationException> { CborDocumentCodec.decode(wrongLayout) }
    }

    @Test
    fun `an unknown envelope field is an error, and lenient is refused rather than relaxed`() {
        val bytes = writer.encodeToByteArray(
            EnvelopeWithExtra.serializer(),
            EnvelopeWithExtra(FORMAT_ID, FORMAT_VERSION, CURRENT_SCHEMA_VERSION, document, "debug"),
        )

        assertFailsWith<SerializationException> { CborDocumentCodec.decode(bytes) }
        val lenient = assertFailsWith<SerializationException> {
            CborDocumentCodec.decode(bytes, DecodeOptions(lenient = true))
        }
        assertTrue("lenient" in (lenient.message ?: ""), lenient.message ?: "")
    }

    @Test
    fun `malformed bytes fail as serialization errors`() {
        assertFailsWith<SerializationException> { CborDocumentCodec.decode(byteArrayOf(0x00)) }
        assertFailsWith<SerializationException> { CborDocumentCodec.decode(byteArrayOf()) }
    }

    /** [Envelope] with one field too many, to prove the strict read of the full envelope. */
    @Serializable
    private data class EnvelopeWithExtra(
        val format: String,
        val formatVersion: Int,
        val schemaVersion: Int,
        val payload: UiDocument,
        val extra: String,
    )
}
