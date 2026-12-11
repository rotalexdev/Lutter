package dev.rotalex.lutter.editing.command

import dev.rotalex.lutter.editing.patch.Patch
import dev.rotalex.lutter.editing.patch.PatchApplier
import dev.rotalex.lutter.editing.patch.PatchOp
import dev.rotalex.lutter.editing.patch.Record
import dev.rotalex.lutter.editing.patch.RecordRef
import dev.rotalex.lutter.model.doc.HostFunctionDecl
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.type.TypeRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * `Command.PutHostFunction` and `Command.RemoveHostFunction` against the document's list.
 *
 * The round-trip property is asserted here by hand — applied, then inverted back to the
 * starting document — because the census table in `CommandPlannerRoundTripTest` is gated on
 * the generated corpus producing an accepted patch, and generated documents declare no host
 * functions for it to remove.
 */
class HostFunctionPlannersTest {

    @Test
    fun `a put appends a declaration the document does not hold`() {
        val before = plannerDocument()

        val result: CommandResult = plan(Command.PutHostFunction(fetchAccount()), before)

        val put = (result as CommandResult.Ok).patch.ops.single() as PatchOp.PutRecord
        assertEquals(RecordRef.HostFunction("fetchAccount", 0), put.ref)
        assertEquals(null, put.old)
        assertEquals(Record.HostFunction(fetchAccount()), put.new)
    }

    @Test
    fun `a put replaces the declaration of the same name where it stands`() {
        val changed = HostFunctionDecl("fetchAccount", listOf(ParamDecl(ParamName("id"), TypeRef.Int64)), TypeRef.Bool)
        val before = plannerDocument().copy(hostFunctions = listOf(fetchAccount(), ping()))

        val result: CommandResult = plan(Command.PutHostFunction(changed), before)

        val put = (result as CommandResult.Ok).patch.ops.single() as PatchOp.PutRecord
        assertEquals(RecordRef.HostFunction("fetchAccount", 0), put.ref)
        assertEquals(Record.HostFunction(fetchAccount()), put.old)
        assertEquals(Record.HostFunction(changed), put.new)
    }

    @Test
    fun `a put whose name is not an identifier is refused`() {
        val result: CommandResult = plan(
            Command.PutHostFunction(HostFunctionDecl("not an ident", emptyList(), null)),
            plannerDocument(),
        )

        val rejected = result as CommandResult.Rejected
        assertEquals(EditCodes.FunctionName, rejected.reasons.single().code)
    }

    @Test
    fun `a remove carries the declaration it takes out`() {
        val before = plannerDocument().copy(hostFunctions = listOf(fetchAccount(), ping()))

        val result: CommandResult = plan(Command.RemoveHostFunction("ping"), before)

        val put = (result as CommandResult.Ok).patch.ops.single() as PatchOp.PutRecord
        assertEquals(RecordRef.HostFunction("ping", 1), put.ref)
        assertEquals(Record.HostFunction(ping()), put.old)
        assertEquals(null, put.new)
    }

    @Test
    fun `a remove of a name the document does not declare is refused`() {
        val result: CommandResult = plan(Command.RemoveHostFunction("ghost"), plannerDocument())

        val rejected = result as CommandResult.Rejected
        assertEquals(EditCodes.UnknownFunction, rejected.reasons.single().code)
    }

    @Test
    fun `a put applies and its inverse restores the starting document`() {
        val before = plannerDocument().copy(hostFunctions = listOf(fetchAccount()))
        val patch = (plan(Command.PutHostFunction(ping()), before) as CommandResult.Ok).patch

        val applied: UiDocument = PatchApplier.apply(patch, before)
        assertEquals(listOf(fetchAccount(), ping()), applied.hostFunctions)
        assertEquals(before, PatchApplier.apply(patch.inverse(), applied))
    }

    @Test
    fun `a remove applies and its inverse restores the starting document`() {
        val before = plannerDocument().copy(hostFunctions = listOf(fetchAccount(), ping()))
        val patch = (plan(Command.RemoveHostFunction("fetchAccount"), before) as CommandResult.Ok).patch

        val applied: UiDocument = PatchApplier.apply(patch, before)
        assertEquals(listOf(ping()), applied.hostFunctions)
        assertEquals(before, PatchApplier.apply(patch.inverse(), applied))
    }

    private fun plan(command: Command, document: UiDocument): CommandResult =
        CommandPlanner.plan(command, document, plannerSchema(), freshIds())
}

private fun fetchAccount(): HostFunctionDecl =
    HostFunctionDecl("fetchAccount", listOf(ParamDecl(ParamName("accountId"), TypeRef.Str)), TypeRef.Str)

private fun ping(): HostFunctionDecl = HostFunctionDecl("ping", emptyList(), null)
