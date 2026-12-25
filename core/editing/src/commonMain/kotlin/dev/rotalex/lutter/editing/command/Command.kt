package dev.rotalex.lutter.editing.command

import dev.rotalex.lutter.editing.patch.Patch
import dev.rotalex.lutter.editing.template.NodeTemplate
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.HostFunctionDecl
import dev.rotalex.lutter.model.doc.ModifierEntry
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.BranchName
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.ids.StateId

/**
 * What the user asked for, before the engine has worked out how to do it.
 *
 * declares a closed set and this is that set with the plan's names and the plan's
 * fields, in the plan's order. Fourteen node and record variants: [ExtractComponent] arrived
 * last of those, in wave 2 where own line deferred it, and the story of the four
 * decisions that had to wait for that wave is on the variant's KDoc. [InsertStep], [RemoveStep],
 * [MoveStep], [WrapInBranch] and [SetStepArg] joined in, when the editor grew a surface for
 * handlers: a step is edited through [SetEventHandler]'s op like any other field of a node, so
 * they are commands without being a second mutation path. [PutState] and [RemoveState] followed
 * when the state panel arrived, and they are the first pair whose container is a page's *own*
 * list rather than a map of its own — [PutState]'s KDoc says what that costs.
 *
 * Every one of the twenty-one now plans. [AddPage] did not until D30 added the op that made it
 * expressible, and the refusal that stood in its place carried a code — `edit.unrepresentable`
 * — that no longer exists, because there is nothing left for it to be true of.
 *
 * ### Intent and mechanism are two types on purpose
 *
 * chose *"Command → forward/inverse Patch"* over a snapshot per step precisely because
 * the two ends of that arrow are different kinds of thing. A [Command] says *what* — "this
 * node goes into that slot at that index" — and knows nothing about rows, tables or
 * inverses. A `Patch` says *how*, carries the old value of everything it replaces, and is the
 * only thing [dev.rotalex.lutter.editing.patch.PatchApplier] accepts. Conflating them would
 * put a second way to change a document next to the one writer `PatchApplier`'s KDoc
 * forbids, and property would become a property of two code paths that happened to
 * agree.
 *
 * ### Not serializable, and the asymmetry with `PatchOp` is a decision
 *
 * `PatchOp` is `@Serializable` because rejected "full snapshot per step" is what the
 * patch replaces, and a patch that cannot cross a process boundary cannot be logged, shipped
 * to a collaborating editor or replayed in a test. This interface is not, and does not need
 * to be. own rule is that history is *"editor session state; it is not persisted in
 * the document"* — so a command is the same kind of thing. A wire format for commands is a
 * decision for whoever wants one, and adding `@Serializable` to a closed set of twenty-one is
 * cheaper to do later than to take back.
 *
 * ### What the closed set buys
 *
 * [CommandPlanner]'s dispatch is a `when` over this interface with no `else`, so a twenty-second
 * command does not compile until it has been given a planner — which is a far stronger prompt
 * than a reviewer noticing. It is the same argument [PatchApplier.applyOne] makes for the op
 * set, and the reason both sets are closed is the same one: every addition is paid for twice,
 * once where the thing is produced and once where it is consumed, and an addition only one of
 * them remembered is a silently wrong half.
 *
 * ### The variant that was absent, and what settled it
 *
 * ** `ExtractComponent(root, name)` sat out ** — its own line ends "(wave 2)",
 * and declaring it without a planner would have meant inventing the semantics: which
 * `ComponentDeclId` the declaration gets, how its `params` are derived, what a `Page.root`
 * naming an extracted node does, and whether the body's root keeps its id. Wave 2 settled
 * all four, and the answers live on the variant's KDoc — the id *is* the name, the params
 * start empty and a dangling item read is refused, an unparented or body-owned subtree is
 * refused, and the body's root keeps its id while the instance takes a fresh one. The
 * plan's hint that extraction and the lazy `doc.*` synthesis share an author turned out to
 * be the design: the overlay already builds was what made the instance resolvable the
 * moment the command landed.
 *
 * @see CommandResult for what planning one of these returns.
 * @see CommandPlanner for where legality is decided.
 */
public sealed interface Command {
    /**
     * A subtree placed into a parent's slot at a position.
     *
     * [index] is absolute in the slot as it is when the command runs, and `slots.size` appends.
     * The same convention every `PatchOp` index uses — see [PatchOp]'s "Indices are absolute,
     * never relative" — and for the same reason: the document this was planned against does
     * not exist any more once the patch is applied somewhere else.
     *
     * The ids in [subtree] are the ids the inserted rows carry. They must not already be in
     * the document; assigns an id once and never reuses it, and `NodeTable.with`
     * *replaces* on a collision, so a duplicate id would silently delete a different node
     * rather than fail. The planner refuses one rather than discovering it at apply time.
     */
    public data class InsertNode(
        /** The node whose slot receives the subtree. */
        public val parent: NodeId,
        /** Which named child area of that parent. */
        public val slot: SlotName,
        /** Where in that slot, counting from zero. */
        public val index: Int,
        /** The rows to place, root first. */
        public val subtree: NodeTemplate,
    ) : Command

    /**
     * A subtree lifted out of the document.
     *
     * The whole subtree goes with the root, not just the root: gives every node exactly
     * one parent, so leaving the children behind would make them orphans rather than free
     * them. A node no parent lists — a page or component root — cannot be removed, and the
     * planner refuses it rather than leaving the page pointing at a node that is gone.
     */
    public data class RemoveNode(
        /** The root of the subtree to lift out. */
        public val id: NodeId,
    ) : Command

    /**
     * One node repositioned, within a slot or between two.
     *
     * **[index] is the position in the target slot *after* the node has been vacated from its
     * current one**, because that is how [PatchOp.MoveNode.to] is read and the two must mean
     * the same thing. It only bites when the two placements name the same slot; across
     * different parents the two lists are independent and the number is just an index.
     *
     * The move does not touch the node's row: normalized the document so that position
     * lives in a parent's slot and nowhere else, which is what makes this two record rewrites
     * rather than a tree splice.
     */
    public data class MoveNode(
        /** The node being moved. Its record is unchanged; only its position is. */
        public val id: NodeId,
        /** The node whose slot receives it. */
        public val newParent: NodeId,
        /** Which named child area of that parent. */
        public val slot: SlotName,
        /** Where in that slot, once this node has been taken out of where it is now. */
        public val index: Int,
    ) : Command

    /**
     * The node's subtree copied into place next to itself, under fresh ids.
     *
     * Fresh ids are not a detail of this command; they are what makes it legal. assigns
     * an id once and never reuses it, so a copy that kept them would be a second node with
     * the first one's identity — and `NodeTable.with` would answer that collision by
     * replacing the original. The copy lands immediately after the node it was copied from.
     */
    public data class DuplicateNode(
        /** The root of the subtree to copy. */
        public val id: NodeId,
    ) : Command

    /**
     * A new component placed around a node, which moves into one of its slots.
     *
     * The node keeps its id, its props and its place in the layout; only its parent changes.
     * The wrapper takes the position the node held, so a layout does not jump when a box is
     * dropped around something.
     */
    public data class WrapNode(
        /** The node to move into the wrapper. */
        public val id: NodeId,
        /** The component type to wrap it in. */
        public val wrapper: ComponentType,
        /** Which of the wrapper's slots receives the node. */
        public val slot: SlotName,
    ) : Command

    /**
     * A node removed and its children lifted into its place.
     *
     * The inverse of [WrapNode] for the case where the wrapper adds nothing: the children
     * keep their ids and their order and take the node's position in the parent's slot. The
     * children of a node with several slots arrive in slot-name order, which is a
     * determinism choice and not a claim about what the author meant.
     */
    public data class UnwrapNode(
        /** The node to dissolve. */
        public val id: NodeId,
    ) : Command

    /**
     * One entry of a node's `props` map set, replaced or cleared.
     *
     * [value] is nullable and `null` clears the key, for the reason [PatchOp.SetProp] gives:
     * `Node.props` is a map, so an absent entry and an entry holding null are different facts.
     *
     * **The value is not type-checked here.** That is pass 4 answering
     * `prop.type_mismatch`, and names the two policies a planner consults — a slot's
     * `accepts` and a slot's `cardinality` — and they are both about slots.
     */
    public data class SetProperty(
        /** The node whose properties change. */
        public val node: NodeId,
        /** Which entry. */
        public val key: PropertyKey,
        /** The value to write, or `null` to clear the key. */
        public val value: PropertyValue?,
    ) : Command

    /**
     * A node's whole modifier chain replaced at once.
     *
     * The entire list and not one entry, for the reason [PatchOp.SetModifiers] gives: order is
     * the meaning. No schema check either — a modifier a component does not accept is
     * `modifier.unknown`, which is pass 3's, and does not name it here.
     */
    public data class SetModifiers(
        /** The node whose modifier chain changes. */
        public val node: NodeId,
        /** The chain to write, in application order. */
        public val modifiers: List<ModifierEntry>,
    ) : Command

    /**
     * One modifier's arguments, with the rest of the chain left where it is.
     *
     * The chain is a list and its order is the meaning, so "set one entry" is a read-modify-write
     * of that list rather than a new op: an entry of the same type keeps its position, an absent
     * one is appended, and `null` args remove it. The planner emits the same `SetModifiers` op the
     * whole-chain command does, which is what keeps the patch vocabulary closed while a drag and
     * a resize can each write their own arguments.
     *
     * The alternative — every caller computing the whole list itself — would put the ordering
     * rule in each call site, and the editor has four by the end of.
     */
    public data class SetModifierArgs(
        /** The node whose chain changes. */
        public val node: NodeId,
        /** Which modifier, matched by type. */
        public val type: ModifierType,
        /** The arguments to write, or `null` to remove the entry. */
        public val args: Map<PropertyKey, PropertyValue>?,
    ) : Command

    /**
     * One event handler on a node set or cleared.
     *
     * [actions] is nullable and `null` removes the handler, for the same reason [value] is on
     * [SetProperty]: `Node.events` is a map and an absent entry is not an empty one.
     */
    public data class SetEventHandler(
        /** The node whose handlers change. */
        public val node: NodeId,
        /** Which handler. */
        public val event: EventKey,
        /** The sequence to write, or `null` to remove the handler. */
        public val actions: ActionSequence?,
    ) : Command

    /**
     * A step inserted into one handler, at one insertion point.
     *
     * ### Why a path, and not a step address of its own
     *
     * [into] is the analysis path of the *sequence* the step joins — empty at the handler's top
     * level, and otherwise [ActionPass]'s own spelling: `step0`, `then`, `step1` for a step inside
     * a `then` arm. Using the path the analysis already computes is what lets the graph, the
     * finding highlight and this command agree about where a step is without a mapping table
     * (D43's argument, applied to steps). [index] is the position inside that sequence, so
     * `index == size` appends and there is no separate "add at the end" command.
     *
     * ### Why the whole step, and not just its action
     *
     * A step is an action plus its arguments plus its branches, and the three are written by
     * different surfaces (the graph adds the step, the argument editor fills it, a later insert
     * nests it). Carrying the whole [ActionStep] means the insert can also be the reverse of a
     * remove — an undo re-inserts the same step rather than an empty one — and it keeps this
     * command free of a second "then set the arguments" round trip that would put two entries in
     * the undo stack for one user action (D40's rule about gestures, applied to steps).
     *
     * A handler that did not exist is created by an insert at the top level, which is the
     * ordinary "make this button do something" path: [PatchOp.SetHandler] carries the absent
     * `old`, so undoing it removes the handler again rather than leaving an empty one.
     */
    public data class InsertStep(
        /** The node whose handler gains a step. */
        public val node: NodeId,
        /** Which handler. */
        public val event: EventKey,
        /** The sequence the step joins, as an analysis path; empty for the handler itself. */
        public val into: List<String>,
        /** The position inside [into] the step takes; `size` appends. */
        public val index: Int,
        /** The step to insert, with its arguments and branches. */
        public val step: ActionStep,
    ) : Command

    /**
     * One step removed from a handler, and everything under it.
     *
     * A step owns branches, and a branch is a sequence, so removing a step removes the whole
     * subtree below it — which is why this is one command and not a "clear then remove" pair.
     * Removing the last step leaves an empty sequence rather than an absent handler: "this button
     * runs nothing" and "this button has no handler" are different facts about the node, and
     * clearing the second is [SetEventHandler] with `null`.
     */
    public data class RemoveStep(
        /** The node whose handler loses a step. */
        public val node: NodeId,
        /** Which handler. */
        public val event: EventKey,
        /** The step to remove, as an analysis path such as `step0.then.step1`. */
        public val at: List<String>,
    ) : Command

    /**
     * One step moved to another insertion point, possibly in another branch.
     *
     * [to] is the address the moved step will own *after* the move, so moving the first step of
     * three to the end is `["step2"]`, and moving it into the `then` arm of the step now at index
     * one is `["step0", "then", "step0"]`. Naming a position is what keeps the caller from having
     * to reason about the removal shifting the list; the graph knows every index and does that
     * translation when a drop lands on a slot. The step keeps its arguments and its branches: a
     * move re-parents, it never rewrites.
     *
     * A move into the moved step's own subtree is refused as [EditCodes.Cycle], because inserting
     * a step into a branch it carries is the same unbounded recursion the node planners refuse.
     */
    public data class MoveStep(
        /** The node whose handler is edited. */
        public val node: NodeId,
        /** Which handler. */
        public val event: EventKey,
        /** The step being moved, as an analysis path. */
        public val from: List<String>,
        /** The address the step will own after the move, branch segments included. */
        public val to: List<String>,
    ) : Command

    /**
     * A run of consecutive steps wrapped in a branch of a new step.
     *
     * The run is `[from]` and the [count] steps after it in the same sequence, and the wrapper is
     * one step of [action] whose [branch] holds the run. `flow.if`'s `then` is the ordinary case —
     * "make these two things happen only when …" — but the action and the branch are parameters so
     * a plugin action with its own branch names is wrappable without a second command.
     *
     * [action] must be declared by the schema and must declare [branch]; both are checked here
     * rather than left to pass 6, because a wrapper that names a branch its action does not have
     * is a step analysis would reject immediately, and a command that knowingly plans an invalid
     * document is what exists to prevent.
     */
    public data class WrapInBranch(
        /** The node whose handler is edited. */
        public val node: NodeId,
        /** Which handler. */
        public val event: EventKey,
        /** The first step of the run, as an analysis path. */
        public val from: List<String>,
        /** How many consecutive steps the run holds; at least one. */
        public val count: Int,
        /** The action of the wrapper step. */
        public val action: ActionId,
        /** The branch of that action the run moves into. */
        public val branch: BranchName,
    ) : Command

    /**
     * One new empty branch on the step at [step].
     *
     * The branch is one the step's action declares and the step does not already hold; both are
     * checked here, for the same reason [WrapInBranch] checks its branch. The new branch starts
     * empty: filling it is `InsertStep`'s work, at the address the branch creates.
     */
    public data class AddBranch(
        /** The node whose handler is edited. */
        public val node: NodeId,
        /** Which handler. */
        public val event: EventKey,
        /** The step gaining the branch, as an analysis path. */
        public val step: List<String>,
        /** The branch to add, by the name the action declares it. */
        public val branch: BranchName,
    ) : Command

    /**
     * One argument of one step written, replaced or cleared.
     *
     * ### Why a step's argument is a command of its own
     *
     * A step is a value inside a handler, and the handler is written whole by `SetHandler`; without
     * this command the only way to change one argument would be to rebuild the entire sequence at
     * the call site, which is the ordering rule the four step commands exist to keep in one place.
     * The planner emits the same `SetHandler` op, so undo needs no knowledge of arguments — the
     * entry carries the handler before and after, exactly as an insert does.
     *
     * [value] is the argument as written, and `null` removes it: an optional argument that is
     * absent and one that was cleared are the same document, so "clear" is not a third case.
     * Whether the value fits the action's declared type is pass 6's question, not this command's —
     * what is refused here is a key the action does not declare, because no analysis can make that
     * one meaningful.
     */
    public data class SetStepArg(
        /** The node whose handler is edited. */
        public val node: NodeId,
        /** Which handler. */
        public val event: EventKey,
        /** The step, as an analysis path. */
        public val at: List<String>,
        /** Which argument of that step. */
        public val key: PropertyKey,
        /** The value to write, or `null` to remove the argument. */
        public val value: PropertyValue?,
    ) : Command

    /**
     * One state declaration written into a page's list, or the one it replaces.
     *
     * ### Why a page's list is a `PutRecord` of the page
     *
     * puts state at three scopes and only `appState` is a container of its own; a page's
     * declarations live *inside* the `Page` record, so there is no reference that addresses one
     * — `RecordRef.State` names `appState` and nothing else, and its KDoc says so. Writing the
     * declaration is therefore writing the page, and the op carries both versions of it.
     *
     * **An id the page already holds replaces that entry where it stands**, which is what makes
     * one command cover "add", "change the initial value" and "change the type": the editor
     * holds the declaration it read, copies the field it edited, and writes it back. An id the
     * page does not hold is appended, the way `SetProperty` treats a key the node has not
     * spelled.
     *
     * ### What is refused, and what is left to analysis
     *
     * A page the document does not hold (`edit.unknown_page`), a [StateDecl.name] that is not a
     * Kotlin identifier or that a sibling already uses (`edit.state_name`), and an id that
     * `appState` already holds (`edit.duplicate_id`) — the third because `statesOf` in the
     * analysis pass resolves app state first and page state second, so a page declaration
     * reusing an app id would *shadow* it rather than fail, and a shadowed value is exactly the
     * kind of silent wrong answer a planner exists to refuse.
     *
     * Nothing here judges `initial`'s type or whether a `derived` expression parses: that is
     * pass 6's `state.type_mismatch` and pass 5's expression typing, and a planner that
     * duplicated either would own a second copy of a rule the engine already states.
     */
    public data class PutState(
        /** The page whose list the declaration belongs to. */
        public val page: PageId,
        /** The declaration to write. An id the page holds replaces that entry in place. */
        public val state: StateDecl,
    ) : Command

    /**
     * One state declaration removed from a page's list.
     *
     * A separate command rather than a `PutState` with a null, for the reason
     * [Command.SetProperty]'s KDoc gives about `null` values: "write this declaration" and
     * "there is no declaration here" are two facts, and a command that carried both would make
     * the planner guess which one a caller meant. A `null` declaration is also not a
     * [StateDecl], so the alternative would be a nullable field whose absence means removal —
     * one field with two meanings and no way to tell a mistake from an intention.
     *
     * A declaration the page does not hold is refused (`edit.state_unknown`), because removing
     * one that is not there would either be a no-op reported as success or an index arithmetic
     * accident; a caller that names it is wrong and should hear so.
     */
    public data class RemoveState(
        /** The page whose list the declaration belongs to. */
        public val page: PageId,
        /** The declaration to remove. */
        public val id: StateId,
    ) : Command

    /**
     * One host-function declaration written, or replaced by name.
     *
     * Host functions are keyed by the name calls use, so a write whose name the document
     * already holds replaces that entry where it stands, and the planner refuses only a name
     * that is not a Kotlin identifier — the name is emitted as one.
     */
    public data class PutHostFunction(
        /** The declaration to write. */
        public val function: HostFunctionDecl,
    ) : Command

    /**
     * One host-function declaration removed, by the name calls use.
     *
     * A name the document does not declare is refused, for the same reason removing state
     * the page does not hold is: a no-op reported as success teaches the caller nothing.
     */
    public data class RemoveHostFunction(
        /** The name an action or an expression calls. */
        public val name: String,
    ) : Command

    /**
     * A node's human-facing label changed or cleared.
     *
     * `Node.name` is a nullable label that nothing validates and nothing resolves, so this
     * command can be planned with no schema at all. **It is not a page rename**, which changes
     * generated identifiers and is a `PutRecord` of the page rather than of a node.
     */
    public data class RenameNode(
        /** The node to relabel. */
        public val id: NodeId,
        /** The label to write, or `null` to clear it. */
        public val name: String?,
    ) : Command

/**
     * A screen added to the document, together with the tree it starts at.
     *
     * [page]'s `root` must name the first row of [subtree]. makes that pointer the node
     * a screen's tree starts at, so a page naming anything else describes a tree the author
     * never wrote — and nothing in would notice, because the root would resolve and the
     * walk would start somewhere real. The planner refuses it.
     *
     * This command needed a ninth `PatchOp` to exist at all, and D30 is what added it: the
     * original eight could put rows into a *slot* but not into the *table*, and a page root is
     * exactly the row no slot references. It is worth recording that the planner refused this
     * command as unrepresentable before D30, because that was the honest answer to a
     * that could not be expressed — and worth recording too that it was reported rather than
     * papered over with a `PutRecord` that would have produced a document failing later.
     */
    public data class AddPage(
        /** The screen to add. Its `root` names the first row of [subtree]. */
        public val page: Page,
        /** The rows the screen's tree starts at, root first. */
        public val subtree: NodeTemplate,
    ) : Command

    /**
     * A subtree lifted into a document-declared component, its place taken by an instance.
     *
     * own line — "subtree → ComponentDecl (wave 2)" — deferred this variant to this
     * phase, and its four undecided document-shape questions were settled here rather than in
     * a commit message, because the command is the contract and the planner the mechanism:
     *
     * **The declaration's id is [name].** A `ComponentDecl.name` is "a Kotlin identifier,
     * emitted as the composable's name", and the id is the tail of the `doc.` type its
     * instances carry — one string doing one job twice, and a planner that derived a
     * second name from it would own a rule nobody asked for. A [name] that is not already a
     * Kotlin identifier is refused (`edit.component_name`), and an id the document's
     * components already hold is refused (`edit.component_exists`).
     *
     * **The params are empty.** A component body reads its params with `RefTarget.Param`
     *, so a subtree that reads an iteration item bound outside itself would dangle the
     * moment it became a body — and promoting the item to a param needs the item's type,
     * which is knowledge and module boundary keeps out of `:core:editing`. The
     * planner refuses (`edit.dangling_item`) rather than guess a type it cannot know. App
     * state is document-level and survives; a `RefTarget.Param` read cannot appear, because
     * the next rule keeps page-owned subtrees the only extraction surface.
     *
     * **Extraction from inside a component body is refused** (`edit.in_component_body`): the
     * outer body's param reads would dangle differently, and its slots raise the same overlay
     * questions from the other side. One scope per work unit.
     *
     * **The body's root keeps its id.** The rows stay in the document's table — a
     * `ComponentDecl.root` points into `nodes` exactly as `Page.root` does — and the fresh id
     * the generator mints belongs to the instance row that takes the subtree's place. The
     * declaration's slots are the `core.SlotOutlet` nodes the body already carries, named by
     * their `slot` property in first-occurrence order; an outlet whose name is not a constant
     * string cannot be carried statically and is refused (`edit.outlet_name`).
     */
    public data class ExtractComponent(
        /** The root of the subtree to lift into the component's body. */
        public val root: NodeId,
        /** The declaration's name, its id, and the `doc.` type tail — one string. */
        public val name: String,
    ) : Command

    /**
     * One component declaration written, or replaced by id.
     *
     * The validated record command for components: unlike [ApplyPatch], which replays patch
     * ops unchecked, the planner answers the schema questions a declaration must satisfy
     * before anything is written — the name is a Kotlin identifier and agrees with the id,
     * the body root exists and is not already owned by a page or another declaration, param
     * and slot names do not repeat, the body's slot outlets are declared, and no param the
     * body reads or an instance binds is removed, retyped or newly required over an instance
     * that omits it. A declaration failing any of those is refused by name with zero writes.
     *
     * **The shape is the record-command pattern, and components are its first arm.** A
     * whole declaration goes in as one `PutRecord` — replaced where its id stands, appended
     * where it does not — so a theme, resource or page record can follow the same shape
     * later (one command, one op, the planner owning the refusals) without inventing a
     * second mechanism. Only the component arm exists today; the others remain reachable
     * only through [ApplyPatch], and that boundary is deliberate rather than an oversight.
     *
     * **What is not checked here** is analysis's territory, exactly as [PutState] leaves
     * `initial` vs `type` to the passes: whether a param's `TypeRef` names a type the
     * document declares, or whether the body subtree analyzes clean, are pass questions a
     * planner answering would duplicate. The planner guards the declaration's own shape
     * and its references into the document (`root`, instances, body reads); the passes
     * guard the rest, and a document they refuse is reported, not silently rewritten.
     */
    public data class PutComponent(
        /** The declaration to write. */
        public val declaration: ComponentDecl,
    ) : Command

    /**
     * One component declaration removed, by the id its instances name.
     *
     * Refused while an instance of `doc.<id>` stands in the document (`edit.component_in_use`):
     * removing the declaration under a live instance would leave a type nothing synthesizes
     * a spec for, and no command in this set can retype or delete those instances as part
     * of the same edit — so the refusal names the instance count and the editor deletes or
     * unwraps them first. A declaration no document holds is refused
     * (`edit.component_unknown`) rather than reported as a successful no-op. The body rows
     * stay in the node table unreferenced, exactly as an extraction leaves them reachable
     * for undo: undoing this removal restores the record alone.
     */
    public data class RemoveComponent(
        /** The declaration to remove. */
        public val id: ComponentDeclId,
    ) : Command

    /**
     * A patch replayed as if a command had produced it.
     *
     * The one variant that plans to itself. It exists so that a patch arriving from somewhere
     * the engine does not model — a diff of two documents, a migration, a collaborator's
     * queue — can enter the same history and the same undo stack as a local edit instead of
     * needing a parallel mechanism for "an edit that did not come from here".
     *
     * It is the one path into a document that is **not** schema-checked, and that is
     * deliberate rather than an oversight: the ops were built against a document this planner
     * has not been shown, and the legality of a patch against a document is
     * `PatchApplier`'s question — it compares what each op claims against what the document
     * holds and refuses the patch that does not fit.
     */
    public data class ApplyPatch(
        /** The patch to apply as one entry. */
        public val patch: Patch,
    ) : Command
}
