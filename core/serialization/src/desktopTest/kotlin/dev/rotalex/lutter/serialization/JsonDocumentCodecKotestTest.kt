package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.CURRENT_SCHEMA_VERSION
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The JSON document codec as a Kotest spec, mirroring
 * `JsonDocumentCodecTest` assertion for assertion: canonical
 * bytes, pinned base type, typed failures.
 *
 * Second file of the T2 migration inside `:core:serialization`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class JsonDocumentCodecKotestTest :
    FunSpec({

        val document =
            UiDocument(
                meta = DocumentMeta("Demo"),
                app = AppSpec("com.example.demo", PageId("p_home")),
                pages =
                    mapOf(
                        PageId("p_home") to Page(PageId("p_home"), "HomeScreen", "/home", root = NodeId("n_root")),
                    ),
                components = emptyMap(),
                nodes = NodeTable.EMPTY.with(Node(id = NodeId("n_root"), type = ComponentType("core.Column"))),
            )

        test("encode decodes back to the same document with no migration") {
            val decoded =
                JsonDocumentCodec.decode(JsonDocumentCodec.encode(document))

            decoded.document shouldBe document
            decoded.migratedFrom.shouldBeNull()
            decoded.warnings.isEmpty() shouldBe true
        }

        test("encoding is byte-deterministic under the codec identity") {
            JsonDocumentCodec.formatId shouldBe FORMAT_ID

            val first =
                JsonDocumentCodec.encode(document)

            first.contentEquals(JsonDocumentCodec.encode(document)) shouldBe true
            first.decodeToString().endsWith("\n") shouldBe true
        }

        test("a newer schema version throws unsupported future with both numbers") {
            val text =
                encodeEnvelope(document).replace(
                    "\"schemaVersion\": $CURRENT_SCHEMA_VERSION",
                    "\"schemaVersion\": ${CURRENT_SCHEMA_VERSION + 1}",
                )

            val failure =
                shouldThrow<UnsupportedFutureVersion> {
                    JsonDocumentCodec.decode(text.encodeToByteArray())
                }

            failure.found shouldBe CURRENT_SCHEMA_VERSION + 1
            failure.supported shouldBe CURRENT_SCHEMA_VERSION
        }

        test("unknown envelope fields fail strictly and decode leniently") {
            val root =
                LutterJson.parseToJsonElement(encodeEnvelope(document)) as JsonObject
            val bytes =
                CanonicalJsonWriter
                    .write(
                        JsonObject(root.toMap() + ("trace" to JsonPrimitive("debug"))),
                    ).encodeToByteArray()

            shouldThrow<SerializationException> {
                JsonDocumentCodec.decode(bytes)
            }
            JsonDocumentCodec.decode(bytes, DecodeOptions(lenient = true)).document shouldBe document
        }

        test("unknown model fields, old versions and malformed bytes fail as serialization errors") {
            val envelope =
                LutterJson.parseToJsonElement(encodeEnvelope(document)) as JsonObject
            val payload =
                envelope["payload"] as JsonObject
            val extraModel =
                JsonObject(
                    envelope.toMap() +
                        ("payload" to JsonObject(payload.toMap() + ("unknownField" to JsonPrimitive(1)))),
                )

            shouldThrow<SerializationException> {
                JsonDocumentCodec.decode(CanonicalJsonWriter.write(extraModel).encodeToByteArray())
            }

            val old =
                JsonObject(envelope.toMap() + ("schemaVersion" to JsonPrimitive(0)))

            shouldThrow<SerializationException> {
                JsonDocumentCodec.decode(CanonicalJsonWriter.write(old).encodeToByteArray())
            }
            shouldThrow<SerializationException> {
                JsonDocumentCodec.decode("not json{".encodeToByteArray())
            }
            shouldThrow<SerializationException> {
                JsonDocumentCodec.decode("[]\n".encodeToByteArray())
            }
        }
    })
