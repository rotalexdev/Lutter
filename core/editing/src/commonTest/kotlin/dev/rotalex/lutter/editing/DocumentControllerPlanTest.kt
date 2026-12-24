package dev.rotalex.lutter.editing

import dev.rotalex.lutter.editing.command.CARD
import dev.rotalex.lutter.editing.command.CONTENT
import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.command.EditCodes
import dev.rotalex.lutter.editing.command.GAMMA
import dev.rotalex.lutter.editing.command.ROOT
import dev.rotalex.lutter.model.doc.UiDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * [DocumentController.plan]: the legality oracle a surface asks before offering an edit.
 *
 * The claims are the ones a dialog host relies on when it lists options the planner has
 * already judged: a legal plan hands back the patch without touching the document, a
 * refusal names the same code dispatch would, and neither enters history — a preview that
 * recorded would spend undo steps on edits nobody confirmed.
 */
class DocumentControllerPlanTest {
    @Test
    fun `a legal plan returns its patch and applies nothing`() {
        val controller = controller()
        val before: UiDocument = controller.state.value.document

        val planned: CommandResult = controller.plan(Command.WrapNode(GAMMA, CARD, CONTENT))

        assertTrue(planned is CommandResult.Ok, "expected a planned patch, got $planned")
        assertTrue(planned.patch.ops.isNotEmpty(), "a wrap must plan at least the wrapper insertion")
        assertSameDocument(before, controller.state.value.document, "planning applied the wrap")
        assertEquals(0L, controller.state.value.revision, "planning advanced the revision")
        assertFalse(controller.state.value.canUndo, "planning entered history")
    }

    @Test
    fun `an illegal plan refuses with the dispatch code and applies nothing`() {
        val controller = controller()
        val before: UiDocument = controller.state.value.document

        val planned: CommandResult = controller.plan(Command.WrapNode(ROOT, CARD, CONTENT))

        assertTrue(planned is CommandResult.Rejected, "expected a refusal, got $planned")
        assertEquals(
            listOf(EditCodes.NoParent),
            planned.reasons.map { it.code },
            "the root wrap refusal must name NoParent, got ${planned.reasons}",
        )
        assertSameDocument(before, controller.state.value.document, "a refused plan changed the document")
        assertFalse(controller.state.value.canUndo, "a refused plan entered history")
    }

    @Test
    fun `a planned command still dispatches for real afterwards`() {
        val controller = controller()

        assertTrue(controller.plan(Command.WrapNode(GAMMA, CARD, CONTENT)) is CommandResult.Ok)
        val dispatched: CommandResult = controller.dispatch(Command.WrapNode(GAMMA, CARD, CONTENT))

        assertTrue(dispatched is CommandResult.Ok, "the planned wrap refused on dispatch: $dispatched")
        assertTrue(controller.state.value.canUndo, "the real dispatch entered no history")
        val wrappers =
            controller.state.value.document.nodes
                .ids()
                .map {
                    controller.state.value.document.nodes
                        .require(it)
                }.filter { it.type == CARD }
        assertTrue(wrappers.isNotEmpty(), "no Card wrapper landed after planning then dispatching")
    }
}
