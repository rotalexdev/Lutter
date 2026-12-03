package dev.rotalex.lutter.editing.command

import dev.rotalex.lutter.editing.patch.PatchOp
import dev.rotalex.lutter.editing.patch.Record
import dev.rotalex.lutter.editing.patch.RecordRef
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `Command.PutState` and `Command.RemoveState`, in the places the two tables cannot reach.
 *
 * `CommandLegalityTest` proves each refusal code *is* produced; `CommandPlannerRoundTripTest`
 * proves one put and one remove apply and invert. Neither can say what this file says, and each
 * case below is one of the two rules the round-trip row is silent about:
 *
 *  * **An existing id is replaced where it stands.** The editor's whole editing model is
 *    "read the declaration, copy the field, write it back", so a put that appended instead of
 *    replacing would turn every keystroke in the state panel into a second declaration with the
 *    same name — refused by the sibling rule, and the panel's second edit would never apply.
 *  * **The sibling rule ignores the declaration being written.** A rename to a *different*
 *    sibling's name is refused; a write whose name equals its own is a no-op on that field and
 *    has to be allowed, or the panel could never rewrite a declaration without changing it.
 */
class StatePlannersTest {

    @Test
    fun `a put replaces the declaration with the same id where it stands`() {
        val before = stateDocument(listOf(countDecl(), flagDecl()))
        val changed: StateDecl = countDecl(initial = Value.Int32(7))

        val result: CommandResult = plan(
            Command.PutState(HOME, changed),
            before,
        )

        val patch = (result as CommandResult.Ok).patch
        val put = patch.ops.single() as PatchOp.PutRecord
        assertEquals(RecordRef.Page(HOME), put.ref)
        assertEquals(Record.Page(before.pages.getValue(HOME)), put.old)

        val after: Page = (put.new as Record.Page).value
        assertEquals(
            listOf(changed, flagDecl()),
            after.state,
            "the edit must leave the sibling alone and keep the edited one in its position",
        )
    }

    @Test
    fun `a put appends a declaration the page does not hold`() {
        val before = stateDocument(listOf(countDecl()))

        val result: CommandResult = plan(Command.PutState(HOME, flagDecl()), before)

        val put = (result as CommandResult.Ok).patch.ops.single() as PatchOp.PutRecord
        val after: Page = (put.new as Record.Page).value
        assertEquals(listOf(countDecl(), flagDecl()), after.state)
    }

    @Test
    fun `a put may rewrite a declaration under the name it already has`() {
        val before = stateDocument(listOf(countDecl()))
        val changed: StateDecl = countDecl(initial = Value.Int32(3))

        val result: CommandResult = plan(Command.PutState(HOME, changed), before)

        assertTrue(result is CommandResult.Ok, "rewriting a declaration's own name must not be a sibling clash")
    }

    @Test
    fun `a put refuses a name a sibling already holds`() {
        val before = stateDocument(listOf(countDecl(), flagDecl()))

        val result: CommandResult = plan(
            Command.PutState(HOME, countDecl(name = "flag")),
            before,
        )

        val reasons = (result as CommandResult.Rejected).reasons
        assertEquals(EditCodes.StateName, reasons.single().code)
    }

    @Test
    fun `a put refuses an id an app state holds`() {
        // The analysis pass resolves app state first, so the page declaration would shadow it
        // rather than collide. Nothing would report the shadow; the planner is the only witness.
        val before = stateDocument(listOf(countDecl()), appState = listOf(StateDecl(
            id = COUNT_ID,
            name = "count",
            type = TypeRef.Int32,
            initial = Value.Int32(1),
        )))

        val result: CommandResult = plan(Command.PutState(HOME, countDecl()), before)

        val reasons = (result as CommandResult.Rejected).reasons
        assertEquals(EditCodes.DuplicateId, reasons.single().code)
    }

    @Test
    fun `a remove drops the declaration and keeps the rest`() {
        val before = stateDocument(listOf(countDecl(), flagDecl()))

        val result: CommandResult = plan(Command.RemoveState(HOME, COUNT_ID), before)

        val put = (result as CommandResult.Ok).patch.ops.single() as PatchOp.PutRecord
        val after: Page = (put.new as Record.Page).value
        assertEquals(listOf(flagDecl()), after.state)
    }

    @Test
    fun `a remove refuses a declaration the page does not hold`() {
        val before = stateDocument(listOf(flagDecl()))

        val result: CommandResult = plan(Command.RemoveState(HOME, COUNT_ID), before)

        val reasons = (result as CommandResult.Rejected).reasons
        assertEquals(EditCodes.UnknownState, reasons.single().code)
    }

    private fun plan(command: Command, document: UiDocument): CommandResult =
        CommandPlanner.plan(command, document, plannerSchema(), freshIds())
}

/** A page carrying exactly [states], on the fixture's page id and root. */
private fun stateDocument(
    states: List<StateDecl>,
    appState: List<StateDecl> = emptyList(),
): UiDocument =
    plannerDocument(
        pages = mapOf(HOME to homePage().copy(state = states)),
    ).let { document ->
        if (appState.isEmpty()) document else document.copy(appState = appState)
    }

/** A held `Bool` under its own id, so a row can prove the edit left a sibling alone. */
private fun flagDecl(): StateDecl = StateDecl(
    id = StateId("s_flag"),
    name = "flag",
    type = TypeRef.Bool,
    initial = Value.Bool(false),
)
