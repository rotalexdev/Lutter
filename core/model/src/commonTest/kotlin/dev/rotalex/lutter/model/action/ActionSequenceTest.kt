package dev.rotalex.lutter.model.action

import dev.rotalex.lutter.model.expr.BinaryOp
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.FunctionId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The `ActionSequence` contract: an event handler as data, and the promise that it is.
 *
 * model is two types, so most of what is worth testing here is not a field but a
 * *shape*: that a handler is JSON and not a closure, that its arguments may be computed, that
 * its branches nest, and that all three survive a round trip in the form a document stores
 * them.
 *
 * The tests are grouped by the promise each one defends:
 *
 * * **Actions are data.** A handler round-trips through JSON, and an action id this engine has
 * never heard of still decodes — the D4 property an action needs more than any other
 * record, because a handler is the one part of a document a plugin extends freely.
 * * **Arguments may be computed.** This is the field that makes an action able to read the
 * document at all, and it is the one a future refactor to "just literals" would silently
 * take away.
 * * **Branches nest**, and the depth is a document's business, not the model's.
 * * **The defaults are the wire form**, because a handler that does one thing should be one
 * object on the page rather than three.
 */
class ActionSequenceTest {

    @Test
    fun `a sequence of plain steps round trips`() {
        val sequence = ActionSequence(
            listOf(
                ActionStep(ActionId("state.set")),
                ActionStep(ActionId("nav.navigate")),
                ActionStep(ActionId("nav.back")),
            ),
        )

        val text = Json.encodeToString<ActionSequence>(sequence)

        assertEquals(sequence, Json.decodeFromString<ActionSequence>(text), "lost via '$text'")

        assertEquals(
            """{"steps":[{"action":"state.set"},{"action":"nav.navigate"},{"action":"nav.back"}]}""",
            text,
        )

        assertEquals("state.set", actionOfFirstStep(text), "the action key moved on the wire")
    }

    @Test
    fun `an empty sequence is a sequence`() {

        val empty = ActionSequence(emptyList())

        assertEquals("""{"steps":[]}""", Json.encodeToString<ActionSequence>(empty))
        assertEquals(empty, Json.decodeFromString<ActionSequence>("""{"steps":[]}"""))
    }

    @Test
    fun `an action this engine has never heard of still decodes`() {

        val text = "{\"steps\":[{\"action\":\"vendor.track\",\"args\":{\"event\":{\"type\":" +
            "\"const\",\"value\":{\"type\":\"str\",\"v\":\"checkout\"}}}}]}"

        val decoded = Json.decodeFromString<ActionSequence>(text)

        assertEquals(1, decoded.steps.size)
        assertEquals(ActionId("vendor.track"), decoded.steps[0].action)
        assertEquals(
            PropertyValue.Const(Value.Str("checkout")),
            decoded.steps[0].args[PropertyKey("event")],
        )
        assertEquals(text, Json.encodeToString<ActionSequence>(decoded), "the round trip rewrote it")
    }

    @Test
    fun `an argument may be a computed expression and not only a constant`() {

        val step = ActionStep(
            action = ActionId("state.set"),
            args = mapOf(
                PropertyKey("key") to PropertyValue.Const(Value.Str("s_count")),
                PropertyKey("value") to PropertyValue.Computed(
                    Expr.Binary(
                        op = BinaryOp.Add,
                        left = Expr.Ref(RefTarget.State(StateId("s_count"))),
                        right = Expr.Const(Value.Int32(1)),
                    ),
                ),
            ),
        )

        val text = Json.encodeToString<ActionSequence>(ActionSequence(listOf(step)))

        assertEquals(
            step,
            Json.decodeFromString<ActionSequence>(text).steps[0],
            "the computed argument came back as something else: '$text'",
        )
        assertTrue("\"type\":\"const\"" in text, "the constant arm lost its tag: '$text'")
        assertTrue("\"type\":\"expr\"" in text, "the computed arm lost its tag: '$text'")

        assertTrue("\"op\":\"add\"" in text, "the operator is not a bare word: '$text'")
    }

    @Test
    fun `an argument map is keyed by a checked name on both sides`() {

        assertEquals(
            "{\"steps\":[{\"action\":\"state.set\",\"args\":{\"value\":{\"type\":\"const\"," +
                "\"value\":{\"type\":\"i32\",\"v\":7}}}}]}",
            Json.encodeToString<ActionSequence>(
                ActionSequence(
                    listOf(
                        ActionStep(
                            action = ActionId("state.set"),
                            args = mapOf(
                                PropertyKey("value") to PropertyValue.Const(Value.Int32(7)),
                            ),
                        ),
                    ),
                ),
            ),
        )

        assertFailsWith<IllegalArgumentException> { PropertyKey("has space") }
        assertFailsWith<IllegalArgumentException> { PropertyKey("has.dot") }
        assertFailsWith<SerializationException> {
            Json.decodeFromString<ActionSequence>(
                """{"steps":[{"action":"state.set","args":{"value":{"type":"bind","expr":"s_count"}}}]}""",
            )
        }
    }

    @Test
    fun `a flow if nests a sequence inside a step inside a sequence`() {

        val sequence = ActionSequence(
            listOf(
                ActionStep(
                    action = ActionId("flow.if"),
                    args = mapOf(
                        PropertyKey("cond") to PropertyValue.Computed(
                            Expr.Binary(
                                op = BinaryOp.Gt,
                                left = Expr.Ref(RefTarget.State(StateId("s_count"))),
                                right = Expr.Const(Value.Int32(0)),
                            ),
                        ),
                    ),
                    branches = mapOf(
                        BranchName("then") to ActionSequence(
                            listOf(ActionStep(ActionId("nav.back"))),
                        ),
                        BranchName("else") to ActionSequence(emptyList()),
                    ),
                ),
            ),
        )

        val text = Json.encodeToString<ActionSequence>(sequence)
        val decoded = Json.decodeFromString<ActionSequence>(text)

        assertEquals(sequence, decoded, "the branch nesting did not survive: '$text'")

        val step = decoded.steps[0]
        assertEquals(ActionId("flow.if"), step.action)
        assertEquals(2, step.branches.size, "a branch was lost: ${step.branches}")
        assertEquals(
            ActionId("nav.back"),
            step.branches.getValue(BranchName("then")).steps[0].action,
            "the 'then' branch lost its step",
        )
        assertEquals(
            0,
            step.branches.getValue(BranchName("else")).steps.size,
            "the 'else' branch is not empty",
        )
    }

    @Test
    fun `a branch holds a computed argument of its own`() {

        val inner = ActionStep(
            action = ActionId("state.set"),
            args = mapOf(
                PropertyKey("value") to PropertyValue.Computed(
                    Expr.Call(
                        function = FunctionId("core.coalesce"),
                        args = listOf(Expr.Const(Value.Null), Expr.Const(Value.Int32(0))),
                    ),
                ),
            ),
        )
        val nested = ActionStep(
            action = ActionId("flow.if"),
            branches = mapOf(BranchName("then") to ActionSequence(listOf(inner))),
        )
        val step = ActionStep(
            action = ActionId("flow.if"),
            branches = mapOf(BranchName("then") to ActionSequence(listOf(nested))),
        )

        val text = Json.encodeToString<ActionSequence>(ActionSequence(listOf(step)))
        val decoded = Json.decodeFromString<ActionSequence>(text)

        assertEquals(step, decoded.steps[0], "the nested branch did not survive: '$text'")
        assertTrue("\"type\":\"expr\"" in text, "the nested computed arm lost its tag: '$text'")
        assertTrue("\"core.coalesce\"" in text, "the function id is not a bare string: '$text'")
    }

    @Test
    fun `the branch names in the plan are the ones a document may use`() {

        val names = listOf(BranchName("then"), BranchName("else"))

        assertEquals(listOf("then", "else"), names.map { it.value })
        assertEquals(listOf("then", "else"), names.map { it.toString() })
    }

    @Test
    fun `a step that omits its arguments and branches gets them back`() {

        val decoded = Json.decodeFromString<ActionSequence>("""{"steps":[{"action":"nav.back"}]}""")

        val step = decoded.steps[0]
        assertEquals(ActionId("nav.back"), step.action)
        assertEquals(emptyMap<PropertyKey, PropertyValue>(), step.args, "args did not come back empty")
        assertEquals(
            emptyMap<BranchName, ActionSequence>(),
            step.branches,
            "branches did not come back empty",
        )

        assertEquals("""{"steps":[{"action":"nav.back"}]}""", Json.encodeToString(decoded))
    }

    @Test
    fun `an action id is a namespaced registry key`() {

        for (id in listOf("nav.navigate", "nav.back", "state.set", "flow.if", "host.call")) {
            assertEquals(id, ActionId(id).value, "the id did not read back as itself")
            assertEquals(id, ActionId(id).toString(), "the id does not read as itself in a log")
        }

        assertFailsWith<IllegalArgumentException> { ActionId("navigate") }
    }

    @Test
    fun `a malformed handler is refused rather than half read`() {

        assertFailsWith<SerializationException> {
            Json.decodeFromString<ActionSequence>("""{"action":"nav.back"}""")
        }

        assertFails {
            Json.decodeFromString<ActionSequence>("""{"steps":[{"action":"navigate"}]}""")
        }
    }

    @Test
    fun `an action is data and a document diff can tell two of them apart`() {

        val left = ActionSequence(listOf(ActionStep(ActionId("nav.back"))))
        val right = ActionSequence(listOf(ActionStep(ActionId("nav.back"))))
        val different = ActionSequence(listOf(ActionStep(ActionId("nav.navigate"))))

        assertEquals(left, right, "two equal handlers did not compare equal")
        assertNotEquals(left, different, "two different handlers compared equal")
        assertEquals(
            Json.encodeToString<ActionSequence>(left),
            Json.encodeToString<ActionSequence>(right),
            "two equal handlers did not produce the same bytes",
        )
    }

    /**
 * The `action` field of the first step, read out of encoded JSON.
 *
 * `ActionStep` is a plain `@Serializable` data class and not a sealed union, so it has no
 * discriminator: `action` is a field of an element of a list, not a tag on a variant. The
 * helper is here for the one claim that needs it — that the field is *named* `action` on
 * the wire, which is as much a format contract as a `@SerialName` is, because a document
 * written by another tool depends on the spelling and nothing in this module would notice
 * a rename.
 */
    private fun actionOfFirstStep(text: String): String =

        Json.parseToJsonElement(text)
            .jsonObject.getValue("steps")
            .jsonArray[0]
            .jsonObject
            .getValue("action")
            .jsonPrimitive
            .content
}
