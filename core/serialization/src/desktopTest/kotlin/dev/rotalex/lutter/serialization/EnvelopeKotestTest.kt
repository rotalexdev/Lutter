package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.CURRENT_SCHEMA_VERSION
import dev.rotalex.lutter.model.FORMAT_VERSION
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
import io.kotest.matchers.shouldBe
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The envelope as a Kotest spec, mirroring `EnvelopeTest`
 * assertion for assertion: canonical bytes, pinned payload type,
 * strict versions.
 *
 * Seventh file of the T2 migration inside `:core:serialization`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class EnvelopeKotestTest :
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

        fun headerOf(vararg entries: Pair<String, JsonElement>): String =
            CanonicalJsonWriter.write(JsonObject(mapOf(*entries)))

        fun payloadOf(document: UiDocument): JsonObject =
            LutterJson.encodeToJsonElement(UiDocument.serializer(), document) as JsonObject

        fun validHeader(payload: JsonElement): String =
            headerOf(
                "format" to JsonPrimitive(FORMAT_ID),
                "formatVersion" to JsonPrimitive(FORMAT_VERSION),
                "schemaVersion" to JsonPrimitive(CURRENT_SCHEMA_VERSION),
                "payload" to payload,
            )

        fun headerKeys(text: String): List<String> =
            (LutterJson.parseToJsonElement(text) as JsonObject).keys.toList()

        test("an envelope round-trips a document as canonical text") {
            val text =
                encodeEnvelope(document)

            headerKeys(text) shouldBe listOf("format", "formatVersion", "payload", "schemaVersion")
            text.endsWith("\n") shouldBe true
            decodeEnvelope(text) shouldBe document

            LutterJson.decodeFromJsonElement(UiDocument.serializer(), payloadOf(document)) shouldBe document
        }

        test("a newer schema version fails as unsupported future") {
            val text =
                validHeader(payloadOf(document)).replace(
                    "\"schemaVersion\": $CURRENT_SCHEMA_VERSION",
                    "\"schemaVersion\": ${CURRENT_SCHEMA_VERSION + 1}",
                )

            val failure =
                shouldThrow<UnsupportedFutureVersion> {
                    decodeEnvelope(text)
                }

            failure.found shouldBe CURRENT_SCHEMA_VERSION + 1
            failure.supported shouldBe CURRENT_SCHEMA_VERSION
        }

        test("an older schema version migrates and reports where it came from") {
            val text =
                validHeader(payloadOf(document)).replace(
                    "\"schemaVersion\": $CURRENT_SCHEMA_VERSION",
                    "\"schemaVersion\": 1",
                )

            val result =
                decodeEnvelopeResult(text)

            result.document shouldBe document
            result.migratedFrom shouldBe 1
        }

        test("a schema version below the chain fails with its number stated") {
            val text =
                headerOf(
                    "format" to JsonPrimitive(FORMAT_ID),
                    "formatVersion" to JsonPrimitive(FORMAT_VERSION),
                    "schemaVersion" to JsonPrimitive(0),
                    "payload" to payloadOf(document),
                )

            val failure =
                shouldThrow<SerializationException> {
                    decodeEnvelope(text)
                }

            ("0" in failure.message.orEmpty()) shouldBe true
        }

        test("a schema version disagreement fails before the payload shape is examined") {
            val notAPayload =
                JsonPrimitive("not an object")
            val future =
                headerOf(
                    "format" to JsonPrimitive(FORMAT_ID),
                    "formatVersion" to JsonPrimitive(FORMAT_VERSION),
                    "schemaVersion" to JsonPrimitive(CURRENT_SCHEMA_VERSION + 1),
                    "payload" to notAPayload,
                )

            shouldThrow<UnsupportedFutureVersion> {
                decodeEnvelope(future)
            }

            val below =
                headerOf(
                    "format" to JsonPrimitive(FORMAT_ID),
                    "formatVersion" to JsonPrimitive(FORMAT_VERSION),
                    "schemaVersion" to JsonPrimitive(0),
                    "payload" to notAPayload,
                )

            val failure =
                shouldThrow<SerializationException> {
                    decodeEnvelope(below)
                }

            ("0" in failure.message.orEmpty()) shouldBe true
        }

        test("a wrong format id or layout version fails before the payload decodes") {
            val badFormat =
                validHeader(payloadOf(document)).replace(FORMAT_ID, "other.format")

            val formatFailure =
                shouldThrow<SerializationException> {
                    decodeEnvelope(badFormat)
                }

            (FORMAT_ID in formatFailure.message.orEmpty()) shouldBe true

            val badLayout =
                headerOf(
                    "format" to JsonPrimitive(FORMAT_ID),
                    "formatVersion" to JsonPrimitive(FORMAT_VERSION + 1),
                    "schemaVersion" to JsonPrimitive(CURRENT_SCHEMA_VERSION),
                    "payload" to payloadOf(document),
                )

            shouldThrow<SerializationException> {
                decodeEnvelope(badLayout)
            }
        }

        test("unknown envelope fields and unknown model fields are errors") {
            val extraEnvelope =
                JsonObject(
                    (LutterJson.parseToJsonElement(validHeader(payloadOf(document))) as JsonObject).toMap() +
                        ("extra" to JsonPrimitive(1)),
                )

            shouldThrow<SerializationException> {
                decodeEnvelope(CanonicalJsonWriter.write(extraEnvelope))
            }

            val extraModel =
                JsonObject(payloadOf(document).toMap() + ("unknownField" to JsonPrimitive(1)))

            shouldThrow<SerializationException> {
                decodeEnvelope(validHeader(extraModel))
            }
        }

        test("a missing payload or a non-object envelope fails") {
            val noPayload =
                headerOf(
                    "format" to JsonPrimitive(FORMAT_ID),
                    "formatVersion" to JsonPrimitive(FORMAT_VERSION),
                    "schemaVersion" to JsonPrimitive(CURRENT_SCHEMA_VERSION),
                )

            shouldThrow<SerializationException> {
                decodeEnvelope(noPayload)
            }
            shouldThrow<SerializationException> {
                decodeEnvelope("[]\n")
            }
        }
    })
