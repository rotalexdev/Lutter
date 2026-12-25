package dev.rotalex.lutter.editing

import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.command.EditCodes
import dev.rotalex.lutter.editing.command.MINTED_ONE
import dev.rotalex.lutter.editing.command.MINTED_TWO
import dev.rotalex.lutter.editing.command.TEXT
import dev.rotalex.lutter.editing.command.TEXT_KEY
import dev.rotalex.lutter.editing.command.baseRows
import dev.rotalex.lutter.editing.command.freeText
import dev.rotalex.lutter.editing.command.plannerDocument
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.expr.Expr
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.RefTarget
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The validated component record commands end to end through a controller: a legal put or
 * remove is one undo step, and every param rule refused is refused by name with the
 * document byte-identical and history untouched.
 *
 * The body is one detached text row reading its `label` param; the instance is one
 * detached `doc.Hero` row. Detached rows are the shape an extracted body and a placed
 * instance are actually in, so the refusals are exercised against the real ownership and
 * binding facts rather than a stand-in.
 */
class ComponentRecordCommandsTest {
    @Test
    fun `putting a new component is one undo step`() {
        val document = plannerDocument(rows = baseRows() + freeText())
        val controller = controller(initial = document)

        val result = controller.dispatch(Command.PutComponent(hero(params = listOf(label(required = true)))))

        assertTrue(result is CommandResult.Ok, "the legal put was refused: $result")
        assertEquals(
            hero(params = listOf(label(required = true))),
            controller.state.value.document.components[ComponentDeclId("Hero")],
        )
        assertTrue(controller.undo())
        assertSameDocument(document, controller.state.value.document, "undo did not restore the undeclared document")
        assertFalse(controller.undo(), "the put took more than one undo step")
    }

    @Test
    fun `renaming an unbound and unread param is allowed in the same write`() {
        val document =
            plannerDocument(
                rows = baseRows() + freeText(),
                components = mapOf(heroDeclId to hero(params = listOf(label(required = true)))),
            )
        val controller = controller(initial = document)
        val renamed = ParamDecl(ParamName("title"), TypeRef.Str, required = true)

        val result = controller.dispatch(Command.PutComponent(hero(params = listOf(renamed))))

        assertTrue(result is CommandResult.Ok, "the unbound rename was refused: $result")
        assertEquals(
            listOf(renamed),
            controller.state.value.document.components
                .getValue(heroDeclId)
                .params,
        )
    }

    @Test
    fun `removing a param the body reads is refused by name with zero writes`() {
        val document =
            plannerDocument(
                rows = baseRows() + readingBody(),
                components = mapOf(heroDeclId to hero(params = listOf(label(required = true)))),
            )
        val controller = controller(initial = document)

        val result = controller.dispatch(Command.PutComponent(hero()))

        assertTrue(result is CommandResult.Rejected, "the dangling removal was accepted")
        assertEquals(listOf(EditCodes.ComponentParam), result.reasons.map { it.code })
        assertTrue(
            result.reasons
                .first()
                .message
                .contains("'label'"),
            "the refusal does not name the param: ${result.reasons.first().message}",
        )
        assertSameDocument(document, controller.state.value.document, "the refusal changed the document")
        assertFalse(controller.state.value.canUndo, "the refusal entered history")
    }

    @Test
    fun `retyping a param an instance binds is refused by name with zero writes`() {
        val document =
            plannerDocument(
                rows = baseRows() + freeText() + boundInstance(),
                components = mapOf(heroDeclId to hero(params = listOf(label(required = true)))),
            )
        val controller = controller(initial = document)
        val retyped = ParamDecl(ParamName("label"), TypeRef.Int32, required = true)

        val result = controller.dispatch(Command.PutComponent(hero(params = listOf(retyped))))

        assertTrue(result is CommandResult.Rejected, "the bound retype was accepted")
        assertEquals(listOf(EditCodes.ComponentParam), result.reasons.map { it.code })
        assertTrue(
            result.reasons
                .first()
                .message
                .contains("bound by 1 instance"),
            "the refusal does not name the binding: ${result.reasons.first().message}",
        )
        assertSameDocument(document, controller.state.value.document, "the refusal changed the document")
        assertFalse(controller.state.value.canUndo, "the refusal entered history")
    }

    @Test
    fun `removing a component with no instances is one undo step`() {
        val document =
            plannerDocument(
                rows = baseRows() + freeText(),
                components = mapOf(heroDeclId to hero(params = listOf(label(required = true)))),
            )
        val controller = controller(initial = document)

        val result = controller.dispatch(Command.RemoveComponent(heroDeclId))

        assertTrue(result is CommandResult.Ok, "the legal remove was refused: $result")
        assertTrue(heroDeclId !in controller.state.value.document.components)
        assertTrue(MINTED_ONE in controller.state.value.document.nodes, "the body rows were taken with the record")
        assertTrue(controller.undo())
        assertSameDocument(document, controller.state.value.document, "undo did not restore the declaration")
        assertFalse(controller.undo(), "the remove took more than one undo step")
    }

    @Test
    fun `removing a component instances stand under is refused with zero writes`() {
        val document =
            plannerDocument(
                rows = baseRows() + freeText() + boundInstance(),
                components = mapOf(heroDeclId to hero(params = listOf(label(required = true)))),
            )
        val controller = controller(initial = document)

        val result = controller.dispatch(Command.RemoveComponent(heroDeclId))

        assertTrue(result is CommandResult.Rejected, "the in-use remove was accepted")
        assertEquals(listOf(EditCodes.ComponentInUse), result.reasons.map { it.code })
        assertSameDocument(document, controller.state.value.document, "the refusal changed the document")
        assertFalse(controller.state.value.canUndo, "the refusal entered history")
    }

    private fun hero(params: List<ParamDecl> = emptyList()): ComponentDecl =
        ComponentDecl(
            id = heroDeclId,
            name = "Hero",
            params = params,
            slots = emptyList(),
            root = MINTED_ONE,
        )

    private fun label(required: Boolean): ParamDecl = ParamDecl(ParamName("label"), TypeRef.Str, required = required)

    /** The detached body row, reading its `label` param through its text. */
    private fun readingBody(): Node =
        Node(
            id = MINTED_ONE,
            type = TEXT,
            props = mapOf(TEXT_KEY to PropertyValue.Computed(Expr.Ref(RefTarget.Param(ParamName("label"))))),
        )

    /** A detached instance binding `label`. */
    private fun boundInstance(): Node =
        Node(
            id = MINTED_TWO,
            type = ComponentType("doc.Hero"),
            props = mapOf(PropertyKey("label") to PropertyValue.Const(Value.Str("Live"))),
        )

    private companion object {
        val heroDeclId: ComponentDeclId = ComponentDeclId("Hero")
    }
}
