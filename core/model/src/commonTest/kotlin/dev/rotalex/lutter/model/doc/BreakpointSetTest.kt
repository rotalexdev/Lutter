package dev.rotalex.lutter.model.doc

import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json

/** The width resolver: nearest declared row at or below the width answers, per node and per key. */
class BreakpointSetTest {

    private val root: NodeId = NodeId("n_root")
    private val other: NodeId = NodeId("n_other")

    private val set: BreakpointSet = BreakpointSet(
        listOf(
            BreakpointRow(
                BreakpointClass.Compact,
                slotSelections = mapOf(root to setOf(SlotName("children"))),
                propertyOverrides = mapOf(
                    root to mapOf(PropertyKey("spacing") to PropertyValue.Const(Value.Dp(4f))),
                ),
            ),
            BreakpointRow(
                BreakpointClass.Medium,
                propertyOverrides = mapOf(
                    root to mapOf(PropertyKey("spacing") to PropertyValue.Const(Value.Dp(8f))),
                ),
            ),
            BreakpointRow(
                BreakpointClass.Expanded,
                slotSelections = mapOf(root to setOf(SlotName("content"))),
                propertyOverrides = mapOf(
                    other to mapOf(PropertyKey("text") to PropertyValue.Const(Value.Str("Wide"))),
                ),
            ),
        ),
    )

    @Test
    fun `the class boundaries are 600 and 840`() {
        assertEquals(BreakpointClass.Compact, BreakpointClass.of(0))
        assertEquals(BreakpointClass.Compact, BreakpointClass.of(599))
        assertEquals(BreakpointClass.Medium, BreakpointClass.of(600))
        assertEquals(BreakpointClass.Medium, BreakpointClass.of(839))
        assertEquals(BreakpointClass.Expanded, BreakpointClass.of(840))
        assertEquals(BreakpointClass.Expanded, BreakpointClass.of(2000))
    }

    @Test
    fun `the answering row is the greatest minimum at or below the width`() {
        assertEquals(BreakpointClass.Compact, set.rowFor(0)?.breakpointClass)
        assertEquals(BreakpointClass.Medium, set.rowFor(700)?.breakpointClass)
        assertEquals(BreakpointClass.Expanded, set.rowFor(900)?.breakpointClass)
    }

    @Test
    fun `a selection inherits from the nearest row below that declares one`() {
        assertEquals(setOf(SlotName("children")), set.slotSelection(root, 700))
        assertEquals(setOf(SlotName("content")), set.slotSelection(root, 900))
        assertNull(set.slotSelection(other, 900))
    }

    @Test
    fun `an override inherits per key from the nearest row below`() {
        val spacing: PropertyKey = PropertyKey("spacing")
        assertEquals(PropertyValue.Const(Value.Dp(4f)), set.propertyOverride(root, spacing, 500))
        assertEquals(PropertyValue.Const(Value.Dp(8f)), set.propertyOverride(root, spacing, 700))
        assertEquals(PropertyValue.Const(Value.Dp(8f)), set.propertyOverride(root, spacing, 900))
        assertEquals(
            PropertyValue.Const(Value.Str("Wide")),
            set.propertyOverride(other, PropertyKey("text"), 900),
        )
        assertNull(set.propertyOverride(other, PropertyKey("text"), 700))
    }

    @Test
    fun `a set round trips through JSON`() {
        val encoded: String = Json.encodeToString(set)

        assertEquals(set, Json.decodeFromString<BreakpointSet>(encoded))
    }
}
