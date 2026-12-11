package dev.rotalex.lutter.mcp

import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.diagnostic.Severity
import dev.rotalex.lutter.schema.SchemaView
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * The registry snapshot the `lutter://schema` resource serves, and the plan tool's input
 * schema — both **generated from the schema the server was built with**, never restated.
 *
 * A hand-written list of component types would drift from the registry the first time a
 * plugin registered one, and the resource would then describe a schema nobody runs. All of it
 * here reads `SchemaView` registries at call time, so the resource and the plan schema
 * are the same fact the analyzer validates against — and a test pins that a newly
 * registered action reaches this output without a second edit anywhere.
 */
internal object McpSchemas {

    /** The schema view this server validates and generates against. */
    typealias BuiltinSchema = SchemaView<
        ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec,
        >

    /** Every diagnostic as one JSON object: code, severity, message, and where it sits. */
    fun diagnosticJson(diagnostic: Diagnostic): JsonObject = buildJsonObject {
        put("code", diagnostic.code.value)
        put("severity", diagnostic.severity.name)
        put("message", diagnostic.message)
        putJsonObject("location") {
            diagnostic.location.nodeId?.let { put("node", it.value) }
            diagnostic.location.pageId?.let { put("page", it.value) }
            diagnostic.location.componentDeclId?.let { put("component", it.value) }
            diagnostic.location.property?.let { put("property", it.value) }
            diagnostic.location.event?.let { put("event", it.value) }
            put("path", JsonArray(diagnostic.location.path.map { JsonPrimitive(it) }))
        }
    }

    /** [diagnostics] as a JSON array; [summary] counts errors and warnings beside it. */
    fun diagnosticsJson(diagnostics: List<Diagnostic>): JsonObject = buildJsonObject {
        put("errors", diagnostics.count { it.severity == Severity.Error })
        put("warnings", diagnostics.count { it.severity == Severity.Warning })
        put("diagnostics", JsonArray(diagnostics.map { diagnosticJson(it) }))
    }

    /** The whole registry surface: components, modifiers, actions, functions. */
    fun schemaJson(schema: BuiltinSchema): JsonObject = buildJsonObject {
        putJsonObject("components") {
            for (spec in schema.components.all()) {
                putJsonObject(spec.type.value) {
                    put("version", spec.version)
                    put(
                        "properties",
                        JsonArray(spec.properties.map { property ->
                            buildJsonObject {
                                put("key", property.key.value)
                                put("type", property.type.serialTag)
                                put("required", property.required)
                            }
                        }),
                    )
                    put(
                        "slots",
                        JsonArray(spec.slots.map { slot ->
                            buildJsonObject {
                                put("name", slot.name.value)
                                put("cardinality", slot.cardinality.name)
                            }
                        }),
                    )
                    put("events", JsonArray(spec.events.map { JsonPrimitive(it.key.value) }))
                }
            }
        }
        putJsonObject("modifiers") {
            for (spec in schema.modifiers.all()) {
                putJsonObject(spec.type.value) {
                    put("params", JsonArray(spec.params.map { JsonPrimitive(it.key.value) }))
                }
            }
        }
        putJsonObject("actions") {
            for (spec in schema.actions.all()) {
                putJsonObject(spec.id.value) {
                    put("title", spec.metadata.displayName)
                    put("params", JsonArray(spec.params.map { JsonPrimitive(it.key.value) }))
                }
            }
        }
        put("functions", JsonArray(schema.functions.all().map { JsonPrimitive(it.id.value) }))
    }

    /**
     * The `plan` tool's input schema, with the insert kinds' component types enumerated
     * from the registry the server actually runs — a type the schema does not register
     * cannot be offered to a client as a legal insert.
     */
    fun planIntentSchema(schema: BuiltinSchema): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("kind") {
                put("type", "string")
                put("enum", JsonArray(listOf("move", "remove", "setProperty", "insert").map { JsonPrimitive(it) }))
                put("description", "The intent to plan. move/remove/setProperty act on an existing node; insert creates one bare node of the given type.")
            }
            putJsonObject("node") { put("type", "string"); put("description", "Node id acted on (move, remove, setProperty).") }
            putJsonObject("parent") { put("type", "string"); put("description", "Destination parent node id (move, insert).") }
            putJsonObject("slot") { put("type", "string"); put("description", "Destination slot name (move, insert).") }
            putJsonObject("index") { put("type", "integer"); put("description", "Position in the destination slot (move, insert).") }
            putJsonObject("property") { put("type", "string"); put("description", "Property key to set or clear (setProperty).") }
            putJsonObject("value") { put("description", "The new value as a document-format Value object (setProperty); omit to clear the key.") }
            putJsonObject("type") {
                put("type", "string")
                put(
                    "enum",
                    JsonArray(schema.components.all().map { JsonPrimitive(it.type.value) }),
                )
                put("description", "Component type to insert (insert), from the running schema's registry.")
            }
        }
        put("required", JsonArray(listOf(JsonPrimitive("kind"))))
    }

    /** A one-field string schema (`open`/`validate`/`generate` path), named for its role. */
    fun pathSchema(description: String): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("path") {
                put("type", "string")
                put("description", description)
            }
        }
    }
}
