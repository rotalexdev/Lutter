package dev.rotalex.lutter.mcp

import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionEmit
import dev.rotalex.lutter.schema.action.ActionMetadata
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.action.action
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.prop
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * The registry-generation half of Phase 28: a newly registered action reaches the schema
 * resource and the plan tool's vocabulary without a second edit anywhere, because both
 * are read out of the registries at call time.
 */
class McpSchemasTest {

    @Test
    fun `a newly registered action appears in the generated schema`() {
        val schema = Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
            action(
                ActionSpec(
                    id = ActionId("test.ping"),
                    metadata = ActionMetadata("Ping"),
                    params = listOf(prop<Nothing>("value", TypeRef.Str, required = true)),
                    emit = ActionEmit.Intrinsic,
                ),
            )
        }

        val json: JsonObject = McpSchemas.schemaJson(schema)
        val actions = assertNotNull(json["actions"]) as JsonObject
        val ping = assertNotNull(actions["test.ping"]) as JsonObject
        assertTrue(
            ping.toString().contains("value"),
            "the custom action's params ride along: $ping",
        )
        assertTrue(
            ping["title"]?.jsonPrimitive?.content == "Ping",
            "the action's own title, not a restatement: $ping",
        )
    }
}
