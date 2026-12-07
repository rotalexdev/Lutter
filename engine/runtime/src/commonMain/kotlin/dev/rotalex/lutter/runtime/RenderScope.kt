package dev.rotalex.lutter.runtime

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.model.doc.BreakpointRow
import dev.rotalex.lutter.model.doc.TokenName
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.component.IterationSpec
import dev.rotalex.lutter.schema.component.PropertySpec

/**
 * Typed reads over one resolved node. Defaults are already applied upstream.
 *
 * Absent reads as null, which suits optional handles; required ones are proven
 * present by analysis. A computed property runs §15.3's evaluator; the reader stays
 * non-composable, because a snapshot read subscribes the composition it happens in
 * whichever function makes it.
 *
 * The `?` is load-bearing: a non-null return type makes the absent read throw at the call site
 * for every spec whose `T` is non-nullable, and every applier here already reads it as optional.
 */
public interface PropertyReader {
    public operator fun <T> get(spec: PropertySpec<T>): T?
}

/**
 * The theme as renderers see it: token names in, compose values out.
 *
 * The skeleton answers the ambient style; real token lookup lands with ThemeHost.
 */
public interface ThemeHandle {
    @Composable
    public fun textStyle(name: TokenName): TextStyle
}

/**
 * The layout scope a renderer opened: the receiver a gated modifier applies against.
 *
 * Each arm carries its receiver because the implicit one does not reach a modifier applier —
 * a nested function body has no access to the `RowScope` the caller's lambda introduced. An
 * applier casts to the arm it needs and reads the receiver there.
 */
public sealed interface ScopeHandle {
    /** Inside a Column's content lambda. */
    public class Column(public val scope: ColumnScope) : ScopeHandle

    /** Inside a Row's content lambda. */
    public class Row(public val scope: RowScope) : ScopeHandle

    /** Inside a Box's content lambda. */
    public class Box(public val scope: BoxScope) : ScopeHandle

    /** Inside a BoxWithConstraints's content lambda: the box scope plus the constraint members. */
    public class BoxWithConstraints(public val scope: BoxWithConstraintsScope) : ScopeHandle
}

/**
 * What a renderer receives: reads, modifiers, slots and the environment.
 *
 * Renderers never touch [UiRuntime] directly; everything they need is here.
 */
public interface RenderScope {
    /** The host side: navigation, state, diagnostics and editor hooks. */
    public val environment: RuntimeEnvironment

    /** Token reads for the current theme. */
    public val theme: ThemeHandle

    /**
     * The layout scope the nearest slot opened, or null outside one.
     *
     * The handle exists for the same reason [ScopeHandle] carries its receiver: a nested
     * function body has no access to the `RowScope` the caller's lambda introduced, and a
     * modifier applier is not the only nested body that needs the receiver — a renderer whose
     * callee is a scope extension (`NavigationBarItem` is a `RowScope` member) reads the
     * receiver here and calls `with` against it, the same path the align projections take.
     * Renderers that need no receiver ignore it.
     */
    public val handle: ScopeHandle?

    /**
     * The breakpoint row answering the width this subtree receives, or null when the
     * document declares none (or the width is below its first row).
     */
    public val breakpointRow: BreakpointRow?
        get() = null

    /** Typed reads over [node]'s effective properties. */
    public fun props(node: ResolvedNode): PropertyReader

    /** [node]'s modifiers folded in order through the registered appliers. */
    public fun modifierFor(node: ResolvedNode): Modifier

    /** Renders [slot]'s children, each keyed by its own id. */
    @Composable
    public fun RenderSlot(node: ResolvedNode, slot: SlotName)

    /** Opens [handle] for [content], so scoped modifiers below it resolve. */
    @Composable
    public fun withScope(handle: ScopeHandle, content: @Composable RenderScope.() -> Unit)

    /**
     * Binds an iterating slot's loop variable for [content]: the frame one list element renders in.
     *
     * A lazy children slot repeats per element, so the renderer binds [itemName] — the
     * [IterationSpec.itemName] the slot's spec declared — to that element's value and renders
     * the slot's children under the frame. A read of the variable answers the element; every
     * other read is the screen's own answer, because the frame wraps rather than owning a store,
     * and [ItemScope]'s precedence is the innermost frame the read is inside.
     */
    @Composable
    public fun withItem(itemName: String, item: Value, content: @Composable RenderScope.() -> Unit)

    /**
     * The `doc.*` instance whose declaration body is rendering, or null outside one.
     *
     * §5.5 gives a document component no renderer of its own: an instance draws its declaration's
     * body, and a node in that body that renders a named slot has to reach the instance to learn
     * which children were filled in. That is the whole of what this is for, and it is null for a
     * page's own tree so a slot outlet outside a component body has nothing to draw.
     */
    public val instance: ResolvedNode?

    /**
     * Renders [node] as the instance of the declaration its type names (§5.7).
     *
     * The engine's own path for a node the renderer registry does not carry, so a `doc.*` type
     * needs no renderer and no registry entry. A declaration whose body is missing, or one that
     * instantiates itself, reports through [environment]'s diagnostics and renders nothing.
     */
    @Composable
    public fun RenderInstance(node: ResolvedNode)

    /**
     * Runs the handler [node] declares for [event], with [args] bound as its event arguments.
     *
     * The engine's side of a press. A renderer that binds an event calls this and nothing else,
     * which is what keeps the executor off [RuntimeEnvironment]: that record is the host's to
     * fill — it names the host's navigator, state and diagnostics — and a handler runner is the
     * engine's, so it would invert the dependency to put it there.
     *
     * The key is looked up in [node]'s own events rather than taken from the renderer, so a
     * sequence this node does not declare is a handler that runs nothing rather than a lookup
     * that has to be right at every call site.
     *
     * Not `@Composable`, and that is load-bearing: Material hands `Button`'s press a plain
     * lambda, so a composable dispatch could not be called from the one place a button needs it.
     * The coroutine scope is the screen's, held by the implementation, for the same reason.
     */
    public fun Dispatch(node: ResolvedNode, event: EventKey, args: Map<String, Value> = emptyMap())
}
