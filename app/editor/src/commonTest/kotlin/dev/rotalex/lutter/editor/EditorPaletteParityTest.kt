package dev.rotalex.lutter.editor

import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.command.EditCodes
import dev.rotalex.lutter.editing.policy.DropTarget
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Phase 27 T5 at the layer the drag and the tap share: every drop target the palette
 * path offers is one the planner accepts, and a target it does not offer is refused
 * with the planner's own reason — the same rejections a keyboard insert produces,
 * because both gestures end at [EditorSession.insert] and the planner behind it.
 *
 * The enumeration agreement itself (`DropTargets` asking `slotRejections`) is
 * structural and covered in `:engine:editing`; what is pinned here is the editor-side
 * half: the palette's offer and the session's acceptance cannot drift apart without
 * this test noticing.
 */
class EditorPaletteParityTest {

    @Test
    fun `every offered target accepts the insert`() {
        val offered: List<DropTarget> = session().dropTargets(LABEL)
        assertTrue(offered.isNotEmpty(), "the fixture must offer at least one home for a label")

        for (target in offered) {
            val result = session().insert(LABEL, target)
            assertTrue(
                result is CommandResult.Ok,
                "offered target ${target.parent}/${target.slot.value} refused the insert: $result",
            )
        }
    }

    @Test
    fun `a target the palette never offers is refused with the planner's reason`() {
        val session = session()
        // The leaf declares no slots, so no target names it as a parent — and inserting
        // into that invented slot is refused for exactly that undeclared slot.
        val invented = DropTarget(parent = LEAF, slot = CHILDREN, index = 0)
        assertTrue(
            session.dropTargets(LABEL).none { it.parent == LEAF },
            "the leaf is never offered as a parent",
        )

        val result = session.insert(LABEL, invented)

        assertTrue(result is CommandResult.Rejected, "the invented target refused: $result")
        assertTrue(
            (result as CommandResult.Rejected).reasons.any { it.code == EditCodes.UndeclaredSlot },
            "refusal names the undeclared slot: $result",
        )
    }
}
