package dev.rotalex.lutter.editing.command

import dev.rotalex.lutter.editing.patch.Patch
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.diagnostic.DiagnosticCode
import dev.rotalex.lutter.model.diagnostic.DiagnosticLocation
import dev.rotalex.lutter.model.diagnostic.Severity

/**
 * What planning a command produced: a patch, or the reasons it could not.
 *
 * writes `dispatch(command: Command): CommandResult // Ok(patch) | Rejected(reasons:
 * List<Diagnostic>)`. This is that signature exactly, which is not something this module could
 * have written a week ago: `Diagnostic` lived in `:core:analysis` and `ModuleGraphRules`
 * gives `:core:editing` only `:core:model` and `:core:schema`. D29 moves the type down to
 * `:core:model` and the signature stops being a wish.
 *
 * ### Why exactly two arms
 *
 * states a rule that only has two cases: *"Failed commands (rejected) never enter
 * history."* A third arm would be a way to have failed without saying so.
 *
 * ### A refusal is a [Diagnostic], and it is not a finding
 *
 * Same type, same fields, same severity — and a different vocabulary. A code says the
 * document is wrong (`struct.orphan`, `prop.type_mismatch`); an `edit.` code says **this one
 * edit may not be made** against a document that may be perfectly fine. That is the whole
 * reason the codes are [EditCodes] and not a second slice of `DiagnosticCodes`: a caller
 * rendering a list of findings must be able to tell "your document is broken" from "that drop
 * was not allowed" without parsing a message, and the prefix does it.
 *
 * Every refusal here is [Severity.Error], and that is not a default — it is the only answer.
 * A command either describes an edit that may be made or one that may not, and there is no
 * severity in between; a *warning* refusal would be a refusal the caller was invited to
 * ignore, and has no place to put an ignored one.
 */
public sealed interface CommandResult {
    /**
     * The command is legal and this is how to do it.
     *
     * The patch is planned, not applied: it names positions in the document as it is *now*,
     * and applying it is [dev.rotalex.lutter.editing.patch.PatchApplier]'s single job.
     *
     * [patch] may hold no ops. own note that an empty patch is legal is what makes
     * this true, and `Command.ApplyPatch(Patch(emptyList))` is the ordinary case.
     */
    public data class Ok(
        public val patch: Patch,
    ) : CommandResult

    /**
     * The command is not legal against this document and this schema, and nothing was
     * produced.
     *
     * **Empty is refused at construction.** A rejection with no reasons reports a failure
     * without saying what failed, and the editor's job — show the user why the drop did not
     * happen — is not answerable from one.
     */
    public data class Rejected(
        public val reasons: List<Diagnostic>,
    ) : CommandResult {
        init {
            require(reasons.isNotEmpty()) { "CommandResult.Rejected carries no reason" }
        }
    }
}

/**
 * Every code a refusal may carry, and the whole of it.
 *
 * A closed catalog, for the reason a `DiagnosticCode` is a value class rather than a string:
 * a caller switches on these, so adding one is an API event rather than a refactor, and that
 * is exactly when it should happen.
 *
 * The prefix is `edit.` and it is the load-bearing part. codes say a document is
 * wrong; these say one edit is not available. Nothing in this module can be mistaken at a
 * glance in a log for the output of an analysis pass, which is the whole difference between
 * "fix your document" and "that drop target was not offered".
 *
 * A refusal's [DiagnosticLocation] carries the node the refusal is *about*, which is not always
 * the node the command named: a drop into an undeclared slot is about the parent, and a move
 * into the moved node's own subtree is about the node being moved. validation row
 * wants a `nodeId` for an inline marker, and a marker on the wrong node is worse than none.
 */
public object EditCodes {
    /** A `NodeId` no row of the table holds. existence rule, asked at plan time. */
    public val UnknownNode: DiagnosticCode = DiagnosticCode("edit.unknown_node")

    /**
     * A component type the schema does not register, in a place where its slots had to be
     * read.
     *
     * **Only where the spec is needed.** A node whose type is unknown is preserved and
     * reported as `component.unknown`, which is D4's rule for a node nothing can resolve.
     * A *parent* into which children are being placed is the exception: without the spec
     * there is no way to know whether the slot exists, and planning an edit that cannot be
     * certified is the thing exists to prevent.
     */
    public val UnknownComponent: DiagnosticCode = DiagnosticCode("edit.unknown_component")

    /** A slot the parent component does not declare. */
    public val UndeclaredSlot: DiagnosticCode = DiagnosticCode("edit.slot_undeclared")

    /** A slot that already holds as many children as its `Cardinality` allows. */
    public val SlotCardinality: DiagnosticCode = DiagnosticCode("edit.slot_cardinality")

    /** A slot whose `ChildFilter` does not admit the child's component type. */
    public val SlotChildNotAllowed: DiagnosticCode = DiagnosticCode("edit.slot_child_not_allowed")

    /** An index outside `0..size` of the slot it addresses. */
    public val IndexOutOfRange: DiagnosticCode = DiagnosticCode("edit.index_out_of_range")

    /** An id the document already holds. assigns one id per node, once. */
    public val DuplicateId: DiagnosticCode = DiagnosticCode("edit.duplicate_id")

    /** A node no parent lists — a page or component root, which has no position to lose. */
    public val NoParent: DiagnosticCode = DiagnosticCode("edit.no_parent")

    /** An edit that would make a node its own ancestor. acyclicity rule. */
    public val Cycle: DiagnosticCode = DiagnosticCode("edit.cycle")

    /** Two parents, or two slots, claiming the same child. A document has to report. */
    public val MultipleParents: DiagnosticCode = DiagnosticCode("edit.multiple_parents")

    /** Nothing to place: the subtree is empty. */
    public val EmptySubtree: DiagnosticCode = DiagnosticCode("edit.empty_subtree")

    /** An unwrap of a node that has no children, which would change nothing. */
    public val NothingToUnwrap: DiagnosticCode = DiagnosticCode("edit.nothing_to_unwrap")

    /**
     * A page whose `root` is not the first row of the subtree being added.
     *
     * makes `Page.root` the node a screen's tree starts at, so a page naming anything else
     * describes a tree that is not the one being added. There is no spec question here and no
     * analysis answer either: nothing in would notice until a walk of the page reached a
     * node the author never put there.
     */
    public val RootMismatch: DiagnosticCode = DiagnosticCode("edit.root_mismatch")

    /**
     * An `ExtractComponent` whose [Command.ExtractComponent.name] is not already a Kotlin
     * identifier. The name is the declaration's id and the generated composable's name — see
     * the command's KDoc for why one string does both jobs — so a name the compiler could not
     * accept is a declaration the codegen could not emit.
     */
    public val ComponentName: DiagnosticCode = DiagnosticCode("edit.component_name")

    /**
     * An `ExtractComponent` whose name the document's components already hold. The declaration
     * map is keyed by the id the name derives to, so a second declaration with the same name
     * would be a second component the instances of the first could not be told apart from.
     */
    public val ComponentExists: DiagnosticCode = DiagnosticCode("edit.component_exists")

    /**
     * An `ExtractComponent` whose subtree reads an iteration item bound outside it. A component
     * body reads its params, its slots and the document's app state, and an item variable
     * survives none of those — promoting it to a param needs the item's type, which
     * keeps in analysis. The planner refuses rather than guess.
     */
    public val DanglingItem: DiagnosticCode = DiagnosticCode("edit.dangling_item")

    /**
     * An `ExtractComponent` planned against a node inside a component's body. The outer body's
     * `RefTarget.Param` reads would dangle differently than an item would, and the extraction
     * surface for now is page-owned subtrees — one scope per work unit, not a rule forever.
     */
    public val InComponentBody: DiagnosticCode = DiagnosticCode("edit.in_component_body")

    /**
     * A step whose action the schema does not declare.
     *
     * Not pass 6's `action.unknown`: that one says the *document* names an action nothing
     * implements, and this says the *edit* would write one. An editor offering an action it cannot
     * read the spec of is offering a step it cannot argue is valid, so the insert is refused before
     * it lands and the person picks from the registry instead.
     */
    public val UnknownAction: DiagnosticCode = DiagnosticCode("edit.action_unknown")

    /** A step edit on an event the node has no handler for. */
    public val UnknownHandler: DiagnosticCode = DiagnosticCode("edit.no_handler")

    /**
     * A step address that names nothing.
     *
     * The address is `ActionPass`'s own path spelling — `step0.then.step1` — so a refusal here is
     * about the path the caller built rather than about the document: the graph and the planner
     * share this arithmetic, and a miss means one of them counted differently.
     */
    public val StepPath: DiagnosticCode = DiagnosticCode("edit.step_path")

    /** A wrap into a branch the wrapper's action does not declare. */
    public val UndeclaredBranch: DiagnosticCode = DiagnosticCode("edit.branch_undeclared")

    /** Adding a branch the step already holds; adding over it would empty an arm silently. */
    public val BranchExists: DiagnosticCode = DiagnosticCode("edit.branch_exists")

    /** A host function's name is not a Kotlin identifier, and the name is emitted as one. */
    public val FunctionName: DiagnosticCode = DiagnosticCode("edit.function_name")

    /** Removing a host function the document does not declare. */
    public val UnknownFunction: DiagnosticCode = DiagnosticCode("edit.function_unknown")

    /**
     * An argument the step's action does not declare.
     *
     * Distinct from pass 6's `action.arg_invalid`, which judges a value that is there: this is
     * about a *key* that could never be right, so no analysis of the value would help. The
     * argument editor builds its fields from the spec and cannot produce it by hand; a plugin
     * action removed from the registry while a document kept its steps is the way in.
     */
    public val UnknownArgument: DiagnosticCode = DiagnosticCode("edit.arg_unknown")

    /**
     * A page id the document does not hold.
     *
     * `AddPage` had no need of it — a page that is being added is not there yet by definition —
     * and a page-scoped edit has no other honest answer: a `PutState` against a missing page
     * would have to invent one, and the declaration would land somewhere the author never saw.
     */
    public val UnknownPage: DiagnosticCode = DiagnosticCode("edit.unknown_page")

    /**
     * A state declaration the page's list does not hold.
     *
     * Distinct from [UnknownPage] because the two name different facts and a caller reads the
     * message to learn which: the page exists and the declaration does not, or neither does.
     */
    public val UnknownState: DiagnosticCode = DiagnosticCode("edit.state_unknown")

    /**
     * A state declaration whose name is not a Kotlin identifier, or that a sibling already uses.
     *
     * emits `name` unchanged as the generated property's identifier, so a name that is not
     * an identifier cannot be generated and two siblings with one name cannot both be — and no
     * analysis can make either meaningful, which is the test for a planner refusal rather than
     * a document finding.
     */
    public val StateName: DiagnosticCode = DiagnosticCode("edit.state_name")

    /**
     * An `ExtractComponent` whose body names a `core.SlotOutlet` with a computed string. The
     * declaration's slots are the body's outlets, and a name the renderer computes at render
     * time is a name the declaration cannot carry statically.
     */
    public val OutletName: DiagnosticCode = DiagnosticCode("edit.outlet_name")

    /**
     * Removing a component declaration the document does not hold.
     *
     * Distinct from [ComponentExists], which refuses the second declaration under one name:
     * this is the declaration that was never there, and reporting its removal as applied
     * would teach a caller the document changed when nothing did.
     */
    public val ComponentUnknown: DiagnosticCode = DiagnosticCode("edit.component_unknown")

    /**
     * Removing a component declaration while instances of it stand in the document.
     *
     * The instances name a `doc.<id>` type nothing would synthesize a spec for once the
     * declaration is gone, and no command here retypes or deletes them as part of the same
     * edit — so the refusal names the instance count and the instances go first, each by
     * their own command and their own undo step.
     */
    public val ComponentInUse: DiagnosticCode = DiagnosticCode("edit.component_in_use")

    /**
     * A component declaration whose shape the body or the instances cannot carry.
     *
     * The declaration-level facts no other code names: the id and the emitted name
     * disagreeing, a body root a page or another declaration already owns, a repeated slot
     * name, or a body outlet drawing a slot the declaration never declared.
     */
    public val ComponentDeclShape: DiagnosticCode = DiagnosticCode("edit.component_decl")

    /**
     * A param edit the body reads or an instance binds forbids.
     *
     * Removing or retyping a param an instance supplies, removing one the body still
     * reads, reading a param the declaration does not hold, repeating a param name, or
     * making a param required over an instance that omits it. Each refusal names the param:
     * the fix is always at that one declaration edit, never a silent migration.
     */
    public val ComponentParam: DiagnosticCode = DiagnosticCode("edit.component_param")
}
