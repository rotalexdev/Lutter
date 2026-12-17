package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.HostFunctionDecl
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.type.TypeRef
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Explicit nulls as a Kotest spec, mirroring `ExplicitNullsTest`
 * assertion for assertion: a null key leaves the wire, and an
 * absent nullable comes back as that null.
 *
 * Sixth file of the T2 migration inside `:core:serialization`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ExplicitNullsKotestTest :
    FunSpec({

        val unitHost =
            HostFunctionDecl(
                name = "submitOrder",
                params = emptyList(),
                returns = null,
            )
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
                hostFunctions = listOf(unitHost),
            )

        test("a unit host function writes no returns key") {
            val text =
                CanonicalJsonWriter.encode(HostFunctionDecl.serializer(), unitHost)

            LutterJson
                .parseToJsonElement(text)
                .jsonObject.keys
                .toList() shouldBe listOf("name", "params")
        }

        test("an absent returns key decodes as a null return") {
            val text =
                """{"name":"submitOrder","params":[]}"""

            val decoded =
                LutterJson.decodeFromString(HostFunctionDecl.serializer(), text)

            decoded shouldBe unitHost
            decoded.returns.shouldBeNull()
        }

        test("an icon with no set writes no set key") {
            val text =
                CanonicalJsonWriter.encode(TypeRef.serializer(), TypeRef.Icon(set = null))
            val encoded =
                LutterJson.parseToJsonElement(text).jsonObject

            encoded.keys.toList() shouldBe listOf("type")
            encoded.getValue("type").jsonPrimitive.content shouldBe "icon"
        }

        test("an absent set key decodes as a null icon set") {
            val decoded =
                LutterJson.decodeFromString(TypeRef.serializer(), """{"type": "icon"}""")

            decoded shouldBe TypeRef.Icon(set = null)
            (decoded as TypeRef.Icon).set.shouldBeNull()
        }

        test("a unit host function survives the codec with no returns key") {
            val bytes =
                JsonDocumentCodec.encode(document)
            val encoded =
                (LutterJson.parseToJsonElement(bytes.decodeToString()) as JsonObject)
                    .getValue("payload")
                    .jsonObject
                    .getValue("hostFunctions")
                    .jsonArray
                    .single()
                    .jsonObject

            encoded.keys.toList() shouldBe listOf("name", "params")

            val decoded =
                JsonDocumentCodec.decode(bytes).document

            decoded shouldBe document
            decoded.hostFunctions
                .single()
                .returns
                .shouldBeNull()
        }
    })
