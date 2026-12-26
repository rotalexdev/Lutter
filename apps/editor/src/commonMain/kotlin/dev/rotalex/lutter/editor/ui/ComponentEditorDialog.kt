package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.type.TypeRef
import kotlinx.coroutines.launch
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
    if (compact) {
        val sheetState =
            rememberBottomSheetState(
                initialValue = androidx.compose.material3.SheetValue.Expanded,
                enabledValues =
                    setOf(
                        androidx.compose.material3.SheetValue.Hidden,
                        androidx.compose.material3.SheetValue.Expanded,
                    ),
            )
        val scope = rememberCoroutineScope()
        ModalBottomSheet(
            onDismissRequest = {
                scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
            },
            sheetState = sheetState,
            dragHandle = null,
            modifier = Modifier.testTag("component-editor-sheet"),
        ) {
            ComponentEditorContent(session, onDismiss, compact = true)
        }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            confirmButton = {},
            dismissButton = {},
            text = { ComponentEditorContent(session, onDismiss, compact = false) },
        )
    }
}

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
                    text = selected?.name ?: "Components",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text =
                        if (selected == null) {
                            "No components declared"
                        } else {
                            val instances = session.instancesOf(selected.id).size
                            if (compact) {
                                "${selected.params.size} param(s) · $instances instance(s)"
                            } else {
                                "Component · ${selected.params.size} param(s) · $instances instance(s)"
                            }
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
                    onRefusal = { refusal = it },
                    onRenamed = { newId -> selectedId = newId },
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
    var adding: Boolean by remember(decl.id) { mutableStateOf(false) }

    /**
     * Unsaved param drafts keyed by the param's declared name, held here rather than in
     * the row editor so collapsing or expanding any row keeps them: a draft survives
     * until its own Apply writes it or its own Discard drops it, and the row carrying
     * one is marked (and its Remove/Move/drag blocked) while it stands.
     */
    var drafts: Map<String, ParamDraft> by remember(decl.id) { mutableStateOf(emptyMap()) }
    var newDraft: ParamDraft by remember(decl.id) { mutableStateOf(ParamDraft("", TypeRef.Str, true)) }
    var noteExpanded: Boolean by remember(decl.id) { mutableStateOf(false) }

    fun storeDraft(
        param: ParamDecl,
        draft: ParamDraft,
    ) {
        drafts =
            if (draft == param.toDraft()) {
                drafts - param.name.value
            } else {
                drafts + (param.name.value to draft)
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
        if (nameProblem != null) {
            Text(
                text = nameProblem,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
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
                    draft = drafts[param.name.value],
                    onDraftChange = { changed -> storeDraft(param, changed) },
                    onDiscardDraft = { drafts = drafts - param.name.value },
                    onApply = { edited ->
                        putParams(decl.params.map { if (it.name == param.name) edited else it }) {
                            drafts = drafts - param.name.value
                            expandedName = null
                        }
                    },
                    onRemove = {
                        putParams(decl.params.filterNot { it.name == param.name }) {
                            drafts = drafts - param.name.value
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
                    onNameChange = { newDraft = newDraft.copy(name = it) },
                    onTypeChange = { newDraft = newDraft.copy(type = it) },
                    onRequiredChange = { newDraft = newDraft.copy(required = it) },
                    onApply = { created ->
                        putParams(decl.params + created) {
                            adding = false
                            newDraft = ParamDraft("", TypeRef.Str, true)
                        }
                    },
                    discardTag = "component-param-add-discard",
                    onDiscard = {
                        adding = false
                        newDraft = ParamDraft("", TypeRef.Str, true)
                    },
                    onOverflow = null,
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
 * and commits once on release. The overflow menu — on this collapsed row and again inside
 * the expanded editor — carries Remove and Move up/down, which is also the keyboard and
 * assistive-technology path to the same reorder.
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

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = dragOffset },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = rowHeight)
                    .clickable { onToggle() }
                    .padding(horizontal = 4.dp)
                    .testTag("component-param-row:${param.name.value}"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .heightIn(min = rowHeight)
                        .draggable(
                            orientation = Orientation.Vertical,
                            state =
                                rememberDraggableState { delta -> dragOffset += delta },
                            enabled = !dirty,
                            onDragStopped = {
                                val steps = (dragOffset / rowHeightPx).roundToInt()
                                dragOffset = 0f
                                if (steps != 0) onReorderTo(index + steps)
                            },
                        ).testTag("component-param-drag:${param.name.value}"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Menu,
                    contentDescription = "Reorder ${param.name.value}",
                    modifier = Modifier.graphicsLayer { rotationZ = 90f },
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                Text(
                    text = param.name.value,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text =
                        captionText(session, param, dirty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (dirty) {
                Box(
                    modifier =
                        Modifier
                            .padding(end = 8.dp)
                            .size(8.dp)
                            .background(
                                MaterialTheme.colorScheme.tertiary,
                                androidx.compose.foundation.shape.CircleShape,
                            ).semantics { contentDescription = "Unsaved changes" }
                            .testTag("component-param-dirty:${param.name.value}"),
                )
            }
            if (!expanded) {
                ParamOverflowMenu(
                    paramName = param.name.value,
                    canMoveUp = index > 0,
                    canMoveDown = index < decl.params.lastIndex,
                    blockedReason = blockedReason,
                    onRemove = onRemove,
                    onMove = onMove,
                )
            }
            Icon(
                if (expanded) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (expanded) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape =
                    androidx.compose.foundation.shape
                        .RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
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
                    onOverflow = {
                        ParamOverflowMenu(
                            paramName = param.name.value,
                            canMoveUp = index > 0,
                            canMoveDown = index < decl.params.lastIndex,
                            blockedReason = blockedReason,
                            onRemove = onRemove,
                            onMove = onMove,
                        )
                    },
                )
            }
        }
    }
}

/**
 * Remove and Move for one param, behind its overflow button — the accessible reorder path.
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
    blockedReason: String? = null,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
) {
    var open: Boolean by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { open = true },
            modifier = Modifier.testTag("component-param-overflow:$paramName"),
        ) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Param actions for $paramName")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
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
                    open = false
                    onRemove()
                },
                modifier = Modifier.testTag("component-param-remove:$paramName"),
            )
            DropdownMenuItem(
                text = { Text("Move up") },
                enabled = blockedReason == null && canMoveUp,
                onClick = {
                    open = false
                    onMove(-1)
                },
                modifier = Modifier.testTag("component-param-up:$paramName"),
            )
            DropdownMenuItem(
                text = { Text("Move down") },
                enabled = blockedReason == null && canMoveDown,
                onClick = {
                    open = false
                    onMove(1)
                },
                modifier = Modifier.testTag("component-param-down:$paramName"),
            )
        }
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
    onOverflow: (@Composable () -> Unit)?,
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
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag(nameTag),
        )
        if (showProblem) {
            Text(
                text = problem,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp).testTag(validationTag),
            )
        }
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
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Required", style = MaterialTheme.typography.bodyLarge)
                Text(
                    text =
                        if (draftRequired) {
                            "Instances must provide a value"
                        } else {
                            "Instances may omit this value"
                        },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = draftRequired,
                onCheckedChange = onRequiredChange,
                modifier = Modifier.testTag(requiredTag),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onOverflow != null) onOverflow()
            if (changed) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.End,
                ) {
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
}

/** One param's unsaved edit, held by the declaration editor across row collapse. */
private data class ParamDraft(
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
    var open: Boolean by remember { mutableStateOf(false) }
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
    Box(modifier = Modifier.fillMaxWidth()) {
        TextButton(
            onClick = { open = true },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (compact) 48.dp else 40.dp)
                    .testTag(tag),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = typeLabel(session, current),
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(typeLabel(session, choice)) },
                    onClick = {
                        open = false
                        onType(choice)
                    },
                    modifier = Modifier.testTag("$tag:${typeLabel(session, choice)}"),
                )
            }
        }
    }
}

/** The human name of a param type: `String`, never `str`; an enum by its declared name. */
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
