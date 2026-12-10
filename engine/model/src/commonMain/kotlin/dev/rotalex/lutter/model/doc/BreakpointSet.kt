package dev.rotalex.lutter.model.doc

import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Which Material window-size class a width falls in: compact below 600dp, expanded from 840dp. */
@Serializable
public enum class BreakpointClass(public val defaultMinWidthDp: Int) {
    @SerialName("compact")
    Compact(0),

    @SerialName("medium")
    Medium(600),

    @SerialName("expanded")
    Expanded(840),
    ;

    public companion object {
        /** The class [widthDp] falls in, by the 600/840 thresholds. */
        public fun of(widthDp: Int): BreakpointClass = when {
            widthDp >= Expanded.defaultMinWidthDp -> Expanded
            widthDp >= Medium.defaultMinWidthDp -> Medium
            else -> Compact
        }
    }
}

/**
 * The width rows a document declares. A row answers from its minimum width up,
 * until the next row takes over; undeclared facts fall back to the base tree.
 */
@Serializable
public data class BreakpointSet(

    public val rows: List<BreakpointRow> = emptyList(),
) {
    /** The row answering [widthDp]: greatest minimum width at or below it, or null below the first row. */
    public fun rowFor(widthDp: Int): BreakpointRow? =
        rows.filter { it.minWidthDp <= widthDp }.maxByOrNull { it.minWidthDp }

    /** The slots of [node] the answering row renders, or null for the base (every slot). */
    public fun slotSelection(node: NodeId, widthDp: Int): Set<SlotName>? =
        rows.filter { it.minWidthDp <= widthDp && node in it.slotSelections }
            .maxByOrNull { it.minWidthDp }?.slotSelections?.get(node)

    /** The override answering [widthDp] for [key] of [node], or null for the base value. */
    public fun propertyOverride(node: NodeId, key: PropertyKey, widthDp: Int): PropertyValue? =
        rows.filter { it.minWidthDp <= widthDp && it.propertyOverrides[node]?.containsKey(key) == true }
            .maxByOrNull { it.minWidthDp }?.propertyOverrides?.get(node)?.get(key)
}

/** One width row: which slots render, and which properties they override, from its minimum width up. */
@Serializable
public data class BreakpointRow(
    /** The named width class this row belongs to; supplies the default [minWidthDp]. */
    public val breakpointClass: BreakpointClass,
    /** From this width (dp) up, this row answers. */
    public val minWidthDp: Int = breakpointClass.defaultMinWidthDp,
    /** Which slots of each node render at this width; nodes absent here render all slots. */
    public val slotSelections: Map<NodeId, Set<SlotName>> = emptyMap(),
    /** Per-node property values at this width.see [BreakpointSet.propertyOverride]. */
    public val propertyOverrides: Map<NodeId, Map<PropertyKey, PropertyValue>> = emptyMap(),
)
