package dev.rotalex.lutter.mcp

import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.codegen.CodegenOptions
import dev.rotalex.lutter.codegen.GeneratedFile
import dev.rotalex.lutter.codegen.KotlinGenerator
import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandPlanner
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.diff.DocumentDiff
import dev.rotalex.lutter.editing.patch.Patch
import dev.rotalex.lutter.editing.patch.PatchApplier
import dev.rotalex.lutter.editing.template.NodeTemplate
import dev.rotalex.lutter.model.CURRENT_SCHEMA_VERSION
import dev.rotalex.lutter.model.FORMAT_VERSION
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.SchemaView
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.McpException
import io.modelcontextprotocol.kotlin.sdk.types.ReadResourceResult
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.TextResourceContents
import io.modelcontextprotocol.kotlin.sdk.types.ToolAnnotations
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The Lutter MCP server: the editing API as protocol tools, over the same public surface
 * the CLI uses (§36.3's claim, one more embedder).
 *
 * One rule shapes every write: **a write is a [Patch]**. `plan` turns an intent into a
 * patch without touching the document; `apply` takes a patch, refuses it when the result
 * would not analyze clean (with the diagnostics attached, and nothing written), and
 * otherwise writes it back to the opened file. The patch's own inverse is the undo
 * answer — no tool here invents an edit the planner would not make, and every mutation a
 * client can request is one a human could make in the editor.
 *
 * A fresh server (and fresh [McpState]) per session: over HTTP each client gets its own
 * open document, over stdio the process itself is the session.
 *
 * [createServer] is public because the Android host builds its HTTP server from the same
 * factory — one server definition, two hosts, no second implementation to drift.
 */
public object LutterMcp {

    private val json: Json = Json { ignoreUnknownKeys = true }

    public fun createServer(
        schema: SchemaView<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec>,
    ): Server {
        val state = McpState()
        val server = Server(
            serverInfo = Implementation(name = "lutter-mcp", version = "0.1.0"),
            options = ServerOptions(
                capabilities = ServerCapabilities(
                    tools = ServerCapabilities.Tools(listChanged = false),
                    resources = ServerCapabilities.Resources(subscribe = false, listChanged = false),
                ),
            ),
        )
        registerTools(server, schema, state)
        registerResources(server, schema, state)
        return server
    }

    private fun registerTools(
        server: Server,
        schema: McpSchemas.BuiltinSchema,
        state: McpState,
    ) {
        server.addTool(
            name = "open",
            description = "Opens a document file (JSON, migrations applied) as the server's current document.",
            inputSchema = ToolSchema(
                properties = (McpSchemas.pathSchema("Path to the document JSON to open.")["properties"] as? JsonObject),
                required = listOf("path"),
            ),
            toolAnnotations = ToolAnnotations(readOnlyHint = true),
        ) { request ->
            runTool {
                val path = request.requireString("path")
                val document = state.open(path)
                val analysis = Analyzer(schema).analyze(document)
                textResult(
                    text = "opened '$path': ${document.meta.name}, ${document.nodes.size} nodes, " +
                        "${analysis.diagnostics.size} finding(s)",
                    structured = buildJsonObject {
                        put("location", path)
                        put("name", document.meta.name)
                        put("nodes", document.nodes.size)
                        put("diagnostics", McpSchemas.diagnosticsJson(analysis.diagnostics)["diagnostics"]!!)
                    },
                )
            }
        }

        server.addTool(
            name = "validate",
            description = "Analyzes the open document (or the file at path) and returns every diagnostic.",
            inputSchema = ToolSchema(properties = (McpSchemas.pathSchema("Optional path; defaults to the open document.")["properties"] as? JsonObject)),
            toolAnnotations = ToolAnnotations(readOnlyHint = true),
        ) { request ->
            runTool {
                val document = request.pathOrCurrent(state)
                val analysis = Analyzer(schema).analyze(document)
                textResult(
                    text = if (analysis.hasErrors) {
                        "invalid: ${analysis.diagnostics.count { it.severity.name == "Error" }} error(s)"
                    } else {
                        "clean: ${analysis.diagnostics.size} finding(s)"
                    },
                    structured = McpSchemas.diagnosticsJson(analysis.diagnostics),
                    isError = analysis.hasErrors,
                )
            }
        }

        server.addTool(
            name = "generate",
            description = "Generates Kotlin sources for the open document (or the file at path), byte-identical to the CLI's generate.",
            inputSchema = ToolSchema(properties = (McpSchemas.pathSchema("Optional path; defaults to the open document.")["properties"] as? JsonObject)),
            toolAnnotations = ToolAnnotations(readOnlyHint = true),
        ) { request ->
            runTool {
                val document = request.pathOrCurrent(state)
                val analysis = Analyzer(schema).analyze(document)
                val resolved = analysis.resolved
                    ?: return@runTool errorResult("document does not analyze clean", McpSchemas.diagnosticsJson(analysis.diagnostics))
                val result = KotlinGenerator(schema, CodegenOptions(document.app.packageName))
                    .generate(resolved, analysis.diagnostics)
                val newErrors = result.diagnostics.filter { it !in analysis.diagnostics }
                if (newErrors.any { it.severity.name == "Error" }) {
                    return@runTool errorResult("generation refused", McpSchemas.diagnosticsJson(result.diagnostics))
                }
                textResult(
                    text = "generated ${result.files.files.size} file(s)",
                    structured = buildJsonObject {
                        put(
                            "files",
                            kotlinx.serialization.json.JsonArray(
                                result.files.files.map { file: GeneratedFile ->
                                    buildJsonObject {
                                        put("path", file.path)
                                        val bytes: ByteArray? = file.bytes
                                        if (bytes == null) {
                                            put("content", file.content)
                                        } else {
                                            put("bytes", bytes.size)
                                        }
                                    }
                                },
                            ),
                        )
                    },
                )
            }
        }

        server.addTool(
            name = "plan",
            description = "Plans one intent (move, remove, setProperty, insert) against the open document and returns the Patch it would apply, with its inverse. Plans never mutate.",
            inputSchema = ToolSchema(
                properties = (McpSchemas.planIntentSchema(schema)["properties"] as? JsonObject),
                required = listOf("kind"),
            ),
        ) { request ->
            runTool {
                val document = state.current()
                val command = planIntent(request.arguments ?: JsonObject(emptyMap()), state)
                when (val result = CommandPlanner.plan(command, document, schema, state.ids)) {
                    is CommandResult.Ok -> textResult(
                        text = "planned ${result.patch.ops.size} op(s)",
                        structured = patchJson(result.patch, inverted = result.patch.inverse()),
                    )
                    is CommandResult.Rejected -> errorResult(
                        "plan refused",
                        McpSchemas.diagnosticsJson(result.reasons),
                    )
                }
            }
        }

        server.addTool(
            name = "apply",
            description = "Applies a Patch (as returned by plan) to the open document. Refuses — writing nothing — when the patch does not fit the document or the result would not analyze clean; the refusal carries the diagnostics.",
            inputSchema = ToolSchema(
                properties = buildJsonObject {
                    putJsonObject("patch") {
                        put("type", "object")
                        put("description", "A Patch JSON object, as returned by plan.")
                    }
                },
                required = listOf("patch"),
            ),
        ) { request ->
            runTool {
                val patchElement = request.arguments?.get("patch")
                    ?: return@runTool errorResult("apply needs a patch", null)
                val patch: Patch = runCatching {
                    json.decodeFromJsonElement(Patch.serializer(), patchElement)
                }.getOrElse { failure ->
                    return@runTool errorResult("undecodable patch: ${failure.message}", null)
                }
                val current = state.current()
                val next: UiDocument = try {
                    PatchApplier.apply(patch, current)
                } catch (failure: IllegalArgumentException) {
                    return@runTool errorResult("patch does not fit: ${failure.message}", null)
                } catch (failure: IllegalStateException) {
                    return@runTool errorResult("patch refused by identity: ${failure.message}", null)
                }
                val analysis = Analyzer(schema).analyze(next)
                if (analysis.hasErrors) {
                    return@runTool errorResult(
                        "apply refused: the result does not analyze clean; nothing was written",
                        McpSchemas.diagnosticsJson(analysis.diagnostics),
                    )
                }
                state.replace(next)
                textResult(
                    text = "applied ${patch.ops.size} op(s) to ${state.location}",
                    structured = buildJsonObject {
                        put("applied", true)
                        put("inverse", json.encodeToJsonElement(Patch.serializer(), patch.inverse()))
                        put("diagnostics", McpSchemas.diagnosticsJson(analysis.diagnostics)["diagnostics"]!!)
                    },
                )
            }
        }

        server.addTool(
            name = "diff",
            description = "Computes the Patch from one document file to another (both must share identity and app).",
            inputSchema = ToolSchema(
                properties = buildJsonObject {
                    putJsonObject("from") { put("type", "string"); put("description", "Path of the starting document.") }
                    putJsonObject("to") { put("type", "string"); put("description", "Path of the target document.") }
                },
                required = listOf("from", "to"),
            ),
            toolAnnotations = ToolAnnotations(readOnlyHint = true),
        ) { request ->
            runTool {
                val from = state.load(request.requireString("from"))
                val to = state.load(request.requireString("to"))
                val patch: Patch = try {
                    DocumentDiff.compute(from, to)
                } catch (failure: IllegalArgumentException) {
                    return@runTool errorResult("not diffable: ${failure.message}", null)
                }
                textResult(
                    text = "diff: ${patch.ops.size} op(s)",
                    structured = patchJson(patch, inverted = patch.inverse()),
                )
            }
        }
    }

    private fun registerResources(
        server: Server,
        schema: McpSchemas.BuiltinSchema,
        state: McpState,
    ) {
        server.addResource(
            uri = "lutter://schema",
            name = "Schema registries",
            description = "Every component, modifier, action and function the running schema registers, generated from the registries.",
            mimeType = "application/json",
        ) {
            val jsonText = Json { prettyPrint = true }.encodeToString(
                JsonObject.serializer(),
                McpSchemas.schemaJson(schema),
            )
            ReadResourceResult(
                contents = listOf(TextResourceContents(text = jsonText, uri = "lutter://schema", mimeType = "application/json")),
            )
        }

        server.addResource(
            uri = "lutter://format",
            name = "Document format",
            description = "The on-disk document format: envelope, versions and canonical encoding rules.",
            mimeType = "text/plain",
        ) {
            ReadResourceResult(
                contents = listOf(
                    TextResourceContents(
                        text = formatSpecText(),
                        uri = "lutter://format",
                        mimeType = "text/plain",
                    ),
                ),
            )
        }

        server.addResource(
            uri = "lutter://document",
            name = "Open document",
            description = "The currently open document as canonical JSON, or an error when none is open.",
            mimeType = "application/json",
        ) { request ->
            val document = state.document
                ?: throw McpException(code = io.modelcontextprotocol.kotlin.sdk.types.RPCError.ErrorCode.INVALID_PARAMS, message = "no document is open; call open first")
            ReadResourceResult(
                contents = listOf(
                    TextResourceContents(
                        text = JsonDocumentCodec.encode(document).decodeToString(),
                        uri = request.uri,
                        mimeType = "application/json",
                    ),
                ),
            )
        }
    }

    /** The format facts a client needs before writing a document by hand. */
    private fun formatSpecText(): String = buildString {
        appendLine("Lutter document format")
        appendLine("Envelope: {\"format\":\"lutter.ui-document\",\"formatVersion\":$FORMAT_VERSION,\"schemaVersion\":$CURRENT_SCHEMA_VERSION,\"payload\":{...}}")
        appendLine("Payload: UiDocument (meta, app, pages, components, nodes, appState, dataModels, enums, hostFunctions, themes, theme, resources, breakpoints).")
        appendLine("Canonical JSON: sorted object keys, 2-space indent, LF, trailing newline; defaults omitted.")
        appendLine("Nodes live in one normalized table keyed by NodeId; slots hold ordered child ids.")
        appendLine("Older schema versions migrate on read; future versions are refused.")
    }

    // -------------------------------------------------------------------------------------
    // Intent -> Command (the plan tool's whole vocabulary)
    // -------------------------------------------------------------------------------------

    private fun planIntent(arguments: JsonObject, state: McpState): Command {
        val kind: String = arguments.requireKind()
        return when (kind) {
            "move" -> Command.MoveNode(
                id = arguments.nodeId("node"),
                newParent = arguments.nodeId("parent"),
                slot = SlotName(arguments.requireString("slot")),
                index = arguments.requireInt("index"),
            )
            "remove" -> Command.RemoveNode(id = arguments.nodeId("node"))
            "setProperty" -> {
                val valueElement = arguments["value"]
                val value: PropertyValue? = valueElement?.let { element ->
                    PropertyValue.Const(Json.decodeFromJsonElement(Value.serializer(), element))
                }
                Command.SetProperty(
                    node = arguments.nodeId("node"),
                    key = PropertyKey(arguments.requireString("property")),
                    value = value,
                )
            }
            "insert" -> Command.InsertNode(
                parent = arguments.nodeId("parent"),
                slot = SlotName(arguments.requireString("slot")),
                index = arguments.requireInt("index"),
                subtree = NodeTemplate(
                    listOf(Node(id = state.ids.nextNodeId(), type = ComponentType(arguments.requireString("type")))),
                ),
            )
            else -> error("unknown plan kind '$kind'; expected move, remove, setProperty or insert")
        }
    }

    // -------------------------------------------------------------------------------------
    // Result plumbing
    // -------------------------------------------------------------------------------------

    private fun textResult(text: String, structured: JsonObject, isError: Boolean = false): CallToolResult =
        CallToolResult(
            content = listOf(TextContent(text = text)),
            isError = isError,
            structuredContent = structured,
        )

    private fun errorResult(message: String, structured: JsonObject?): CallToolResult =
        CallToolResult(
            content = listOf(TextContent(text = message)),
            isError = true,
            structuredContent = structured,
        )

    private fun patchJson(patch: Patch, inverted: Patch): JsonObject = buildJsonObject {
        put("patch", json.encodeToJsonElement(Patch.serializer(), patch))
        put("inverse", json.encodeToJsonElement(Patch.serializer(), inverted))
    }

    /** Runs one tool body, turning its failures into an error result instead of a crash. */
    private suspend fun runTool(block: suspend () -> CallToolResult): CallToolResult =
        try {
            block()
        } catch (failure: IllegalStateException) {
            errorResult(failure.message ?: "tool refused", null)
        } catch (failure: IllegalArgumentException) {
            errorResult(failure.message ?: "bad arguments", null)
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: Exception) {
            errorResult("${failure::class.simpleName}: ${failure.message}", null)
        }

    private fun io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest.requireString(name: String): String =
        arguments?.get(name)?.let { element ->
            (element as? JsonPrimitive)?.content
        } ?: error("tool argument '$name' is required and must be a string")

    private fun io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest.requireInt(name: String): Int =
        arguments?.get(name)?.let { element ->
            (element as? JsonPrimitive)?.content?.toIntOrNull()
        } ?: error("tool argument '$name' is required and must be an integer")

    private suspend fun io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest.pathOrCurrent(state: McpState): UiDocument {
        val path: String? = arguments?.get("path")?.let { (it as? JsonPrimitive)?.content }
        return if (path != null) state.load(path) else state.current()
    }

    private fun JsonObject.requireKind(): String =
        (this["kind"] as? JsonPrimitive)?.content ?: error("plan kind is required")

    private fun JsonObject.requireString(name: String): String =
        (this[name] as? JsonPrimitive)?.content ?: error("plan field '$name' is required")

    private fun JsonObject.requireInt(name: String): Int =
        (this[name] as? JsonPrimitive)?.content?.toIntOrNull() ?: error("plan field '$name' must be an integer")

    private fun JsonObject.nodeId(name: String): NodeId = NodeId(requireString(name))
}
