package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.ui.DragHandle
import dev.rotalex.lutter.ui.DropdownField
import dev.rotalex.lutter.ui.ExpandableRow
import dev.rotalex.lutter.ui.OverflowMenuButton
import dev.rotalex.lutter.ui.SheetOrDialog
import dev.rotalex.lutter.ui.SwitchRow
import dev.rotalex.lutter.ui.UnsavedMark
import kotlin.math.roundToInt

/**
 * The component declarations themselves, authored without leaving the editor.
 *
 * On a compact window this is a bottom sheet opened expanded, the shell's own sheet
 * pattern; everywhere else the same content in a dialog. Every edit is the whole
 * declaration written back through the validated `PutComponent` command — a param added,
 * renamed, retyped, removed, reordered or made required is one command and one undo
 * step, and the planner's refusals (a bound param removed, a read param retyped, a
 * required param tightened over an omitting instance) come back by name rather than
 * landing silently. Renaming the declaration itself and deleting it are refused while
 * instances stand, for the reason the session states beside the button. Declared state
 * is listed, not edited: the record write preserves it verbatim, and authoring state
 * entries is a surface of its own.
 *
 * Param defaults do not exist in this model — a param carries a name, a type and a
 * required flag — so an instance of a required param must bind it, and the palette
 * template invents that first value the way it does for any required property.
 *
 * Density is part of the design: rows and targets are 48dp on compact and 36dp on
 * desktop, so the same content reads as a phone sheet and as a desktop dialog without
 * either being a shrunk copy of the other.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComponentEditorDialog(
    session: EditorSession,
    onDismiss: () -> Unit,
    compact: Boolean = false,
) {
    val drafts: ParamDraftStore = remember { ParamDraftStore() }
    var showDiscardPrompt: Boolean by remember { mutableStateOf(false) }
    val guardedDismiss: () -> Unit = {
        if (drafts.hasUnsaved) {
            showDiscardPrompt = true
        } else {
            onDismiss()
        }
    }
    SheetOrDialog(
        compact = compact,
        onDismiss = onDismiss,
        modifier = Modifier.testTag("component-editor-sheet"),
        confirmDismiss = {
            if (drafts.hasUnsaved) {
                showDiscardPrompt = true
                false
            } else {
                true
            }
        },
    ) {
        ComponentEditorContent(session, guardedDismiss, compact = compact, drafts = drafts)
    }
    if (showDiscardPrompt) {
        AlertDialog(
            onDismissRequest = { showDiscardPrompt = false },
            title = { Text("Discard unsaved changes?") },
            text = { Text("You have unsaved parameter edits. Closing now will lose them.") },
            confirmButton = {
                Button(
                    onClick = {
                        drafts.clearAll()
                        showDiscardPrompt = false
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("component-discard-confirm"),
                ) {
                    Text("Discard changes")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDiscardPrompt = false },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("component-discard-keep"),
                ) {
                    Text("Keep editing")
                }
            },
            modifier = Modifier.testTag("component-discard-prompt"),
        )
    }
}

/**
 * Unsaved param drafts for the whole surface, keyed by declaration and param name.
 *
 * Held above any single declaration editor so a draft survives switching the selected
 * declaration and renaming it (the key migrates with the rename): only its own Apply
 * writes it and its own Discard drops it. Entries exist only while dirty — storing a
 * draft equal to the declared param removes the entry. Closing the surface with
 * entries standing is guarded by the dialog, never a silent loss.
 */
internal class ParamDraftStore {
    val drafts: MutableMap<ParamKey, ParamDraft> = mutableStateMapOf()
    val addDrafts: MutableMap<ComponentDeclId, ParamDraft> = mutableStateMapOf()

    val hasUnsaved: Boolean
        get() = drafts.isNotEmpty() || addDrafts.isNotEmpty()

    fun clearAll() {
        drafts.clear()
        addDrafts.clear()
    }

    /** Moves every draft of [oldId] to [newId] after a declaration rename lands. */
    fun migrateDecl(
        oldId: ComponentDeclId,
        newId: ComponentDeclId,
    ) {
        if (oldId == newId) return
        val moved: Map<ParamKey, ParamDraft> = drafts.filterKeys { it.declId == oldId }
        drafts.keys.removeAll(moved.keys)
        for ((key, draft) in moved) {
            drafts[ParamKey(newId, key.paramName)] = draft
        }
        addDrafts.remove(oldId)?.let { addDrafts[newId] = it }
    }
}

internal data class ParamKey(
    val declId: ComponentDeclId,
    val paramName: String,
)

/**
 * The components surface's whole content: header, declarations, the selected declaration's
 * editor, refusals — rendered inside the production sheet/dialog and, unchanged, inside a
 * sized host by the golden tests.
 */
@Composable
internal fun ComponentEditorContent(
    session: EditorSession,
    onDismiss: () -> Unit,
    compact: Boolean = false,
    drafts: ParamDraftStore = remember { ParamDraftStore() },
) {
    val declarations: List<ComponentDecl> =
        session.document.components.values
            .sortedBy { it.name }
    var selectedId: ComponentDeclId? by remember {
        mutableStateOf(declarations.firstOrNull()?.id)
    }
    val selected: ComponentDecl? =
        declarations.firstOrNull { it.id == selectedId } ?: declarations.firstOrNull()
    var refusal: String? by remember(selected?.id) { mutableStateOf(null) }
    val rowMinHeight = if (compact) 48.dp else 36.dp

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (compact) Modifier else Modifier.widthIn(max = 560.dp))
                .then(if (compact) Modifier.fillMaxHeight() else Modifier),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Components",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text =
                        if (declarations.isEmpty()) {
                            "No components declared"
                        } else {
                            "${declarations.size} component(s)"
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier =
                    Modifier
                        .heightIn(min = if (compact) 48.dp else 36.dp)
                        .testTag("component-editor-close"),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Close components")
            }
        }
        Column(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
        ) {
            if (declarations.isEmpty()) {
                Text(
                    text = "No components declared. Extract a component from a selected node first.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("component-editor-empty"),
                )
            }
            for (decl in declarations) {
                val instances: Int = session.instancesOf(decl.id).size
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = rowMinHeight)
                            .clickable { selectedId = decl.id }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("component-row:${decl.id.value}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = decl.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color =
                                if (decl.id == selected?.id) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                        )
                        Text(
                            text = "doc.${decl.id.value} · $instances instance(s) · ${decl.params.size} param(s)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (selected != null) {
                DeclarationEditor(
                    session = session,
                    decl = selected,
                    compact = compact,
                    drafts = drafts,
                    onRefusal = { refusal = it },
                    onRenamed = { newId ->
                        drafts.migrateDecl(selected.id, newId)
                        selectedId = newId
                    },
                    onDeleted = { selectedId = declarations.firstOrNull { it.id != selected.id }?.id },
                )
            }

            refusal?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp).testTag("component-editor-refusal"),
                )
            }
        }
    }
}

@Composable
private fun DeclarationEditor(
    session: EditorSession,
    decl: ComponentDecl,
    compact: Boolean,
    drafts: ParamDraftStore,
    onRefusal: (String?) -> Unit,
    onRenamed: (ComponentDeclId) -> Unit,
    onDeleted: () -> Unit,
) {
    val instances: Int = session.instancesOf(decl.id).size
    val rowHeight = if (compact) 48.dp else 36.dp
    var nameDraft: String by remember(decl.id, decl.name) { mutableStateOf(decl.name) }
    val nameProblem: String? =
        when {
            nameDraft == decl.name -> {
                null
            }

            !COMPONENT_NAME.matches(nameDraft) -> {
                "'$nameDraft' is not a Kotlin identifier, and a component's name is emitted as one"
            }

            else -> {
                null
            }
        }
    var expandedName: String? by remember(decl.id) { mutableStateOf(null) }
    var adding: Boolean by remember(decl.id) { mutableStateOf(drafts.addDrafts.containsKey(decl.id)) }

    /**
     * Unsaved param drafts keyed by the param's declared name, held here rather than in
     * the row editor so collapsing or expanding any row keeps them: a draft survives
     * until its own Apply writes it or its own Discard drops it, and the row carrying
     * one is marked (and its Remove/Move/drag blocked) while it stands.
     */
    val newDraft: ParamDraft = drafts.addDrafts[decl.id] ?: ParamDraft("", TypeRef.Str, true)
    var noteExpanded: Boolean by remember(decl.id) { mutableStateOf(false) }

    fun storeDraft(
        param: ParamDecl,
        draft: ParamDraft,
    ) {
        val key = ParamKey(decl.id, param.name.value)
        if (draft == param.toDraft()) {
            drafts.drafts.remove(key)
        } else {
            drafts.drafts[key] = draft
        }
    }

    fun putParams(
        params: List<ParamDecl>,
        onOk: () -> Unit = {},
    ) {
        reportInto(session.putComponent(decl.copy(params = params)), onRefusal, onOk)
    }

    fun reorder(
        from: Int,
        to: Int,
    ) {
        val params = decl.params.toMutableList()
        if (from !in params.indices) return
        val item = params.removeAt(from)
        params.add(to.coerceIn(0, params.size), item)
        putParams(params)
    }

    Column(modifier = Modifier.padding(top = 12.dp)) {
        Text("Declaration", style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = nameDraft,
                onValueChange = { nameDraft = it },
                label = { Text("Name") },
                singleLine = true,
                isError = nameProblem != null && nameDraft != decl.name,
                supportingText =
                    if (nameDraft != decl.name && nameProblem != null) {
                        { Text(nameProblem) }
                    } else {
                        null
                    },
                modifier = Modifier.weight(1f).testTag("component-name-field"),
            )
            if (nameDraft != decl.name && nameProblem == null && instances == 0) {
                Button(
                    onClick = {
                        reportInto(session.renameComponentDecl(decl.id, nameDraft), onRefusal) {
                            onRenamed(ComponentDeclId(nameDraft))
                        }
                    },
                    modifier =
                        Modifier
                            .padding(start = 8.dp)
                            .heightIn(min = rowHeight)
                            .testTag("component-rename"),
                ) {
                    Text("Rename")
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (instances > 0) {
                Text(
                    text =
                        if (noteExpanded) {
                            "This component has $instances instance(s): deleting its instances first is required " +
                                "before it can be renamed or deleted, because no edit here retypes an instance."
                        } else {
                            "$instances instance(s) — rename and delete unlock once they are gone."
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (noteExpanded) Int.MAX_VALUE else 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier =
                        Modifier
                            .weight(1f)
                            .clickable { noteExpanded = !noteExpanded }
                            .testTag("component-in-use-note"),
                )
                IconButton(
                    onClick = { noteExpanded = !noteExpanded },
                    modifier = Modifier.heightIn(min = rowHeight),
                ) {
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (noteExpanded) "Show less" else "Instance details",
                        modifier =
                            Modifier.graphicsLayer { rotationZ = if (noteExpanded) 180f else 0f },
                    )
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
            TextButton(
                onClick = {
                    reportInto(session.removeComponent(decl.id), onRefusal) { onDeleted() }
                },
                enabled = instances == 0,
                modifier = Modifier.heightIn(min = rowHeight).testTag("component-delete"),
            ) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Parameters",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { adding = true },
                modifier = Modifier.heightIn(min = rowHeight).testTag("component-param-add-open"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Text("Add parameter", modifier = Modifier.padding(start = 4.dp))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            decl.params.forEachIndexed { index, param ->
                ParamSectionRow(
                    session = session,
                    decl = decl,
                    param = param,
                    index = index,
                    expanded = expandedName == param.name.value,
                    compact = compact,
                    onToggle = {
                        expandedName = if (expandedName == param.name.value) null else param.name.value
                    },
                    draft = drafts.drafts[ParamKey(decl.id, param.name.value)],
                    onDraftChange = { changed -> storeDraft(param, changed) },
                    onDiscardDraft = { drafts.drafts.remove(ParamKey(decl.id, param.name.value)) },
                    onApply = { edited ->
                        putParams(decl.params.map { if (it.name == param.name) edited else it }) {
                            drafts.drafts.remove(ParamKey(decl.id, param.name.value))
                            expandedName = null
                        }
                    },
                    onRemove = {
                        putParams(decl.params.filterNot { it.name == param.name }) {
                            drafts.drafts.remove(ParamKey(decl.id, param.name.value))
                            expandedName = null
                        }
                    },
                    onMove = { delta -> reorder(index, index + delta) },
                    onReorderTo = { target -> reorder(index, target) },
                    onRefusal = onRefusal,
                )
            }
            if (adding) {
                ParamEditor(
                    session = session,
                    decl = decl,
                    existing = null,
                    draftName = newDraft.name,
                    draftType = newDraft.type,
                    draftRequired = newDraft.required,
                    changed = true,
                    compact = compact,
                    applyTag = "component-param-add",
                    nameTag = "component-param-add-name",
                    typeTag = "component-param-add-type",
                    requiredTag = "component-param-add-required",
                    validationTag = "component-param-validation:new",
                    onNameChange = { drafts.addDrafts[decl.id] = newDraft.copy(name = it) },
                    onTypeChange = { drafts.addDrafts[decl.id] = newDraft.copy(type = it) },
                    onRequiredChange = { drafts.addDrafts[decl.id] = newDraft.copy(required = it) },
                    onApply = { created ->
                        putParams(decl.params + created) {
                            adding = false
                            drafts.addDrafts.remove(decl.id)
                        }
                    },
                    discardTag = "component-param-add-discard",
                    onDiscard = {
                        adding = false
                        drafts.addDrafts.remove(decl.id)
                    },
                )
            }
        }

        for (param in decl.params) {
            val enumType = param.type as? TypeRef.Enum ?: continue
            if (session.document.enums[enumType.id]
                    ?.entries
                    .isNullOrEmpty()
            ) {
                Text(
                    text =
                        "'${param.name.value}': enum '${enumType.id.value}' declares no entries, " +
                            "so there is no seed value and this component stays out of the palette " +
                            "until the enum declares one.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier
                            .padding(top = 8.dp)
                            .testTag("component-param-unseedable:${param.name.value}"),
                )
            }
        }

        if (decl.state.isNotEmpty()) {
            Text(
                text = "State: " + decl.state.joinToString(", ") { it.name },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp).testTag("component-state-list"),
            )
        }
        if (decl.slots.isNotEmpty()) {
            Text(
                text = "Slots: " + decl.slots.joinToString(", ") { it.name.value },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp).testTag("component-slot-list"),
            )
        }
    }
}

/** The collapsed row's caption: human type, required state, and the unsaved mark. */
private fun captionText(
    session: EditorSession,
    param: ParamDecl,
    dirty: Boolean,
): String =
    typeLabel(session, param.type) +
        (if (param.required) " · Required" else " · Optional") +
        (if (dirty) " · Unsaved changes" else "")

/**
 * One parameter as a collapsible row: drag handle, name, human type and required state.
 *
 * Tapping the row expands its editor in place; dragging the handle reorders by whole rows
 * and commits once on release. The overflow menu — always at the trailing end, on this
 * collapsed row and again at the end of the expanded editor's actions row — carries
 * Remove and Move up/down, which is also the keyboard and assistive-technology path to
 * the same reorder.
 *
 * A dirty [draft] (an unsaved edit held by the parent) marks the row, shows in its
 * caption, and blocks Remove/Move/drag with the reason named in the overflow, so an
 * ordered edit can never silently discard work by reordering under it.
 */
@Composable
private fun ParamSectionRow(
    session: EditorSession,
    decl: ComponentDecl,
    param: ParamDecl,
    index: Int,
    expanded: Boolean,
    compact: Boolean,
    draft: ParamDraft?,
    onDraftChange: (ParamDraft) -> Unit,
    onDiscardDraft: () -> Unit,
    onToggle: () -> Unit,
    onApply: (ParamDecl) -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
    onReorderTo: (Int) -> Unit,
    onRefusal: (String?) -> Unit,
) {
    val rowHeight = if (compact) 48.dp else 36.dp
    val density = LocalDensity.current
    val rowHeightPx = with(density) { (if (compact) 56.dp else 44.dp).toPx() }
    var dragOffset: Float by remember(param.name) { mutableFloatStateOf(0f) }
    val dirty: Boolean = draft != null && draft != param.toDraft()
    val blockedReason: String? = if (dirty) "Unsaved changes — Apply or Discard first" else null
    val effective: ParamDraft = draft ?: param.toDraft()
    val overflowMenu: @Composable () -> Unit = {
        ParamOverflowMenu(
            paramName = param.name.value,
            canMoveUp = index > 0,
            canMoveDown = index < decl.params.lastIndex,
            touchTarget = rowHeight,
            blockedReason = blockedReason,
            onRemove = onRemove,
            onMove = onMove,
        )
    }

    ExpandableRow(
        expanded = expanded,
        onToggle = onToggle,
        headerTag = "component-param-row:${param.name.value}",
        modifier =
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = dragOffset },
        header = {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = rowHeight)
                        .padding(horizontal = 4.dp)
                        .testTag("component-param-row:${param.name.value}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DragHandle(
                    description = "Reorder ${param.name.value}",
                    tag = "component-param-drag:${param.name.value}",
                    enabled = !dirty,
                    minHeight = rowHeight,
                    onDelta = { dragOffset += it },
                    onDragStopped = {
                        val steps = (dragOffset / rowHeightPx).roundToInt()
                        dragOffset = 0f
                        if (steps != 0) onReorderTo(index + steps)
                    },
                )
                Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(
                        text = param.name.value,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = captionText(session, param, dirty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (dirty) {
                    UnsavedMark(
                        tag = "component-param-dirty:${param.name.value}",
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                overflowMenu()
            }
        },
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape =
                androidx.compose.foundation.shape
                    .RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            ParamEditor(
                session = session,
                decl = decl,
                existing = param,
                draftName = effective.name,
                draftType = effective.type,
                draftRequired = effective.required,
                changed = dirty,
                compact = compact,
                applyTag = "component-param-apply:${param.name.value}",
                nameTag = "component-param-name:${param.name.value}",
                typeTag = "component-param-type:${param.name.value}",
                requiredTag = "component-param-required:${param.name.value}",
                validationTag = "component-param-validation:${param.name.value}",
                onNameChange = { onDraftChange(effective.copy(name = it)) },
                onTypeChange = { onDraftChange(effective.copy(type = it)) },
                onRequiredChange = { onDraftChange(effective.copy(required = it)) },
                onApply = onApply,
                onDiscard = onDiscardDraft,
                discardTag = "component-param-discard:${param.name.value}",
            )
        }
    }
}

/**
 * Remove and Move for one param, behind its trailing overflow button — the accessible
 * reorder path.
 *
 * With a dirty draft ([blockedReason] non-null) every action is disabled and the menu
 * opens with the reason as its first line, so reordering or removing under an unsaved
 * edit asks nothing and discards nothing silently: the author applies or discards first.
 */
@Composable
private fun ParamOverflowMenu(
    paramName: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    touchTarget: androidx.compose.ui.unit.Dp = 48.dp,
    blockedReason: String? = null,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
) {
    OverflowMenuButton(
        tag = "component-param-overflow:$paramName",
        description = "Param actions for $paramName",
        touchTarget = touchTarget,
    ) { close ->
        if (blockedReason != null) {
            DropdownMenuItem(
                text = { Text(blockedReason) },
                enabled = false,
                onClick = {},
                modifier = Modifier.testTag("component-param-dirty-block:$paramName"),
            )
        }
        DropdownMenuItem(
            text = { Text("Remove parameter", color = MaterialTheme.colorScheme.error) },
            enabled = blockedReason == null,
            onClick = {
                close()
                onRemove()
            },
            modifier = Modifier.testTag("component-param-remove:$paramName"),
        )
        DropdownMenuItem(
            text = { Text("Move up") },
            enabled = blockedReason == null && canMoveUp,
            onClick = {
                close()
                onMove(-1)
            },
            modifier = Modifier.testTag("component-param-up:$paramName"),
        )
        DropdownMenuItem(
            text = { Text("Move down") },
            enabled = blockedReason == null && canMoveDown,
            onClick = {
                close()
                onMove(1)
            },
            modifier = Modifier.testTag("component-param-down:$paramName"),
        )
    }
}

/**
 * The in-place editor for one param (or the new-param draft when [existing] is null).
 *
 * Drafts are local: Discard restores them, Apply writes the whole declaration once
 * through the callback and collapses on success. Apply is the surface's one primary
 * button and renders only while the draft differs from the declaration; its row is the
 * editor's only actions row, with overflow (existing params only) at its left edge.
 */
@Composable
private fun ParamEditor(
    session: EditorSession,
    decl: ComponentDecl,
    existing: ParamDecl?,
    draftName: String,
    draftType: TypeRef,
    draftRequired: Boolean,
    changed: Boolean,
    compact: Boolean,
    applyTag: String,
    nameTag: String,
    typeTag: String,
    requiredTag: String,
    validationTag: String,
    onNameChange: (String) -> Unit,
    onTypeChange: (TypeRef) -> Unit,
    onRequiredChange: (Boolean) -> Unit,
    onApply: (ParamDecl) -> Unit,
    onDiscard: () -> Unit,
    discardTag: String,
) {
    val rowHeight = if (compact) 48.dp else 36.dp
    val buttonHeight = if (compact) 48.dp else 40.dp
    val problem: String? = paramNameProblem(decl, existing, draftName)
    val constructed: ParamName? = runCatching { ParamName(draftName) }.getOrNull()
    val showProblem: Boolean = problem != null && changed

    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text("Name", style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = draftName,
            onValueChange = onNameChange,
            label = { Text("Param name") },
            singleLine = true,
            isError = showProblem,
            supportingText =
                if (showProblem) {
                    {
                        Text(
                            text = problem,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag(validationTag),
                        )
                    }
                } else {
                    null
                },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag(nameTag),
        )
        Text(
            text = "Type",
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 12.dp),
        )
        TypePicker(
            session = session,
            current = draftType,
            onType = onTypeChange,
            tag = typeTag,
            compact = compact,
        )
        SwitchRow(
            label = "Required",
            consequence =
                if (draftRequired) {
                    "Instances must provide a value"
                } else {
                    "Instances may omit this value"
                },
            checked = draftRequired,
            onCheckedChange = onRequiredChange,
            switchTag = requiredTag,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.weight(1f))
            if (changed) {
                TextButton(
                    onClick = onDiscard,
                    modifier =
                        Modifier
                            .heightIn(min = buttonHeight)
                            .testTag(discardTag),
                ) {
                    Text("Discard")
                }
                Button(
                    onClick = {
                        if (constructed != null) {
                            onApply(ParamDecl(constructed, draftType, draftRequired))
                        }
                    },
                    enabled = problem == null && constructed != null,
                    modifier = Modifier.heightIn(min = buttonHeight).testTag(applyTag),
                ) {
                    Text("Apply")
                }
            }
        }
    }
}

/** One param's unsaved edit, held by the declaration editor across row collapse. */
internal data class ParamDraft(
    val name: String,
    val type: TypeRef,
    val required: Boolean,
)

private fun ParamDecl.toDraft(): ParamDraft = ParamDraft(name.value, type, required)

/** Why [draft] cannot name a param of [decl] right now, or null when it can. */
private fun paramNameProblem(
    decl: ComponentDecl,
    existing: ParamDecl?,
    draft: String,
): String? =
    when {
        draft.isEmpty() -> {
            "Enter a name."
        }

        !PARAM_NAME.matches(draft) -> {
            "'$draft' is not a valid param name"
        }

        decl.params.any { it.name.value == draft && it.name != existing?.name } -> {
            "A param named '$draft' already exists."
        }

        else -> {
            null
        }
    }

/** The scalar types a param may take, plus one entry per enum the document declares. */
@Composable
private fun TypePicker(
    session: EditorSession,
    current: TypeRef,
    onType: (TypeRef) -> Unit,
    tag: String,
    compact: Boolean,
) {
    val choices: List<TypeRef> =
        remember(session.document.enums, current) {
            val scalars: List<TypeRef> =
                listOf(
                    TypeRef.Str,
                    TypeRef.Int32,
                    TypeRef.Int64,
                    TypeRef.Float32,
                    TypeRef.Bool,
                    TypeRef.Dp,
                    TypeRef.Sp,
                    TypeRef.Color,
                    TypeRef.Url,
                )
            val enums: List<TypeRef> =
                session.document.enums.keys
                    .sortedBy { it.value }
                    .map { TypeRef.Enum(it) }
            val all: List<TypeRef> = scalars + enums
            if (current in all) all else listOf(current) + all
        }
    DropdownField(
        value = current,
        label = { typeLabel(session, it) },
        options = choices,
        onSelect = onType,
        tag = tag,
        compact = compact,
    )
}

private fun typeLabel(
    session: EditorSession,
    type: TypeRef,
): String =
    when (type) {
        TypeRef.Str -> "String"
        TypeRef.Int32 -> "Int"
        TypeRef.Int64 -> "Long"
        TypeRef.Float32 -> "Float"
        TypeRef.Float64 -> "Double"
        TypeRef.Bool -> "Boolean"
        TypeRef.Dp -> "Dp"
        TypeRef.Sp -> "Sp"
        TypeRef.Color -> "Color"
        TypeRef.Url -> "Url"
        is TypeRef.Enum -> session.document.enums[type.id]?.name ?: type.id.value
        is TypeRef.Nullable -> typeLabel(session, type.inner)
        else -> type.serialTag
    }

/** Runs [onOk] on success; on refusal, puts the planner's sentences where [onRefusal] shows them. */
private fun reportInto(
    result: CommandResult,
    onRefusal: (String?) -> Unit,
    onOk: () -> Unit,
) {
    when (result) {
        is CommandResult.Ok -> {
            onRefusal(null)
            onOk()
        }

        is CommandResult.Rejected -> {
            onRefusal(result.reasons.joinToString("\n") { it.message })
        }
    }
}

/** The name shape a component declaration requires: a Kotlin identifier. */
private val COMPONENT_NAME: Regex = Regex("[A-Za-z][A-Za-z0-9_]*")

/** The name shape a param requires. */
private val PARAM_NAME: Regex = Regex("[A-Za-z_][A-Za-z0-9_]*")
