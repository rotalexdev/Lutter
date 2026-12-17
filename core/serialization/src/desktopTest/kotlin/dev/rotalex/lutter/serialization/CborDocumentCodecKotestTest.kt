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
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.cbor.Cbor

/**
 * The CBOR arm as a Kotest spec, mirroring `CborDocumentCodecTest`
 * assertion for assertion: the same envelope and the same model,
 * in binary.
 *
 * Eighth file of the T2 migration inside `:core:serialization`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
@OptIn(ExperimentalSerializationApi::class)
class CborDocumentCodecKotestTest :
    FunSpec({

        val document =
            UiDocument(
                meta = DocumentMeta("Counter"),
                app = AppSpec("com.example.counter", PageId("p_home")),
                pages =
                    mapOf(
                        PageId("p_home") to
                            Page(
                                id = PageId("p_home"),
                                name = "HomeScreen",
                                route = "/home",
                                root = NodeId("n_root"),
                            ),
                    ),
                components = emptyMap(),
                nodes =
                    NodeTable.EMPTY
                        .with(
                            Node(
                                id = NodeId("n_total"),
                                type = ComponentType("m3.Text"),
                                props =
                                    mapOf(
                                        PropertyKey("text") to PropertyValue.Const(Value.Str("Total")),
                                        PropertyKey("f32") to PropertyValue.Const(Value.Float32(0.1f)),
                                        PropertyKey("f64") to PropertyValue.Const(Value.Float64(0.1235)),
                                        PropertyKey("color") to
                                            PropertyValue.Const(Value.Color(ColorArgb.of(255, 98, 0, 238))),
                                    ),
                            ),
                        ).with(
                            Node(
                                id = NodeId("n_root"),
                                type = ComponentType("core.Column"),
                                props =
                                    mapOf(
                                        PropertyKey("spacing") to PropertyValue.Const(Value.Dp(0.1f)),
                                        PropertyKey("padding") to PropertyValue.Const(Value.Dp(16.5f)),
                                        PropertyKey("width") to PropertyValue.Const(Value.Dp(320f)),
                                    ),
                                slots = mapOf(SlotName("children") to listOf(NodeId("n_total"))),
                            ),
                        ),
            )
        val writer: Cbor = Cbor { useDefiniteLengthEncoding = true }

        test("CBOR and JSON decode to the same document and JSON re-encodes the same bytes") {
            val cborBytes =
                CborDocumentCodec.encode(document)
            val fromCbor =
                CborDocumentCodec.decode(cborBytes)

            fromCbor.document shouldBe document
            fromCbor.migratedFrom.shouldBeNull()
            JsonDocumentCodec
                .encode(document)
                .contentEquals(JsonDocumentCodec.encode(fromCbor.document)) shouldBe true

            val fromJson =
                JsonDocumentCodec.decode(JsonDocumentCodec.encode(document))

            fromJson.document shouldBe document
            cborBytes.contentEquals(CborDocumentCodec.encode(fromJson.document)) shouldBe true
        }

        test("CBOR encoding is deterministic, current and not JSON") {
            CborDocumentCodec.formatId shouldBe FORMAT_ID
            CborDocumentCodec
                .encode(document)
                .contentEquals(CborDocumentCodec.encode(document)) shouldBe true
            CborDocumentCodec
                .encode(document)
                .contentEquals(JsonDocumentCodec.encode(document)) shouldBe false
        }

        test("an older schema version is refused and names lutter migrate") {
            val bytes =
                writer.encodeToByteArray(
                    Envelope.serializer(),
                    Envelope(FORMAT_ID, FORMAT_VERSION, 1, document),
                )

            val failure =
                shouldThrow<SerializationException> {
                    CborDocumentCodec.decode(bytes)
                }

            ("lutter migrate" in failure.message.orEmpty()) shouldBe true
        }

        test("a newer schema version throws UnsupportedFutureVersion with both numbers") {
            val bytes =
                writer.encodeToByteArray(
                    Envelope.serializer(),
                    Envelope(FORMAT_ID, FORMAT_VERSION, CURRENT_SCHEMA_VERSION + 1, document),
                )

            val failure =
                shouldThrow<UnsupportedFutureVersion> {
                    CborDocumentCodec.decode(bytes)
                }

            failure.found shouldBe CURRENT_SCHEMA_VERSION + 1
            failure.supported shouldBe CURRENT_SCHEMA_VERSION
        }

        test("a wrong format or layout version is refused") {
            val wrongFormat =
                writer.encodeToByteArray(
                    Envelope.serializer(),
                    Envelope("other.format", FORMAT_VERSION, CURRENT_SCHEMA_VERSION, document),
                )

            shouldThrow<SerializationException> {
                CborDocumentCodec.decode(wrongFormat)
            }

            val wrongLayout =
                writer.encodeToByteArray(
                    Envelope.serializer(),
                    Envelope(FORMAT_ID, FORMAT_VERSION + 1, CURRENT_SCHEMA_VERSION, document),
                )

            shouldThrow<SerializationException> {
                CborDocumentCodec.decode(wrongLayout)
            }
        }

        test("an unknown envelope field is an error, and lenient is refused rather than relaxed") {
            val bytes =
                writer.encodeToByteArray(
                    SpecEnvelopeWithExtra.serializer(),
                    SpecEnvelopeWithExtra(FORMAT_ID, FORMAT_VERSION, CURRENT_SCHEMA_VERSION, document, "debug"),
                )

            shouldThrow<SerializationException> {
                CborDocumentCodec.decode(bytes)
            }

            val lenient =
                shouldThrow<SerializationException> {
                    CborDocumentCodec.decode(bytes, DecodeOptions(lenient = true))
                }

            ("lenient" in lenient.message.orEmpty()) shouldBe true
        }

        test("malformed bytes fail as serialization errors") {
            shouldThrow<SerializationException> {
                CborDocumentCodec.decode(byteArrayOf(0x00))
            }
            shouldThrow<SerializationException> {
                CborDocumentCodec.decode(byteArrayOf())
            }
        }
    })

/** [Envelope] with one field too many, to prove the strict read of the full envelope. */
@Serializable
private data class SpecEnvelopeWithExtra(
    val format: String,
    val formatVersion: Int,
    val schemaVersion: Int,
    val payload: UiDocument,
    val extra: String,
)
