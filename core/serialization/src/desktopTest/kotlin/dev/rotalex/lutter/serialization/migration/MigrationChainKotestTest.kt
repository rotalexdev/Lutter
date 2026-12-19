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
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The migration chain as a Kotest spec, mirroring
 * `MigrationChainTest` assertion for assertion: current passes
 * through, steps transform, the future is a value.
 *
 * Fourth file of the T2 migration inside `:core:serialization`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class MigrationChainKotestTest :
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

        val synthetic12 =
            object : Migration {
                override val from: Int = 1
                override val to: Int = 2

                override fun apply(payload: JsonObject): JsonObject {
                    val meta =
                        payload["meta"] as? JsonObject
                            ?: throw SerializationException("synthetic v1 to v2 needs object 'meta'")
                    val name =
                        (meta["name"] as? JsonPrimitive)?.takeIf { it.isString }?.content
                            ?: throw SerializationException("synthetic v1 to v2 needs string 'meta.name'")

                    return JsonObject(
                        payload.toMap() +
                            ("meta" to JsonObject(meta.toMap() + ("name" to JsonPrimitive("$name (migrated)")))),
                    )
                }
            }

        fun envelopeOf(schemaVersion: Int): JsonObject {
            val root =
                LutterJson.parseToJsonElement(encodeEnvelope(document)) as JsonObject

            return JsonObject(root.toMap() + ("schemaVersion" to JsonPrimitive(schemaVersion)))
        }

        test("a current document passes through and decodes unmigrated") {
            val result =
                Migrations.migrate(envelopeOf(CURRENT_SCHEMA_VERSION)).shouldBeInstanceOf<MigrationResult.Current>()

            LutterJson.decodeFromJsonElement(UiDocument.serializer(), result.payload) shouldBe document
        }

        test("the synthetic step transforms the payload and the result decodes") {
            val result =
                MigrationChain(listOf(synthetic12))
                    .migrate(envelopeOf(1))
                    .shouldBeInstanceOf<MigrationResult.Migrated>()

            result.migratedFrom shouldBe 1

            val decoded =
                LutterJson.decodeFromJsonElement(UiDocument.serializer(), result.payload)

            decoded shouldBe document.copy(meta = document.meta.copy(name = "Demo (migrated)"))
        }

        test("a newer version returns the typed failure instead of throwing") {
            val result =
                Migrations
                    .migrate(envelopeOf(CURRENT_SCHEMA_VERSION + 1))
                    .shouldBeInstanceOf<MigrationResult.TooNew>()

            result.failure.found shouldBe CURRENT_SCHEMA_VERSION + 1
            result.failure.supported shouldBe CURRENT_SCHEMA_VERSION
        }

        test("the registered chain is contiguous and ends at the current version") {
            val steps =
                Migrations.migrations

            steps.isNotEmpty() shouldBe true
            steps.first().from shouldBe 1
            steps.last().to shouldBe CURRENT_SCHEMA_VERSION
            for ((previous, next) in steps.zipWithNext()) {
                next.from shouldBe previous.to
            }
        }

        test("the registered 1 to 2 step carries the v1 payload unchanged") {
            val result =
                Migrations.migrate(envelopeOf(1)).shouldBeInstanceOf<MigrationResult.Migrated>()

            result.migratedFrom shouldBe 1
            LutterJson.decodeFromJsonElement(UiDocument.serializer(), result.payload) shouldBe document
        }

        test("gaps, old versions and malformed envelopes fail") {
            val dangling =
                object : Migration {
                    override val from: Int = 3
                    override val to: Int = 4

                    override fun apply(payload: JsonObject): JsonObject = payload
                }

            shouldThrow<IllegalArgumentException> {
                MigrationChain(listOf(synthetic12, dangling))
            }
            shouldThrow<SerializationException> {
                Migrations.migrate(envelopeOf(0))
            }
            shouldThrow<SerializationException> {
                Migrations.migrate(JsonObject(emptyMap()))
            }
        }
    })
