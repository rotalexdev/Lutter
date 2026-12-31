package dev.rotalex.lutter.editor

import dev.rotalex.lutter.editing.DocumentController
import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.command.EditCodes
import dev.rotalex.lutter.editing.patch.Patch
import dev.rotalex.lutter.editing.patch.PatchOp
import dev.rotalex.lutter.editing.policy.DropTarget
import dev.rotalex.lutter.editing.policy.DropTargets
import dev.rotalex.lutter.editing.template.IdRemapper
import dev.rotalex.lutter.editing.template.NodeTemplate
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.diagnostic.DiagnosticCode
import dev.rotalex.lutter.model.diagnostic.DiagnosticLocation
import dev.rotalex.lutter.model.diagnostic.Severity
import dev.rotalex.lutter.model.doc.HostFunctionDecl
import dev.rotalex.lutter.model.doc.ModifierEntry
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.IdGenerator
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.ids.SequentialIdGenerator
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.index.DocumentIndex
import dev.rotalex.lutter.model.index.NodeOwner
import dev.rotalex.lutter.model.index.ParentRef
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.SchemaView
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.Category
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.overlay.SchemaOverlay
import dev.rotalex.lutter.schema.overlay.documentDeclIdOf
import dev.rotalex.lutter.schema.types.TypeSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What a property write did.
 *
 * Distinct from [CommandResult] on purpose: a commit can fail *before* a command exists (the
 * text is not an expression), and a sealed set that only the field produces is how the UI
 * knows where to show the failure — beside the field — rather than in the document's
 * diagnostics.
 */
public sealed interface PropertyWrite {
    /** The value was accepted and the patch applied. */
    public data class Applied(
        public val patch: Patch,
    ) : PropertyWrite

    /** The planner refused the command; [reasons] are the engine's own diagnostics. */
    public data class Refused(
        public val reasons: List<Diagnostic>,
    ) : PropertyWrite

    /** The text is not an expression; nothing was edited. */
    public data class Unparseable(
        public val message: String,
    ) : PropertyWrite
}

/**
 * The editor's session: a controller, a selection, and the three questions a UI asks of them.
 *
 * ### Why this class exists at all
 *
 * `:core:editing` answers "what does this command do"; it deliberately does not answer "what
 * is the palette" or "which properties does the thing I selected have". Those are editor
 * questions — tabulates them as *editor needs → engine API* and gives each one an engine
 * call, not an engine type — and this class is the one place they are answered, so the hosts
 * (`apps/desktop/`, `apps/android/`) hold no logic that could disagree with each other.
 *
 * ### The selection is the session's only state
 *
 * It lives here and not in a `DocumentController`, because a controller's state is the
 * document: which node a person clicked is not a fact about the document, it must not enter
 * history, and it must not survive a command that removes the node. [dispatch] is therefore
 * the one method that both edits and reconciles the selection — a UI that had to remember to
 * re-check after every command would luttert once, and the failure is an inspector showing a
 * node that is gone.
 *
 * **History is not persisted**: a session is reopened with an empty undo stack, which
 * is why [open] builds a fresh controller rather than accepting one whose history it cannot
 * inspect.
 */
public class EditorSession(
    /** The single mutation gateway. Every edit goes through [dispatch]. */
    public val controller: DocumentController<ActionSpec, FunctionSpec, TypeSpec>,
    /** What the palette and the inspector read. */
    public val schema: SchemaView<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec>,
    /**
     * Where a freshly inserted node's id comes from.
     *
     * The default is a fresh sequence, and that is safe rather than merely convenient:
     * [IdRemapper] excludes every id the document holds at the moment it is asked, and the
     * document grows after each insert. Sharing one generator with the controller (which
     * [open] does) is the stronger contract and the one determinism claim prefers.
     */
    private val ids: IdGenerator = SequentialIdGenerator(),
) {
    private val selectionFlow: MutableStateFlow<EditorSelection> = MutableStateFlow(EditorSelection.None)

    /** What the canvas and the inspector are pointing at. */
    public val selection: StateFlow<EditorSelection> = selectionFlow.asStateFlow()

    /** The document as the controller currently holds it, never a copy this class maintains. */
    public val document: UiDocument get() = controller.state.value.document

    private val activePageFlow: MutableStateFlow<PageId?> =
        MutableStateFlow(resolveActivePage(controller.state.value.document, null))

    /**
     * The page being edited, as session state distinct from [selection]: a node selection
     * never loses it, a page chip sets it, and it writes nothing — no dispatch, no undo entry,
     * no document change. Null only when the document holds no page at all.
     */
    public val activePage: StateFlow<PageId?> = activePageFlow.asStateFlow()

    /** The active page, resolved against the current document; null when it holds no page. */
    public fun activePageId(): PageId? {
        val resolved: PageId? = resolveActivePage(document, activePageFlow.value)
        if (resolved != activePageFlow.value) activePageFlow.value = resolved
        return resolved
    }

    /**
     * The page [candidate] names in [document]: itself when the document holds it, else the
     * start page, else the first page in the document's own order, else null. A stale id is a
     * fallback, never a crash and never a blank canvas pretending to be a page.
     */
    public fun resolveActivePage(
        document: UiDocument,
        candidate: PageId? = activePageFlow.value,
    ): PageId? =
        when {
            candidate != null && candidate in document.pages -> candidate
            document.app.startPage in document.pages -> document.app.startPage
            else -> document.pages.keys.firstOrNull()
        }

    /** Activates [page] when the document holds it; a page the document lacks is ignored. */
    public fun activatePage(page: PageId) {
        if (page in document.pages) activePageFlow.value = page
    }

    /** Selects [value], which is a plain assignment: a selection cannot be illegal. */
    public fun select(value: EditorSelection) {
        selectionFlow.value = value
        reconcile()
    }

    /**
     * Selects [ids] as one set, normalised to the smallest representation that says the same
     * thing: none, one, or several. Ids this document does not contain are dropped here rather
     * than trusted, so a marquee over a stale frame cannot select a ghost.
     */
    public fun selectNodes(ids: Set<NodeId>) {
        val present: List<NodeId> = ids.filter { it in document.nodes }
        selectionFlow.value =
            when (present.size) {
                0 -> EditorSelection.None
                1 -> EditorSelection.Node(present.first())
                else -> EditorSelection.Nodes(present.toSet(), present.first())
            }
        reconcile()
    }

    // --- Lock and hide: editor-session state, deliberately not document state. ---
    //
    // These sets live only in this session: they are never serialized into the document, never
    // reach codegen, and a fresh session over the same document starts with both empty. They
    // survive selection changes and undo/redo of document edits within the session. A locked
    // node (or a node under a locked ancestor) cannot be dragged, resized or deleted from the
    // canvas or the tree; a hidden node is not rendered and not hit-testable on the canvas but
    // stays visible and selectable in the layers tree and generates identically.

    private val lockedFlow: MutableStateFlow<Set<NodeId>> = MutableStateFlow(emptySet())

    /** Nodes locked against drag, resize and deletion for this session only. */
    public val lockedNodes: StateFlow<Set<NodeId>> = lockedFlow.asStateFlow()

    private val hiddenFlow: MutableStateFlow<Set<NodeId>> = MutableStateFlow(emptySet())

    /** Nodes hidden from the canvas render for this session only; still in the tree. */
    public val hiddenNodes: StateFlow<Set<NodeId>> = hiddenFlow.asStateFlow()

    /** Locks or unlocks [node] for this session. */
    public fun setLocked(
        node: NodeId,
        locked: Boolean,
    ) {
        lockedFlow.value = if (locked) lockedFlow.value + node else lockedFlow.value - node
    }

    /** Hides or shows [node] on the canvas for this session. */
    public fun setHidden(
        node: NodeId,
        hidden: Boolean,
    ) {
        hiddenFlow.value = if (hidden) hiddenFlow.value + node else hiddenFlow.value - node
    }

    /**
     * Whether [node] or any ancestor of it is locked, so a locked container protects its whole
     * subtree from drag, resize and deletion.
     */
    internal fun isLockedNode(node: NodeId): Boolean {
        if (lockedFlow.value.isEmpty()) return false
        val index = DocumentIndex(document)
        var current: NodeId? = node
        while (current != null) {
            if (current in lockedFlow.value) return true
            current = index.parentOf(current)?.parentId
        }
        return false
    }

    /**
     * The component palette, from [schema]'s own metadata (see [Palette.of]) — plus the
     * document's own components, each appended at the end of its category section.
     *
     * The document entries come from the same `Palette.of` asked of the overlay view, so a
     * `doc.*` entry is placeable exactly when a static one with its spec would be (a
     * required prop no template value can fill keeps it out). They are merged in here
     * rather than by asking `Palette.of` of the overlay outright, because the overlay's
     * registry is key-sorted and would interleave document components among the static
     * ones; appending keeps the static palette's order byte-identical and puts the
     * author's own components last in their section, where a scan for them ends.
     */
    public fun palette(): List<PaletteSection> {
        val resources = document.resources.values.toList()
        val base: List<PaletteSection> = Palette.of(schema, resources, document.enums)
        if (document.components.isEmpty()) return base
        val own: List<PaletteEntry> =
            Palette
                .of(SchemaOverlay(schema, document), resources, document.enums)
                .flatMap { it.entries }
                .filter { documentDeclIdOf(it.type.value) != null }
        if (own.isEmpty()) return base
        val byCategory: MutableMap<Category, MutableList<PaletteEntry>> =
            base.associateTo(mutableMapOf()) { it.category to it.entries.toMutableList() }
        for (entry in own) {
            byCategory.getOrPut(entry.category) { mutableListOf() } += entry
        }
        return Category.entries.mapNotNull { category ->
            byCategory[category]?.let { PaletteSection(category, it) }
        }
    }

    /** The overlay view, or [schema] itself when the document declares no components. */
    private fun schemaWithComponents(): SchemaView<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> =
        if (document.components.isEmpty()) {
            schema
        } else {
            SchemaOverlay(schema, document)
        }

    /**
     * The inspector's rows for the selected node, or null when nothing is selected or the
     * selection names a node this document does not contain.
     */
    public fun inspector(): InspectorModel? {
        val id: NodeId =
            when (val current = selectionFlow.value) {
                is EditorSelection.Node -> current.id
                is EditorSelection.Nodes -> current.primary
                else -> return null
            }
        return Inspector.of(document, schemaWithComponents(), id)
    }

    /**
     * Every place a [type] may be inserted **right now**, straight from
     * [DropTargets.forNode] — the same check the planner will run, asked once.
     *
     * The list is a snapshot, not a reservation: the caller renders it, and a later edit can
     * invalidate it. accepts that because the planner is still the backstop.
     */
    public fun dropTargets(type: ComponentType): List<DropTarget> = DropTargets.forNode(document, schema, type)

    /**
     * [type]'s palette template placed at [into], selected once it lands.
     *
     * The subtree is [paletteSubtree]'s: the component plus the placeholder without which it draws
     * nothing, derived from the schema. Properties are still `analysis`'s to default and a required
     * property is still `analysis`'s to complain about — what the template adds is *structure*, the
     * child a button needs to say anything, and the one string a text needs to be a text.
     *
     * It used to insert one bare node, and on a phone that read as a broken app: seven taps, seven
     * empty buttons, no words. The doc-comment that defended it was right about values and wrong
     * about children.
     */
    public fun insert(
        type: ComponentType,
        into: DropTarget,
    ): CommandResult {
        val remapper = IdRemapper(document, ids)
        val fresh: NodeId = remapper.fresh()
        val subtree: NodeTemplate =
            paletteSubtree(
                schemaWithComponents(),
                type,
                fresh,
                remapper::fresh,
                document.resources.values.toList(),
                document.enums,
            )
        val result =
            dispatch(
                Command.InsertNode(
                    parent = into.parent,
                    slot = into.slot,
                    index = into.index,
                    subtree = subtree,
                ),
            )
        if (result is CommandResult.Ok) selectionFlow.value = EditorSelection.Node(fresh)
        return result
    }

    /**
     * A copy of [node]'s subtree, selected once it lands.
     *
     * The copy's id is the planner's to mint, so it is read back off the patch rather than
     * predicted: the patch is the record of what actually happened, and a second guess at the
     * id would be a second answer to the same question.
     */
    public fun duplicate(node: NodeId): CommandResult {
        val result = dispatch(Command.DuplicateNode(node))
        if (result is CommandResult.Ok) {
            val copy =
                result.patch.ops
                    .filterIsInstance<PatchOp.InsertNodes>()
                    .firstOrNull()
                    ?.nodes
                    ?.firstOrNull()
                    ?.id
            if (copy != null) selectionFlow.value = EditorSelection.Node(copy)
        }
        return result
    }

    // Structural operations. Each is one command through [dispatch] — one undo step — and
    // the selection is read off the patch, exactly as [duplicate] does, because the planner
    // mints the wrapper and instance ids and a guess here would be a second answer.

    /** [node] wrapped in a new [wrapper] row holding it in [slot], the wrapper selected afterwards. */
    public fun wrap(
        node: NodeId,
        wrapper: ComponentType,
        slot: SlotName,
    ): CommandResult {
        val result = dispatch(Command.WrapNode(node, wrapper, slot))
        if (result is CommandResult.Ok) {
            val created =
                result.patch.ops
                    .filterIsInstance<PatchOp.InsertNodes>()
                    .firstOrNull()
                    ?.nodes
                    ?.firstOrNull()
                    ?.id
            if (created != null) selectionFlow.value = EditorSelection.Node(created)
        }
        return result
    }

    /**
     * [node]'s children lifted into its place, the first of them selected afterwards.
     *
     * The first child is taken in slot-name order — the planner's own lifting order — so the
     * selection lands where the children land, not where an unordered map happened to list
     * them.
     */
    public fun unwrap(node: NodeId): CommandResult {
        val firstChild =
            document.nodes[node]
                ?.slots
                ?.entries
                ?.sortedBy { it.key.value }
                ?.firstOrNull { it.value.isNotEmpty() }
                ?.value
                ?.firstOrNull()
        val result = dispatch(Command.UnwrapNode(node))
        if (result is CommandResult.Ok && firstChild != null && firstChild in document.nodes) {
            selectionFlow.value = EditorSelection.Node(firstChild)
        }
        return result
    }

    /**
     * [node]'s label set to [name], or cleared when [name] is null.
     *
     * Writing the label the node already holds dispatches nothing: a no-op that entered
     * history would spend an undo step on an edit nobody made.
     */
    public fun renameNode(
        node: NodeId,
        name: String?,
    ): CommandResult {
        val current: Node? = document.nodes[node]
        if (current != null && current.name == name) return CommandResult.Ok(Patch(emptyList()))
        return dispatch(Command.RenameNode(node, name))
    }

    /** [node]'s subtree lifted into a new component named [name], the instance selected afterwards. */
    public fun extractComponent(
        node: NodeId,
        name: String,
    ): CommandResult {
        val result = dispatch(Command.ExtractComponent(node, name))
        if (result is CommandResult.Ok) {
            val instance =
                result.patch.ops
                    .filterIsInstance<PatchOp.InsertNodes>()
                    .lastOrNull()
                    ?.nodes
                    ?.firstOrNull()
                    ?.id
            if (instance != null) selectionFlow.value = EditorSelection.Node(instance)
        }
        return result
    }

    /**
     * [declaration] written as a component record, validated by the planner before it lands.
     *
     * This is the write path the component editor uses for every declaration edit — a param
     * added, renamed, retyped, removed, reordered or made required is the whole declaration
     * written back with that one fact changed, so each perceived edit is the one
     * `PutComponent` command and one undo step. A refusal changes nothing.
     */
    public fun putComponent(declaration: dev.rotalex.lutter.model.doc.ComponentDecl): CommandResult =
        dispatch(Command.PutComponent(declaration))

    /** The declaration named [id] removed; refused while its instances stand. */
    public fun removeComponent(id: ComponentDeclId): CommandResult = dispatch(Command.RemoveComponent(id))

    /**
     * One theme declaration written (`new != null`) or removed (`new == null`) as a single
     * `PutRecord` patch, one undo step. [old] is what the patch claims stood before, or
     * `null` for a creation; the applier refuses a claim the document disagrees with.
     */
    public fun applyThemeRecord(
        old: dev.rotalex.lutter.model.doc.ThemeDecl?,
        new: dev.rotalex.lutter.model.doc.ThemeDecl?,
        label: String,
    ): CommandResult {
        val id: dev.rotalex.lutter.model.ids.ThemeId = new?.id ?: old!!.id
        return dispatch(
            Command.ApplyPatch(
                Patch(
                    listOf(
                        PatchOp.PutRecord(
                            ref =
                                dev.rotalex.lutter.editing.patch.RecordRef
                                    .Theme(id),
                            old =
                                old?.let {
                                    dev.rotalex.lutter.editing.patch.Record
                                        .Theme(it)
                                },
                            new =
                                new?.let {
                                    dev.rotalex.lutter.editing.patch.Record
                                        .Theme(it)
                                },
                        ),
                    ),
                ),
            ),
            label,
        )
    }

    /** The document's theme selection written as one `SetTheme` patch, one undo step. */
    public fun setDocumentTheme(theme: dev.rotalex.lutter.model.ids.ThemeId?): CommandResult =
        dispatch(
            Command.ApplyPatch(
                Patch(listOf(PatchOp.SetTheme(old = document.theme, new = theme))),
            ),
            "Select theme",
        )

    /** Every instance row of the declaration named [id], in document order. */
    public fun instancesOf(id: ComponentDeclId): List<NodeId> {
        val type = ComponentType("doc.${id.value}")
        return document.nodes
            .ids()
            .filter { document.nodes.require(it).type == type }
            .toList()
    }

    /**
     * The declaration named [id] renamed to [newName], as one undo step.
     *
     * A declaration's id is its name (the `doc.` type tail and the emitted composable are
     * one string), so a rename is a new declaration under the new name and the old one
     * removed — two record writes that must land together or not at all, which is what the
     * transaction is for. It is refused, with no writes, while instances stand: no command
     * in the editing set retypes a node, so an instance's `doc.<id>` type cannot be carried
     * to the new name in the same edit, and deleting the instances first is the author's
     * explicit act rather than a silent side effect of a rename.
     */
    public fun renameComponentDecl(
        id: ComponentDeclId,
        newName: String,
    ): CommandResult {
        val declaration =
            document.components[id]
                ?: return CommandResult.Rejected(
                    listOf(
                        Diagnostic(
                            Severity.Error,
                            EditCodes.ComponentUnknown,
                            DiagnosticLocation(),
                            "the document declares no component '$id' to rename",
                        ),
                    ),
                )
        val instances: List<NodeId> = instancesOf(id)
        if (instances.isNotEmpty()) {
            return CommandResult.Rejected(
                listOf(
                    Diagnostic(
                        Severity.Error,
                        EditCodes.ComponentInUse,
                        DiagnosticLocation(nodeId = instances.first()),
                        "component '$newName' still has ${instances.size} instance(s), starting with " +
                            "'${instances.first()}': a rename cannot retype them, so delete or unwrap them first",
                    ),
                ),
            )
        }
        val newId: ComponentDeclId =
            try {
                ComponentDeclId(newName)
            } catch (_: IllegalArgumentException) {
                return CommandResult.Rejected(
                    listOf(
                        Diagnostic(
                            Severity.Error,
                            EditCodes.ComponentName,
                            DiagnosticLocation(nodeId = declaration.root),
                            "'$newName' is not a Kotlin identifier, and a component's name is emitted as one",
                        ),
                    ),
                )
            }
        if (newId != id && newId in document.components) {
            return CommandResult.Rejected(
                listOf(
                    Diagnostic(
                        Severity.Error,
                        EditCodes.ComponentExists,
                        DiagnosticLocation(nodeId = declaration.root),
                        "the document already declares a component named '$newName'",
                    ),
                ),
            )
        }
        if (newId == id) return CommandResult.Ok(Patch(emptyList()))

        val renamed = declaration.copy(id = newId, name = newName)
        var outcome: CommandResult = CommandResult.Ok(Patch(emptyList()))
        controller.transaction("Rename component") {
            outcome = dispatch(Command.RemoveComponent(id))
            if (outcome is CommandResult.Ok) outcome = dispatch(Command.PutComponent(renamed))
        }
        reconcile()
        return outcome
    }

    /**
     * Every wrapper and slot [node] may be wrapped in right now, legal ones first-class and
     * illegal ones carrying the planner's refusal.
     *
     * The answer is the planner's, asked through `DocumentController.plan` once per
     * (wrapper, slot) pair the schema registers: a dialog that re-derived slot filters in
     * the editor would be a second legality implementation, and the two would drift the
     * first time a slot rule changed. Pairs are offered in registration order, slots in
     * declaration order, and illegal pairs stay in the list with their reason so the dialog
     * can show them disabled rather than silently absent.
     */
    internal fun wrapOptions(node: NodeId): List<StructuralWrapOption> =
        schema.components.all().flatMap { spec ->
            spec.slots.map { slot ->
                val planned = controller.plan(Command.WrapNode(node, spec.type, slot.name))
                StructuralWrapOption(
                    wrapper = spec.type,
                    slot = slot.name,
                    reason = (planned as? CommandResult.Rejected)?.reasons?.firstOrNull()?.message,
                )
            }
        }

    /** [node] repositioned at [into], and still selected afterwards. */
    public fun move(
        node: NodeId,
        into: DropTarget,
    ): CommandResult {
        val result =
            dispatch(
                Command.MoveNode(id = node, newParent = into.parent, slot = into.slot, index = into.index),
            )
        if (result is CommandResult.Ok) selectionFlow.value = EditorSelection.Node(node)
        return result
    }

    /**
     * [node]'s subtree lifted out. The selection is [dispatch]'s business: if it named this
     * node, reconciliation clears it.
     */
    public fun remove(node: NodeId): CommandResult = remove(setOf(node))

    /**
     * Every node in [nodes] lifted out as one undo step.
     *
     * Only the roots are removed: taking a container already takes its children, and dispatching
     * a second removal for a node the first one deleted would be refused against a document where
     * it no longer exists. The selection is reconciled once, after the transaction, so a
     * two-node selection that loses one keeps the other instead of clearing.
     */
    public fun remove(nodes: Set<NodeId>): CommandResult {
        val present: Set<NodeId> = nodes.filter { it in document.nodes }.toSet()
        val roots: List<NodeId> = rootsOf(document, present)
        if (roots.isEmpty()) return CommandResult.Ok(Patch(emptyList()))
        val lockedRoot: NodeId? = roots.firstOrNull { isLockedNode(it) }
        if (lockedRoot != null) {
            return CommandResult.Rejected(
                listOf(
                    Diagnostic(
                        Severity.Error,
                        DiagnosticCode("edit.locked"),
                        DiagnosticLocation(nodeId = lockedRoot),
                        "Locked nodes cannot be deleted",
                        emptyMap(),
                    ),
                ),
            )
        }

        var outcome: CommandResult = CommandResult.Ok(Patch(emptyList()))
        controller.transaction("Delete") {
            for (id in roots) {
                outcome = dispatch(Command.RemoveNode(id))
                if (outcome is CommandResult.Rejected) return@transaction
            }
        }
        reconcile()
        return outcome
    }

    /**
     * The selected nodes that still exist, in selection order: what copy and cut capture.
     *
     * Filtered against the table for the same reason [selectNodes] filters: a selection is a
     * snapshot, and by the time a command runs its nodes may be gone.
     */
    private fun selectionIds(): List<NodeId> =
        when (val current = selectionFlow.value) {
            is EditorSelection.Node -> listOf(current.id)
            is EditorSelection.Nodes -> current.ids.toList()
            else -> emptyList()
        }.filter { it in document.nodes }

    /**
     * Copies the selection's subtrees onto [clipboard] as a platform payload.
     *
     * [NodeTemplate.capture] is the same capture the palette and duplicate paths build from,
     * so a pasted subtree is shaped exactly like an inserted one; [IdRemapper] at paste time
     * is what keeps the copies' ids distinct, here or in another window's document.
     *
     * @return false when nothing is selected (or nothing selected still exists); the clipboard
     * is left untouched, so an empty copy never evicts a payload someone meant to paste.
     */
    public fun copySelection(clipboard: EditorClipboard): Boolean {
        val ids: List<NodeId> = selectionIds()
        if (ids.isEmpty()) return false
        clipboard.writeText(EditorClipboardPayload.encode(NodeTemplate.capture(document, ids)))
        return true
    }

    /**
     * Copies the selection onto [clipboard] and removes it, as one undo step ([remove]'s).
     *
     * A cut that copies nothing is a refusal, not airmail: with no selection there is nothing
     * to lift, and the answer says so instead of deleting the clipboard's previous contents
     * by omission.
     */
    public fun cutSelection(clipboard: EditorClipboard): CommandResult {
        val ids: List<NodeId> = selectionIds()
        if (ids.isEmpty()) {
            return clipboardRefusal("Nothing is selected to cut.")
        }
        clipboard.writeText(EditorClipboardPayload.encode(NodeTemplate.capture(document, ids)))
        return remove(ids.toSet())
    }

    /**
     * Pastes [clipboard]'s payload after the selection, selected once it lands.
     *
     * The target is the selected node's own slot position first (a paste beside what you
     * copied is the gesture every editor teaches), and [DropTargets.forNode]'s first answer
     * otherwise. Either way the planner still runs: a payload the slot refuses comes back
     * rejected with the planner's reasons, identical to the keyboard insert path. Text the
     * clipboard holds that no editor wrote — no marker, undecodable, unclosed — is a refusal
     * naming that, never a guess at intent.
     */
    public fun paste(clipboard: EditorClipboard): CommandResult {
        val template: NodeTemplate =
            EditorClipboardPayload.decode(clipboard.readText())
                ?: return clipboardRefusal("The clipboard holds no editor subtree to paste.")
        val remapped: NodeTemplate = IdRemapper(document, ids).remap(template.nodes)
        val root: dev.rotalex.lutter.model.doc.Node =
            remapped.root
                ?: return clipboardRefusal("The clipboard subtree is empty.")
        val target: DropTarget =
            pasteTarget(root.type)
                ?: return clipboardRefusal("There is nowhere in this document to paste '${root.type}'.")
        val result: CommandResult =
            dispatch(
                Command.InsertNode(
                    parent = target.parent,
                    slot = target.slot,
                    index = target.index,
                    subtree = remapped,
                ),
            )
        if (result is CommandResult.Ok) {
            val inserted: NodeId? =
                result.patch.ops
                    .filterIsInstance<PatchOp.InsertNodes>()
                    .firstOrNull()
                    ?.nodes
                    ?.firstOrNull()
                    ?.id
            if (inserted != null) selectionFlow.value = EditorSelection.Node(inserted)
        }
        return result
    }

    /** Where a paste lands: after the selection when it has a parent slot, else the first legal drop. */
    private fun pasteTarget(rootType: ComponentType): DropTarget? {
        val primary: NodeId? = selectionIds().firstOrNull()
        if (primary != null) {
            val parent: ParentRef? = DocumentIndex(document).parentOf(primary)
            if (parent != null) return DropTarget(parent.parentId, parent.slot, parent.index + 1)
        }
        return DropTargets.forNode(document, schema, rootType).firstOrNull()
    }

    /**
     * A clipboard refusal. The code is [EditCodes.EmptySubtree] for all three shapes — nothing
     * selected to cut, no template on the clipboard, nowhere to paste one — because the
     * `edit.*` catalog is closed over what planners produce (CommandLegalityTest counts it),
     * and a session-level clipboard refusal is not a planner's to give. The message carries
     * which shape it was; the code carries that nothing was placed.
     */
    private fun clipboardRefusal(message: String): CommandResult.Rejected =
        CommandResult.Rejected(
            listOf(
                Diagnostic(
                    Severity.Error,
                    EditCodes.EmptySubtree,
                    DiagnosticLocation(),
                    message,
                    emptyMap(),
                ),
            ),
        )

    /**
     * One step back through the history, with the selection reconciled.
     *
     * The controller owns the stack, but reconciliation is the session's: undoing an insert
     * leaves the selection pointing at a node that no longer exists, and a shell that called
     * the controller directly would show an inspector for a ghost. `false` means there was
     * nothing to undo, which is how the frame decides whether the action is available.
     */
    public fun undo(): Boolean {
        val undone: Boolean = controller.undo()
        reconcile()
        return undone
    }

    /** One step forward again, on the same terms as [undo]. */
    public fun redo(): Boolean {
        val redone: Boolean = controller.redo()
        reconcile()
        return redone
    }

    /**
     * Selects whatever [diagnostic] names, so a diagnostics list can walk the document the
     * way a person would: the node it is about, the page it belongs to, or the root of the
     * component declaration it names.
     *
     * The location's own precedence is the order the checks find findings in: a node first
     * (most findings carry one), then the page, then the component declaration — whose
     * selection is its root node, the closest thing to pointing at a declaration the
     * selection model has. A finding naming none of those, or naming a node this document
     * no longer holds, selects nothing and answers false: the panel then leaves the
     * current selection alone rather than clearing it for a finding it cannot show.
     *
     * @return true when the selection moved to whatever the finding names.
     */
    public fun selectDiagnostic(diagnostic: Diagnostic): Boolean {
        val location: DiagnosticLocation = diagnostic.location
        val nodeId: NodeId? = location.nodeId
        if (nodeId != null && nodeId in document.nodes) {
            selectionFlow.value = EditorSelection.Node(nodeId)
            return true
        }
        val pageId: PageId? = location.pageId
        if (pageId != null && pageId in document.pages) {
            selectionFlow.value = EditorSelection.Page(pageId)
            return true
        }
        val declId: dev.rotalex.lutter.model.ids.ComponentDeclId? = location.componentDeclId
        if (declId != null) {
            val root: NodeId? = document.components[declId]?.root
            if (root != null && root in document.nodes) {
                selectionFlow.value = EditorSelection.Node(root)
                return true
            }
        }
        return false
    }

    /**
     * One command, planned and applied by the controller, with the selection reconciled.
     *
     * A refused command changes nothing, and the selection is reconciled either way: a
     * refusal is a fact about one command, not a reason to luttert what was selected.
     */
    public fun dispatch(
        command: Command,
        label: String = "",
    ): CommandResult {
        val result: CommandResult = controller.dispatch(command, label)
        reconcile()
        return result
    }

    /**
     * Every node [query] names, in document order: by type, by label, or by a string it carries.
     *
     * A blank query finds nothing rather than everything, because the find field submits on
     * every keystroke pause and an empty field selecting the root would read as a bug.
     */
    public fun findNodes(query: String): List<NodeId> {
        val wanted: String = query.trim().lowercase()
        if (wanted.isEmpty()) return emptyList()
        return document.nodes
            .ids()
            .filter { id ->
                val node = document.nodes.require(id)
                node.type.value
                    .lowercase()
                    .contains(wanted) ||
                    node.name?.lowercase()?.contains(wanted) == true ||
                    node.props.values.any { value ->
                        ((value as? PropertyValue.Const)?.value as? Value.Str)
                            ?.v
                            ?.lowercase()
                            ?.contains(wanted) == true
                    }
            }.toList()
    }

    /**
     * Selects the match after the current selection, wrapping at the end; `null` when none match.
     *
     * With nothing selected — or a selection the matches do not contain — the first match is
     * the answer, which is what the first Enter in the find field should do.
     */
    public fun findNext(query: String): NodeId? {
        val matches: List<NodeId> = findNodes(query)
        if (matches.isEmpty()) return null
        val current: NodeId? =
            when (val selection = selection.value) {
                is EditorSelection.Node -> selection.id
                is EditorSelection.Nodes -> selection.primary
                else -> null
            }
        val at: Int = matches.indexOf(current)
        val next: NodeId = if (at < 0) matches.first() else matches[(at + 1) % matches.size]
        select(EditorSelection.Node(next))
        return next
    }

    /**
     * A new page with one empty root, selected.
     *
     * The page id is minted from [name] and stepped until unused, so two pages called
     * "Settings" are `settings` and `settings_2` rather than a refusal; the root id comes
     * from the same collision-free minting inserts use. Route uniqueness is analysis's to
     * diagnose, not this call's to refuse.
     */
    public fun addPage(
        name: String,
        route: String,
        rootType: ComponentType = ComponentType("core.Column"),
    ): CommandResult {
        val rootId = IdRemapper(document, ids).fresh()
        val page = Page(id = freshPageId(name), name = name, route = route, root = rootId)
        val result =
            dispatch(
                Command.AddPage(page, NodeTemplate(listOf(Node(id = rootId, type = rootType)))),
                label = "Add page $name",
            )
        if (result is CommandResult.Ok) {
            selectionFlow.value = EditorSelection.Page(page.id)
            activePageFlow.value = page.id
        }
        return result
    }

    private fun freshPageId(name: String): PageId {
        val base = name.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "page" }
        var candidate = PageId(base)
        var suffix = 2
        while (candidate in document.pages) {
            candidate = PageId("${base}_$suffix")
            suffix += 1
        }
        return candidate
    }

    /**
     * [node] moved by a drag delta, in dp, as one command and therefore one undo step.
     *
     * The node's own offset is the source of truth: a drag that starts on an already-placed node
     * adds to it, so two gestures compose instead of the second erasing the first. Both axes are
     * written every time because `layout.offset` requires a pair — a document that names one axis
     * has not said where the node goes.
     */
    public fun moveBy(
        node: NodeId,
        dx: Float,
        dy: Float,
    ): CommandResult = moveBy(setOf(node), dx, dy)

    /**
     * Every node in [nodes] moved by the same delta, as one undo step.
     *
     * A group drag is one gesture, so it is one entry in the undo menu and one command per node:
     * the offset is per-node state, and a single command cannot write several of them. The
     * commands share a transaction, which is what makes the gesture atomic — a refusal stops the
     * loop rather than leaving half the group moved.
     */
    public fun moveBy(
        nodes: Set<NodeId>,
        dx: Float,
        dy: Float,
    ): CommandResult = moveEach(nodes.associateWith { dx to dy })

    /**
     * Each node in [deltas] moved by its own dp delta, as one undo step.
     *
     * Align and distribute are one edit that happens to move several nodes by different
     * distances, so they cannot be a [moveBy] call: the group drag shares one delta, this one
     * shares the transaction. A refusal stops the loop, which is what keeps the gesture atomic
     * instead of half applied.
     */
    internal fun moveEach(deltas: Map<NodeId, Pair<Float, Float>>): CommandResult {
        val present: List<Pair<NodeId, Pair<Float, Float>>> =
            deltas.filterKeys { it in document.nodes }.toList()
        if (present.isEmpty()) return CommandResult.Ok(Patch(emptyList()))

        var outcome: CommandResult = CommandResult.Ok(Patch(emptyList()))
        controller.transaction("Move") {
            for ((id, delta) in present) {
                val placed = document.nodes[id]?.modifiers?.firstOrNull { it.type == Placement.offset }
                val x: Float = placed?.args?.get(Placement.x).asDp() + delta.first
                val y: Float = placed?.args?.get(Placement.y).asDp() + delta.second
                outcome =
                    dispatch(
                        Command.SetModifierArgs(
                            node = id,
                            type = Placement.offset,
                            args =
                                mapOf(
                                    Placement.x to PropertyValue.Const(Value.Dp(x)),
                                    Placement.y to PropertyValue.Const(Value.Dp(y)),
                                ),
                        ),
                    )
                if (outcome is CommandResult.Rejected) return@transaction
            }
        }
        reconcile()
        return outcome
    }

    /**
     * Escape: the primary's parent becomes the selection, or nothing does at a page root.
     *
     * The one gesture that answers "what am I inside", which is the question a canvas raises and
     * never answers: a marquee selects what it crosses, a tap selects the deepest box, and
     * nothing in the document says how to get back out. Returns whether the selection moved, so
     * a key handler can leave an unconsumed Escape to whatever else wants it.
     */
    internal fun selectParent(): Boolean {
        val current: NodeId = primaryId() ?: return false
        val parent: NodeId? = DocumentIndex(document).parentOf(current)?.parentId
        selectionFlow.value = if (parent == null) EditorSelection.None else EditorSelection.Node(parent)
        return true
    }

    /**
     * Enter: drill into the selected container by selecting its first child in slot order.
     *
     * "First child in slot order" and not "the child under the pointer": there is no hover seam
     * in shared Compose code (`pointerMoveFilter` is a desktop-only API), so a hovered target
     * would be a desktop-only behaviour pretending to be the editor's. A container's first child
     * is the same answer on both hosts, and Tab walks from there. Returns whether anything was
     * selected, so Enter on a leaf stays available.
     */
    internal fun drillIn(): Boolean {
        val current: NodeId = primaryId() ?: return false
        val node = document.nodes[current] ?: return false
        val first: NodeId =
            node.slots.entries
                .sortedBy { it.key.value }
                .firstOrNull { it.value.isNotEmpty() }
                ?.value
                ?.first()
                ?: return false
        selectionFlow.value = EditorSelection.Node(first)
        return true
    }

    /**
     * Tab and shift-Tab: the next or previous sibling of the primary, wrapping at the ends.
     *
     * Wrapping rather than stopping, because Tab is how a person reads through a group: reaching
     * the last child and being stuck is the moment they reach for the pointer again. A node with
     * no siblings answers nothing, so Tab can still move focus out of the canvas.
     */
    internal fun selectSibling(forward: Boolean): Boolean {
        val current: NodeId = primaryId() ?: return false
        val parent: ParentRef = DocumentIndex(document).parentOf(current) ?: return false
        val siblings: List<NodeId> = document.nodes[parent.parentId]?.slots?.get(parent.slot) ?: return false
        if (siblings.size < 2) return false
        val at: Int = siblings.indexOf(current)
        if (at < 0) return false
        val step: Int = if (forward) 1 else siblings.size - 1
        selectionFlow.value = EditorSelection.Node(siblings[(at + step) % siblings.size])
        return true
    }

    /** The node a single-node action falls back to: the selection's primary, if any. */
    private fun primaryId(): NodeId? =
        when (val current = selectionFlow.value) {
            is EditorSelection.Node -> current.id
            is EditorSelection.Nodes -> current.primary
            else -> null
        }

    /**
     * [node] resized to [width] × [height] dp, moved by the handle's shift, as one undo step.
     *
     * A resize from a left or top grip changes the size *and* the origin — the opposite edge is
     * what stays still — so the two commands run inside one transaction: one gesture is one
     * entry in the undo menu, not two. The shift is a delta, so a second resize composes with the
     * offset the first one wrote.
     */
    public fun resizeBy(
        node: NodeId,
        width: Float,
        height: Float,
        shiftX: Float,
        shiftY: Float,
    ): CommandResult {
        val placed = document.nodes[node]?.modifiers?.firstOrNull { it.type == Placement.offset }
        val x: Float = placed?.args?.get(Placement.x).asDp() + shiftX
        val y: Float = placed?.args?.get(Placement.y).asDp() + shiftY

        val outcome: CommandResult =
            controller.transaction("Resize") {
                val sized: CommandResult =
                    dispatch(
                        Command.SetModifierArgs(
                            node = node,
                            type = Placement.size,
                            args =
                                mapOf(
                                    Placement.width to PropertyValue.Const(Value.Dp(width)),
                                    Placement.height to PropertyValue.Const(Value.Dp(height)),
                                ),
                        ),
                    )
                if (sized is CommandResult.Rejected) return@transaction sized

                if (shiftX == 0f && shiftY == 0f) return@transaction sized
                dispatch(
                    Command.SetModifierArgs(
                        node = node,
                        type = Placement.offset,
                        args =
                            mapOf(
                                Placement.x to PropertyValue.Const(Value.Dp(x)),
                                Placement.y to PropertyValue.Const(Value.Dp(y)),
                            ),
                    ),
                )
            }
        reconcile()
        return outcome
    }

    /**
     * One modifier's arguments written whole, or the modifier removed when [args] is `null`.
     *
     * The typed twin of [setModifierArg]: a caller that already holds values — a drag, a
     * preset — writes them without a round trip through text.
     */
    public fun setModifierArgs(
        node: NodeId,
        type: ModifierType,
        args: Map<PropertyKey, PropertyValue>?,
    ): PropertyWrite =
        when (val result = dispatch(Command.SetModifierArgs(node, type, args))) {
            is CommandResult.Ok -> PropertyWrite.Applied(result.patch)
            is CommandResult.Rejected -> PropertyWrite.Refused(result.reasons)
        }

    /**
     * One modifier argument edited as text, merged into the entry the node already carries.
     *
     * The parse is [PropertyText.apply]'s, the same a property field uses; the merge is what
     * makes this one argument's edit rather than a whole-entry rewrite, so sibling arguments
     * the field never showed survive the commit.
     */
    public fun setModifierArg(
        node: NodeId,
        type: ModifierType,
        key: PropertyKey,
        text: String,
    ): PropertyWrite {
        val parsed = PropertyText.apply(text)
        if (parsed is PropertyEdit.Unparseable) {
            return PropertyWrite.Unparseable(parsed.message)
        }
        val value = (parsed as PropertyEdit.Value).value
        val current =
            document.nodes[node]
                ?.modifiers
                ?.firstOrNull { it.type == type }
                ?.args
                .orEmpty()
        return setModifierArgs(node, type, current + (key to value))
    }

    /** The modifier of [type] taken off [node]'s chain. */
    public fun removeModifier(
        node: NodeId,
        type: ModifierType,
    ): PropertyWrite = setModifierArgs(node, type, null)

    /**
     * A resource reference written into [key], by the declaration it names.
     *
     * The picker half of a resource property: the options are the document's own declarations
     * of the spec's kind (see the inspector row), and an id no declaration holds is refused
     * here rather than planned, because a reference to nothing analyzes clean and then fails
     * in the generator.
     */
    public fun setResourceProperty(
        node: NodeId,
        key: PropertyKey,
        resourceId: ResourceId,
    ): PropertyWrite {
        val decl = document.resources[resourceId] ?: return PropertyWrite.Refused(emptyList())
        return when (
            val result =
                dispatch(
                    Command.SetProperty(node, key, PropertyValue.Const(Value.Ref(RefKind.Resource, decl.id.value))),
                )
        ) {
            is CommandResult.Ok -> PropertyWrite.Applied(result.patch)
            is CommandResult.Rejected -> PropertyWrite.Refused(result.reasons)
        }
    }

    /**
     * The expression-field commit for one property: parse, then dispatch.
     *
     * A refusal is surfaced with the engine's own reasons rather than as a generic failure,
     * because the field it came from is the place the person looks: the planner's sentence about
     * why this command is illegal belongs beside the field that produced it.
     */
    public fun setProperty(
        node: NodeId,
        key: PropertyKey,
        text: String,
    ): PropertyWrite {
        val parsed = PropertyText.apply(text)
        if (parsed is PropertyEdit.Unparseable) {
            return PropertyWrite.Unparseable(parsed.message)
        }
        val value = (parsed as PropertyEdit.Value).value
        return when (val result = dispatch(Command.SetProperty(node, key, value))) {
            is CommandResult.Ok -> PropertyWrite.Applied(result.patch)
            is CommandResult.Rejected -> PropertyWrite.Refused(result.reasons)
        }
    }

    /**
     * One property written whole from a typed value: the commit a typed control makes.
     *
     * The text twin is [setProperty]; this one never parses, so a value the expression
     * grammar cannot spell (a colour, a token) round-trips exactly. A null [value] clears
     * the key through the same command the row menu's Clear dispatches.
     */
    public fun setPropertyValue(
        node: NodeId,
        key: PropertyKey,
        value: PropertyValue?,
    ): PropertyWrite =
        when (val result = dispatch(Command.SetProperty(node, key, value))) {
            is CommandResult.Ok -> PropertyWrite.Applied(result.patch)
            is CommandResult.Rejected -> PropertyWrite.Refused(result.reasons)
        }

    /**
     * [value] written to [key] while every [clear] sibling is removed, as one transaction:
     * the spacing/arrangement exclusion commits together or not at all, and one undo
     * restores both keys. A refusal anywhere applies nothing.
     */
    public fun setPropertyValueClearing(
        node: NodeId,
        key: PropertyKey,
        value: PropertyValue?,
        clear: List<PropertyKey>,
    ): PropertyWrite {
        var refused: List<dev.rotalex.lutter.model.diagnostic.Diagnostic> = emptyList()
        val patch =
            controller.transaction("Set property") {
                for (sibling in clear) {
                    val cleared = dispatch(Command.SetProperty(node, sibling, null))
                    if (cleared is CommandResult.Rejected) {
                        refused = cleared.reasons
                        return@transaction null
                    }
                }
                val written = dispatch(Command.SetProperty(node, key, value))
                if (written is CommandResult.Rejected) {
                    refused = written.reasons
                    return@transaction null
                }
                (written as CommandResult.Ok).patch
            }
        return if (patch != null) {
            reconcile()
            PropertyWrite.Applied(patch)
        } else {
            PropertyWrite.Refused(refused)
        }
    }

    /**
     * The resource [resourceId] written to [key] while every [clear] sibling is removed, as
     * one transaction: the resource path runs the same conflict check as the typed path.
     */
    public fun setResourcePropertyClearing(
        node: NodeId,
        key: PropertyKey,
        resourceId: ResourceId,
        clear: List<PropertyKey>,
    ): PropertyWrite {
        val decl = document.resources[resourceId] ?: return PropertyWrite.Refused(emptyList())
        val value =
            PropertyValue.Const(Value.Ref(RefKind.Resource, decl.id.value))
        var refused: List<dev.rotalex.lutter.model.diagnostic.Diagnostic> = emptyList()
        val patch =
            controller.transaction("Set property") {
                for (sibling in clear) {
                    val cleared = dispatch(Command.SetProperty(node, sibling, null))
                    if (cleared is CommandResult.Rejected) {
                        refused = cleared.reasons
                        return@transaction null
                    }
                }
                val written = dispatch(Command.SetProperty(node, key, value))
                if (written is CommandResult.Rejected) {
                    refused = written.reasons
                    return@transaction null
                }
                (written as CommandResult.Ok).patch
            }
        return if (patch != null) {
            reconcile()
            PropertyWrite.Applied(patch)
        } else {
            PropertyWrite.Refused(refused)
        }
    }

    /**
     * One modifier argument written whole from a typed value, merged into the entry the node
     * already carries: the typed twin of [setModifierArg], with a null [value] removing the
     * argument instead of writing it.
     */
    public fun setModifierArgValue(
        node: NodeId,
        type: ModifierType,
        key: PropertyKey,
        value: PropertyValue?,
    ): PropertyWrite {
        val current =
            document.nodes[node]
                ?.modifiers
                ?.firstOrNull { it.type == type }
                ?.args
                .orEmpty()
        val updated = if (value == null) current - key else current + (key to value)
        return setModifierArgs(node, type, updated)
    }

    /**
     * The node's whole modifier chain replaced at once: the write every inspector chain
     * operation (add, edit, reorder, duplicate, remove) funnels through, because order is
     * the meaning and a position-addressed edit cannot be expressed one entry at a time
     * without first-match accidents when a type appears twice.
     */
    public fun setModifiers(
        node: NodeId,
        modifiers: List<ModifierEntry>,
    ): PropertyWrite =
        when (val result = dispatch(Command.SetModifiers(node, modifiers))) {
            is CommandResult.Ok -> PropertyWrite.Applied(result.patch)
            is CommandResult.Rejected -> PropertyWrite.Refused(result.reasons)
        }

    /**
     * The entry at [index] replaced by [entry], every other entry carried over exactly —
     * including entries the installed schema does not describe and computed arguments the
     * pane never touched.
     */
    public fun replaceModifierAt(
        node: NodeId,
        index: Int,
        entry: ModifierEntry,
    ): PropertyWrite {
        val chain = document.nodes[node]?.modifiers ?: return PropertyWrite.Refused(emptyList())
        if (index !in chain.indices) return PropertyWrite.Refused(emptyList())
        return setModifiers(node, chain.toMutableList().also { it[index] = entry })
    }

    /**
     * One argument of the entry at [index] written whole from a typed value, or removed when
     * [value] is null. The index-addressed twin of [setModifierArgValue]: with duplicates in
     * the chain, the first match is not necessarily the row the person touched.
     */
    public fun setModifierArgAt(
        node: NodeId,
        index: Int,
        key: PropertyKey,
        value: PropertyValue?,
    ): PropertyWrite {
        val chain = document.nodes[node]?.modifiers ?: return PropertyWrite.Refused(emptyList())
        val current = chain.getOrNull(index) ?: return PropertyWrite.Refused(emptyList())
        val updated = if (value == null) current.args - key else current.args + (key to value)
        return replaceModifierAt(node, index, ModifierEntry(current.type, updated))
    }

    /**
     * One argument of the entry at [index] edited as text: the expression editor's commit for
     * computed arguments and for entries whose spec the installed schema does not carry.
     */
    public fun setModifierArgTextAt(
        node: NodeId,
        index: Int,
        key: PropertyKey,
        text: String,
    ): PropertyWrite {
        val parsed = PropertyText.apply(text)
        if (parsed is PropertyEdit.Unparseable) {
            return PropertyWrite.Unparseable(parsed.message)
        }
        return setModifierArgAt(node, index, key, (parsed as PropertyEdit.Value).value)
    }

    /** [entry] appended to the end of the node's chain, as one whole-chain write. */
    public fun addModifier(
        node: NodeId,
        entry: ModifierEntry,
    ): PropertyWrite {
        val chain = document.nodes[node]?.modifiers ?: return PropertyWrite.Refused(emptyList())
        return setModifiers(node, chain + entry)
    }

    /** The entry at [index] taken off the chain; its neighbours close ranks untouched. */
    public fun removeModifierAt(
        node: NodeId,
        index: Int,
    ): PropertyWrite {
        val chain = document.nodes[node]?.modifiers ?: return PropertyWrite.Refused(emptyList())
        if (index !in chain.indices) return PropertyWrite.Refused(emptyList())
        return setModifiers(node, chain.toMutableList().also { it.removeAt(index) })
    }

    /** A copy of the entry at [index] inserted immediately after it, same type and args. */
    public fun duplicateModifierAt(
        node: NodeId,
        index: Int,
    ): PropertyWrite {
        val chain = document.nodes[node]?.modifiers ?: return PropertyWrite.Refused(emptyList())
        val copy = chain.getOrNull(index) ?: return PropertyWrite.Refused(emptyList())
        return setModifiers(node, chain.toMutableList().also { it.add(index + 1, copy) })
    }

    /**
     * The entry at [from] moved to [to], order the only change: the entries it passes keep
     * their args, types and relative order, computed and unknown entries included.
     */
    public fun moveModifier(
        node: NodeId,
        from: Int,
        to: Int,
    ): PropertyWrite {
        val chain = document.nodes[node]?.modifiers ?: return PropertyWrite.Refused(emptyList())
        if (from !in chain.indices || to !in chain.indices) return PropertyWrite.Refused(emptyList())
        if (from == to) return PropertyWrite.Refused(emptyList())
        val moved = chain.toMutableList().also { it.add(to, it.removeAt(from)) }
        return setModifiers(node, moved)
    }

    /**
     * The argument editor's commit: parse one step argument's text, then dispatch.
     *
     * The parse is [PropertyText.apply], the same one a property field uses, because an argument
     * is written in the same language a property value is: a literal, or an expression. `state.set`
     * is the case that makes the identity worth stating — its `value` is a value and its `target`
     * is a reference, and both are spelled the way the expression editor already spells them.
     *
     * Blank text is [PropertyWrite.Unparseable] rather than a removal, for the reason a blank
     * property is: clearing an argument is [clearStepArg], a different edit with a different
     * meaning, and a field that turned empty into "absent" would delete a value nobody deleted.
     */
    public fun setStepArg(
        node: NodeId,
        event: EventKey,
        at: List<String>,
        key: PropertyKey,
        text: String,
    ): PropertyWrite {
        val parsed = PropertyText.apply(text)
        if (parsed is PropertyEdit.Unparseable) {
            return PropertyWrite.Unparseable(parsed.message)
        }
        val value = (parsed as PropertyEdit.Value).value
        return when (val result = dispatch(Command.SetStepArg(node, event, at, key, value))) {
            is CommandResult.Ok -> PropertyWrite.Applied(result.patch)
            is CommandResult.Rejected -> PropertyWrite.Refused(result.reasons)
        }
    }

    /**
     * One argument removed from one step.
     *
     * A separate entry point because "remove this argument" is not text: the pane offers it as a
     * button on the field, and routing it through [setStepArg] would mean inventing a string that
     * means absence — the very ambiguity [PropertyText.apply] refuses.
     */
    public fun clearStepArg(
        node: NodeId,
        event: EventKey,
        at: List<String>,
        key: PropertyKey,
    ): PropertyWrite =
        when (val result = dispatch(Command.SetStepArg(node, event, at, key, null))) {
            is CommandResult.Ok -> PropertyWrite.Applied(result.patch)
            is CommandResult.Rejected -> PropertyWrite.Refused(result.reasons)
        }

    /**
     * One state declaration written into [page]'s list, replacing the one with its id.
     *
     * The declaration is the whole record rather than a field, because three surfaces
     * — add, change the opening value, change the type — are the same edit to the engine: a
     * caller copies the declaration it read and passes it back. That is also why this takes no
     * text: the field's spelling is the panel's question, and `initialEdit` is where it is
     * answered, so a refusal to parse never reaches a command.
     */
    public fun putState(
        page: PageId,
        state: StateDecl,
    ): PropertyWrite =
        when (val result = dispatch(Command.PutState(page, state))) {
            is CommandResult.Ok -> PropertyWrite.Applied(result.patch)
            is CommandResult.Rejected -> PropertyWrite.Refused(result.reasons)
        }

    /** One state declaration removed from [page]'s list. */
    public fun removeState(
        page: PageId,
        id: StateId,
    ): PropertyWrite =
        when (val result = dispatch(Command.RemoveState(page, id))) {
            is CommandResult.Ok -> PropertyWrite.Applied(result.patch)
            is CommandResult.Rejected -> PropertyWrite.Refused(result.reasons)
        }

    /** One host-function declaration written, replacing the entry of the same name. */
    public fun declareHostFunction(function: HostFunctionDecl): PropertyWrite =
        when (val result = dispatch(Command.PutHostFunction(function))) {
            is CommandResult.Ok -> PropertyWrite.Applied(result.patch)
            is CommandResult.Rejected -> PropertyWrite.Refused(result.reasons)
        }

    /** One host-function declaration removed, by the name calls use. */
    public fun removeHostFunction(name: String): PropertyWrite =
        when (val result = dispatch(Command.RemoveHostFunction(name))) {
            is CommandResult.Ok -> PropertyWrite.Applied(result.patch)
            is CommandResult.Rejected -> PropertyWrite.Refused(result.reasons)
        }

    public companion object {
        /**
         * A session over [document], with a fresh controller and therefore an empty undo stack
         * (: history is not persisted, and a reopened document inherits nothing).
         *
         * [ids] is a parameter for reason: a scripted session that planned the same
         * command twice must produce the same ids.
         */
        public fun open(
            document: UiDocument,
            schema: SchemaView<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec>,
            ids: IdGenerator = SequentialIdGenerator(),
        ): EditorSession = EditorSession(DocumentController(document, schema, ids), schema, ids)
    }

    /**
     * Reconciles selection and active page against the document after every change path:
     * undo, redo, dispatch, selection, tab switch and document replacement all land here, so a
     * page that no longer exists can never stay active and a node selected from another page
     * always brings its page with it. A component-declaration node changes neither: its owner
     * is not a page.
     */
    private fun reconcile() {
        val doc: UiDocument = document
        val index = DocumentIndex(doc)
        val ownerPage: (NodeId) -> PageId? = { nodeId ->
            (index.ownerOf(nodeId) as? NodeOwner.Page)?.id
        }
        activePageFlow.value =
            resolveActivePage(
                doc,
                when (val current = selectionFlow.value) {
                    is EditorSelection.Page -> current.id
                    is EditorSelection.Node -> ownerPage(current.id) ?: activePageFlow.value
                    is EditorSelection.Nodes -> ownerPage(current.primary) ?: activePageFlow.value
                    EditorSelection.None -> activePageFlow.value
                },
            )
        selectionFlow.value =
            when (val current = selectionFlow.value) {
                EditorSelection.None -> {
                    EditorSelection.None
                }

                is EditorSelection.Node -> {
                    if (current.id in document.nodes) current else EditorSelection.None
                }

                is EditorSelection.Page -> {
                    if (current.id in document.pages) current else EditorSelection.None
                }

                is EditorSelection.Nodes -> {
                    val kept: List<NodeId> = current.ids.filter { it in document.nodes }
                    when (kept.size) {
                        0 -> {
                            EditorSelection.None
                        }

                        1 -> {
                            EditorSelection.Node(kept.first())
                        }

                        else -> {
                            current.copy(
                                ids = kept.toSet(),
                                primary = if (current.primary in kept) current.primary else kept.first(),
                            )
                        }
                    }
                }
            }
    }
}

/** A property's dp value, or zero when the entry is absent or not a constant. */
private fun PropertyValue?.asDp(): Float = ((this as? PropertyValue.Const)?.value as? Value.Dp)?.v ?: 0f
