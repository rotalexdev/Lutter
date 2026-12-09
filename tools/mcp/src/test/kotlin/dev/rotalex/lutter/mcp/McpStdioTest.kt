package dev.rotalex.lutter.mcp

import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.builtins.registerBuiltinActions
import dev.rotalex.lutter.builtins.registerBuiltinEnums
import dev.rotalex.lutter.builtins.registerBuiltinFunctions
import dev.rotalex.lutter.builtins.registerBuiltinIconSets
import dev.rotalex.lutter.builtins.registerBuiltinModifiers
import dev.rotalex.lutter.builtins.registerBuiltinSpecs
import dev.rotalex.lutter.codegen.CodegenOptions
import dev.rotalex.lutter.codegen.KotlinGenerator
import dev.rotalex.lutter.editing.patch.Patch
import dev.rotalex.lutter.editing.patch.PatchOp
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.dsl.buildDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StdioClientTransport
import io.modelcontextprotocol.kotlin.sdk.types.ClientCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The scripted client Phase 28 asks for: a real client over a real stdio process, driving
 * open → plan → apply → generate and refusing where the contract says refuse.
 *
 * The server is this module's own `main` on the test runtime classpath — the same bytes a
 * user would spawn. Generation parity is asserted against the in-process generator on the
 * same schema, which is exactly the CLI's path: if the MCP generate tool ever paraphrases
 * instead of delegating, this test is where it shows.
 */
class McpStdioTest {

    private val json: Json = Json { ignoreUnknownKeys = true }

    private fun fixtureDocument(): UiDocument = buildDocument("mcp-fixture") {
        page(name = "Home", route = "home", id = PageId("p_home")) {
            node(ComponentType("core.Column"), id = NodeId("n_root")) {
                val one = node(ComponentType("m3.Text"), id = NodeId("n_one")) {
                    prop("text", Value.Str("one"))
                }
                val two = node(ComponentType("m3.Text"), id = NodeId("n_two")) {
                    prop("text", Value.Str("two"))
                }
                slot("children", listOf(one, two))
            }
        }
    }

    private fun builtinSchema() = Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
        registerBuiltinSpecs()
        registerBuiltinModifiers()
        registerBuiltinEnums()
        registerBuiltinIconSets()
        registerBuiltinFunctions()
        registerBuiltinActions()
    }

    @Test
    fun `open plan apply generate over stdio, with refusals`() = runBlocking {
        val dir = Files.createTempDirectory("lutter-mcp-test").toFile()
        try {
            withTimeout(120_000) {
                val file = File(dir, "doc.json")
                file.writeBytes(JsonDocumentCodec.encode(fixtureDocument()))

                val process = ProcessBuilder(
                    "java", "-cp", System.getProperty("java.class.path"),
                    "dev.rotalex.lutter.mcp.MainKt",
                ).redirectErrorStream(false).start()
                try {
                    val client = Client(
                        clientInfo = Implementation(name = "lutter-mcp-test", version = "0"),
                        options = io.modelcontextprotocol.kotlin.sdk.types.ClientOptions(
                            capabilities = ClientCapabilities(
                                tools = ClientCapabilities.Tools(),
                                resources = ClientCapabilities.Resources(),
                            ),
                        ),
                    )
                    val transport = StdioClientTransport(
                        input = process.inputStream.asSource().buffered(),
                        output = process.outputStream.asSink().buffered(),
                        error = process.errorStream.asSource().buffered(),
                    ) { StdioClientTransport.StderrSeverity.WARNING }
                    client.connect(transport)

                    val toolNames = client.listTools().tools.map { it.name }.toSet()
                    assertEquals(
                        setOf("open", "validate", "generate", "plan", "apply", "diff"),
                        toolNames,
                        "the six tools, no more, no fewer",
                    )

                    val opened = client.callTool(
                        "open",
                        buildJsonObject { put("path", file.absolutePath) },
                    )
                    assertEquals(false, opened.isError, "open succeeded: $opened")

                    val planned = client.callTool(
                        "plan",
                        buildJsonObject {
                            put("kind", "move")
                            put("node", "n_two")
                            put("parent", "n_root")
                            put("slot", "children")
                            put("index", 0)
                        },
                    )
                    assertEquals(false, planned.isError, "move planned: $planned")
                    val patchElement = assertNotNull(planned.structuredContent?.get("patch"))
                    val patch: Patch = json.decodeFromJsonElement(Patch.serializer(), patchElement)
                    assertTrue(patch.ops.isNotEmpty(), "the plan carries ops")

                    val applied = client.callTool(
                        "apply",
                        buildJsonObject { put("patch", json.encodeToJsonElement(Patch.serializer(), patch)) },
                    )
                    assertEquals(false, applied.isError, "apply landed: $applied")

                    val onDisk: UiDocument = JsonDocumentCodec.decode(file.readBytes()).document
                    assertEquals(
                        listOf(NodeId("n_two"), NodeId("n_one")),
                        onDisk.nodes[NodeId("n_root")]?.slots?.get(SlotName("children")),
                        "the move is in the file, in order",
                    )

                    // Generation parity with the in-process generator on the same bytes.
                    val schema = builtinSchema()
                    val analysis = Analyzer(schema).analyze(onDisk)
                    val expected = KotlinGenerator(schema, CodegenOptions(onDisk.app.packageName))
                        .generate(checkNotNull(analysis.resolved), analysis.diagnostics)
                        .files.files.associate { it.path to it.content }
                    val generated = client.callTool("generate", JsonObject(emptyMap()))
                    assertEquals(false, generated.isError, "generate succeeded: $generated")
                    val filesElement = assertNotNull(generated.structuredContent?.get("files"))
                    val actual: Map<String, String> = (filesElement as kotlinx.serialization.json.JsonArray)
                        .associate { entry ->
                            val obj = entry as JsonObject
                            (obj["path"] as kotlinx.serialization.json.JsonPrimitive).content to
                                (obj["content"] as kotlinx.serialization.json.JsonPrimitive).content
                        }
                    assertEquals(expected, actual, "MCP generate is byte-identical to the in-process generator")

                    // A patch that would leave the document analyzing dirty is refused whole:
                    // diagnostics attached, file untouched.
                    val beforeBytes = file.readBytes()
                    val badPatch = Patch(
                        listOf(
                            PatchOp.SetProp(
                                node = NodeId("n_one"),
                                key = PropertyKey("text"),
                                old = PropertyValue.Const(Value.Str("one")),
                                new = PropertyValue.Const(Value.Int32(3)),
                            ),
                        ),
                    )
                    val refused = client.callTool(
                        "apply",
                        buildJsonObject { put("patch", json.encodeToJsonElement(Patch.serializer(), badPatch)) },
                    )
                    assertEquals(true, refused.isError, "type-breaking patch refused: $refused")
                    assertTrue(
                        file.readBytes().contentEquals(beforeBytes),
                        "a refused apply writes nothing",
                    )

                    client.close()
                } finally {
                    process.destroy()
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `the schema resource is generated from the registries`() = runBlocking {
        val dir = Files.createTempDirectory("lutter-mcp-test")
        try {
            withTimeout(120_000) {
                val process = ProcessBuilder(
                    "java", "-cp", System.getProperty("java.class.path"),
                    "dev.rotalex.lutter.mcp.MainKt",
                ).redirectErrorStream(false).start()
                try {
                    val client = Client(
                        clientInfo = Implementation(name = "lutter-mcp-test", version = "0"),
                        options = io.modelcontextprotocol.kotlin.sdk.types.ClientOptions(
                            capabilities = ClientCapabilities(
                                tools = ClientCapabilities.Tools(),
                                resources = ClientCapabilities.Resources(),
                            ),
                        ),
                    )
                    val transport = StdioClientTransport(
                        input = process.inputStream.asSource().buffered(),
                        output = process.outputStream.asSink().buffered(),
                        error = process.errorStream.asSource().buffered(),
                    ) { StdioClientTransport.StderrSeverity.WARNING }
                    client.connect(transport)

                    val resources = client.listResources().resources.map { it.uri }.toSet()
                    assertEquals(setOf("forge://schema", "forge://format", "forge://document"), resources)

                    val schemaRead = client.readResource("forge://schema")
                    val text = (schemaRead.contents.first() as io.modelcontextprotocol.kotlin.sdk.types.TextResourceContents).text
                    assertTrue(text.contains("core.Column"), "schema resource carries the registry: ${text.take(200)}")
                    assertTrue(text.contains("properties"), "schema resource carries property shapes")

                    val format = client.readResource("forge://format")
                    val formatText = (format.contents.first() as io.modelcontextprotocol.kotlin.sdk.types.TextResourceContents).text
                    assertTrue(formatText.contains("formatVersion"), "format resource states the envelope")

                    client.close()
                } finally {
                    process.destroy()
                }
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
