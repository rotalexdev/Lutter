package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.ParamDecl
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.type.TypeRef

/**
 * The component declarations themselves, authored without leaving the editor.
 *
 * Every edit here is the whole declaration written back through the validated
 * `PutComponent` command — a param added, renamed, retyped, removed, reordered or made
 * required is one command and one undo step, and the planner's refusals (a bound param
 * removed, a read param retyped, a required param tightened over an omitting instance)
 * come back by name under the list rather than landing silently. Renaming the declaration
 * itself and deleting it are refused while instances stand, for the reason the session
 * states beside the button. Declared state is listed, not edited: the record write
 * preserves it verbatim, and authoring state entries is a surface of its own.
 *
 * Param defaults do not exist in this model — a param carries a name, a type and a
 * required flag — so an instance of a required param must bind it, and the palette
 * template invents that first value the way it does for any required property.
 */
@Composable
internal fun ComponentEditorDialog(
    session: EditorSession,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = {},
        text = { ComponentEditorContent(session, onDismiss) },
    )
}

/**
 * The components dialog's whole content: title, declarations, the selected declaration's
 * editor, refusals, and its Close button — rendered inside the production dialog and,
 * unchanged, inside a sized host by the golden tests.
 */
@Composable
internal fun ComponentEditorContent(
    session: EditorSession,
    onDismiss: () -> Unit,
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

    Column {
        Text(
            text = "Components",
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(bottom = 16.dp),
        )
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
                            .heightIn(min = 48.dp)
                            .border(
                                width = if (decl.id == selected?.id) 1.dp else 0.dp,
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(8.dp),
                            ).clickable { selectedId = decl.id }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("component-row:${decl.id.value}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(decl.name, style = MaterialTheme.typography.bodyLarge)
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
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp).testTag("component-editor-close"),
            ) {
                Text("Close")
            }
        }
    }
}

@Composable
private fun DeclarationEditor(
    session: EditorSession,
    decl: ComponentDecl,
    onRefusal: (String?) -> Unit,
    onRenamed: (ComponentDeclId) -> Unit,
    onDeleted: () -> Unit,
) {
    val instances: Int = session.instancesOf(decl.id).size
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

    Column(modifier = Modifier.padding(top = 12.dp)) {
        Text("Declaration", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = nameDraft,
            onValueChange = { nameDraft = it },
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("component-name-field"),
        )
        if (nameProblem != null) {
            Text(
                text = nameProblem,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (instances > 0) {
            Text(
                text =
                    "This component has $instances instance(s): deleting its instances first is required " +
                        "before it can be renamed or deleted, because no edit here retypes an instance.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp).testTag("component-in-use-note"),
            )
        }
        Row(modifier = Modifier.padding(top = 8.dp)) {
            Button(
                onClick = {
                    reportInto(session.renameComponentDecl(decl.id, nameDraft), onRefusal) {
                        onRenamed(ComponentDeclId(nameDraft))
                    }
                },
                enabled = nameDraft != decl.name && nameProblem == null && instances == 0,
                modifier = Modifier.heightIn(min = 48.dp).testTag("component-rename"),
            ) {
                Text("Rename")
            }
            TextButton(
                onClick = {
                    reportInto(session.removeComponent(decl.id), onRefusal) { onDeleted() }
                },
                enabled = instances == 0,
                modifier =
                    Modifier
                        .padding(start = 8.dp)
                        .heightIn(min = 48.dp)
                        .testTag("component-delete"),
            ) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }

        Text(
            text = "Parameters",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 16.dp),
        )
        decl.params.forEachIndexed { index, param ->
            ParamRow(
                session = session,
                decl = decl,
                param = param,
                canMoveUp = index > 0,
                canMoveDown = index < decl.params.lastIndex,
                onRefusal = onRefusal,
            )
        }
        AddParamRow(session = session, decl = decl, onRefusal = onRefusal)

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

@Composable
private fun ParamRow(
    session: EditorSession,
    decl: ComponentDecl,
    param: ParamDecl,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onRefusal: (String?) -> Unit,
) {
    var draftName: String by remember(decl.id, param.name.value, param.type, param.required) {
        mutableStateOf(param.name.value)
    }
    var draftType: TypeRef by remember(decl.id, param.name.value, param.type) {
        mutableStateOf(param.type)
    }
    var draftRequired: Boolean by remember(decl.id, param.name.value, param.required) {
        mutableStateOf(param.required)
    }
    val changed: Boolean =
        draftName != param.name.value || draftType != param.type || draftRequired != param.required
    val nameValid: Boolean = PARAM_NAME.matches(draftName)

    fun put(params: List<ParamDecl>) {
        reportInto(session.putComponent(decl.copy(params = params)), onRefusal) {}
    }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(8.dp),
                ).padding(8.dp),
    ) {
        OutlinedTextField(
            value = draftName,
            onValueChange = { draftName = it },
            label = { Text("Param name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("component-param-name:${param.name.value}"),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            TypePicker(
                session = session,
                current = draftType,
                onType = { draftType = it },
                tag = "component-param-type:${param.name.value}",
            )
            Text(
                text = "Required",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 12.dp),
            )
            Switch(
                checked = draftRequired,
                onCheckedChange = { draftRequired = it },
                modifier = Modifier.testTag("component-param-required:${param.name.value}"),
            )
        }
        Row(modifier = Modifier.padding(top = 8.dp)) {
            Button(
                onClick = {
                    val newName: ParamName? = runCatching { ParamName(draftName) }.getOrNull()
                    if (newName == null) {
                        onRefusal("'$draftName' is not a valid param name")
                    } else {
                        put(
                            decl.params.map { existing ->
                                if (existing.name == param.name) {
                                    ParamDecl(newName, draftType, draftRequired)
                                } else {
                                    existing
                                }
                            },
                        )
                    }
                },
                enabled = changed && nameValid,
                modifier = Modifier.heightIn(min = 48.dp).testTag("component-param-apply:${param.name.value}"),
            ) {
                Text("Apply")
            }
            TextButton(
                onClick = { put(decl.params.filterNot { it.name == param.name }) },
                modifier =
                    Modifier
                        .heightIn(min = 48.dp)
                        .padding(start = 8.dp)
                        .testTag("component-param-remove:${param.name.value}"),
            ) {
                Text("Remove", color = MaterialTheme.colorScheme.error)
            }
        }
        Row(modifier = Modifier.padding(top = 4.dp)) {
            TextButton(
                onClick = {
                    val params = decl.params.toMutableList()
                    val at = params.indexOfFirst { it.name == param.name }
                    if (at > 0) {
                        params.removeAt(at)
                        params.add(at - 1, param)
                        put(params)
                    }
                },
                enabled = canMoveUp,
                modifier = Modifier.heightIn(min = 48.dp).testTag("component-param-up:${param.name.value}"),
            ) {
                Text("Move up")
            }
            TextButton(
                onClick = {
                    val params = decl.params.toMutableList()
                    val at = params.indexOfFirst { it.name == param.name }
                    if (at in 0 until params.lastIndex) {
                        params.removeAt(at)
                        params.add(at + 1, param)
                        put(params)
                    }
                },
                enabled = canMoveDown,
                modifier =
                    Modifier
                        .heightIn(min = 48.dp)
                        .padding(start = 8.dp)
                        .testTag("component-param-down:${param.name.value}"),
            ) {
                Text("Move down")
            }
        }
    }
}

@Composable
private fun AddParamRow(
    session: EditorSession,
    decl: ComponentDecl,
    onRefusal: (String?) -> Unit,
) {
    var draftName: String by remember(decl.id, decl.params) { mutableStateOf("") }
    var draftType: TypeRef by remember(decl.id) { mutableStateOf(TypeRef.Str) }
    var draftRequired: Boolean by remember(decl.id) { mutableStateOf(true) }

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = RoundedCornerShape(8.dp),
                ).padding(8.dp),
    ) {
        OutlinedTextField(
            value = draftName,
            onValueChange = { draftName = it },
            label = { Text("New param name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("component-param-add-name"),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            TypePicker(
                session = session,
                current = draftType,
                onType = { draftType = it },
                tag = "component-param-add-type",
            )
            Text(
                text = "Required",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 12.dp),
            )
            Switch(
                checked = draftRequired,
                onCheckedChange = { draftRequired = it },
                modifier = Modifier.testTag("component-param-add-required"),
            )
        }
        Button(
            onClick = {
                val newName: ParamName? = runCatching { ParamName(draftName) }.getOrNull()
                if (newName == null) {
                    onRefusal("'$draftName' is not a valid param name")
                } else {
                    reportInto(
                        session.putComponent(
                            decl.copy(params = decl.params + ParamDecl(newName, draftType, draftRequired)),
                        ),
                        onRefusal,
                    ) {
                        draftName = ""
                    }
                }
            },
            enabled = PARAM_NAME.matches(draftName),
            modifier =
                Modifier
                    .padding(top = 8.dp)
                    .heightIn(min = 48.dp)
                    .testTag("component-param-add"),
        ) {
            Text("Add param")
        }
    }
}

/** The scalar types a param may take, plus one entry per enum the document declares. */
@Composable
private fun TypePicker(
    session: EditorSession,
    current: TypeRef,
    onType: (TypeRef) -> Unit,
    tag: String,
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
    Box {
        TextButton(
            onClick = { open = true },
            modifier = Modifier.heightIn(min = 48.dp).testTag(tag),
        ) {
            Text(typeLabel(current))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(typeLabel(choice)) },
                    onClick = {
                        open = false
                        onType(choice)
                    },
                    modifier = Modifier.testTag("$tag:${typeLabel(choice)}"),
                )
            }
        }
    }
}

private fun typeLabel(type: TypeRef): String =
    when (type) {
        is TypeRef.Enum -> "enum:${type.id.value}"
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
