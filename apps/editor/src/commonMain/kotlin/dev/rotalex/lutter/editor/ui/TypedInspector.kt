package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editor.IconOption
import dev.rotalex.lutter.editor.PropertyEdit
import dev.rotalex.lutter.editor.PropertyRow
import dev.rotalex.lutter.editor.PropertyRowState
import dev.rotalex.lutter.editor.PropertyText
import dev.rotalex.lutter.editor.PropertyWrite
import dev.rotalex.lutter.editor.isCompatibleWith
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.toCompose
import dev.rotalex.lutter.schema.component.EditorHints
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * One property row rendered from its model row: chrome (label, type, state chip, doc, row menu)
 * plus exactly one typed control chosen by the resolved hint, committing through the callbacks
 * the caller supplies. The text field ([EditableField]) remains the expression editor.
 */
@Composable
internal fun TypedRowField(
    row: PropertyRow,
    commitValue: (PropertyValue?) -> PropertyWrite,
    commitText: (String) -> PropertyWrite,
    pickResource: (ResourceId) -> PropertyWrite,
    clearSibling: (PropertyKey) -> PropertyWrite,
    modifier: Modifier = Modifier,
    rootTag: String = "inspector:${row.key.value}",
    colorSwatches: List<Pair<String, Value.Color>> = emptyList(),
    tagPrefix: String = "inspector",
    commitClearing: (PropertyValue?, List<PropertyKey>) -> PropertyWrite =
        { value, _ -> commitValue(value) },
    commitResourceClearing: (ResourceId, List<PropertyKey>) -> PropertyWrite =
        { id, _ -> pickResource(id) },
) {
    val effectiveTagPrefix =
        if (rootTag != "inspector:${row.key.value}") {
            rootTag.removeSuffix(":" + row.key.value)
        } else {
            tagPrefix
        }
    val theme = MaterialTheme.colorScheme
    var refusal by remember(row.key) { mutableStateOf<String?>(null) }
    var menuOpen by remember(row.key) { mutableStateOf(false) }
    var replacing by remember(row.key) { mutableStateOf(false) }
    var expressionForced by remember(row.key) { mutableStateOf(false) }
    var pendingConflict by remember(row.key) { mutableStateOf<PropertyValue?>(null) }
    var pendingWrite by remember(row.key) { mutableStateOf<((List<PropertyKey>) -> PropertyWrite)?>(null) }

    fun report(write: PropertyWrite) {
        refusal =
            when (write) {
                is PropertyWrite.Unparseable -> {
                    write.message
                }

                is PropertyWrite.Refused -> {
                    write.reasons.takeIf { it.isNotEmpty() }?.joinToString("; ") { it.message }
                        ?: "The editor refused this edit."
                }

                is PropertyWrite.Applied -> {
                    null
                }
            }
    }

    fun explicitLiteral(): Value? = (row.state as? PropertyRowState.Literal)?.value

    fun commitWithConflicts(
        propertyValue: PropertyValue?,
        write: (List<PropertyKey>) -> PropertyWrite,
    ) {
        if (propertyValue is PropertyValue.Const) {
            val current = explicitLiteral()
            if (current != null && current == propertyValue.value) return
        }
        if (propertyValue != null && row.presentConflicts.isNotEmpty()) {
            pendingConflict = propertyValue
            pendingWrite = write
            return
        }
        report(write(emptyList()))
    }

    fun tryCommit(value: Value?) {
        val propertyValue = value?.let { PropertyValue.Const(it) }
        commitWithConflicts(propertyValue) { clear ->
            if (clear.isEmpty()) commitValue(propertyValue) else commitClearing(propertyValue, clear)
        }
    }

    /**
     * The expression editor's commit, held to the same exclusion rule as the typed controls:
     * a literal or a computed value that conflicts with a present sibling opens the same
     * clear-and-set prompt instead of writing silently. A bare entry name for an enum row is
     * the enum literal it spells, written as the enum variant. Nothing is dispatched while
     * the prompt is open, and declining it writes nothing.
     */
    fun commitExpression(text: String): PropertyWrite {
        val parsedValue = (PropertyText.apply(text) as? PropertyEdit.Value)?.value
        val literalValue = (parsedValue as? PropertyValue.Const)?.value
        val spelledName = text.trim()
        val enumValue =
            spelledName
                .takeIf { it.matches(Regex("[A-Za-z_][A-Za-z0-9_]*")) }
                ?.takeIf { spelled ->
                    ((row.type as? TypeRef.Nullable)?.inner ?: row.type) is TypeRef.Enum &&
                        row.enumOptions.any { it.name == spelled }
                }?.let { Value.Enum(it) }
        val effective = enumValue ?: literalValue
        val propValue: PropertyValue? = enumValue?.let { PropertyValue.Const(it) } ?: parsedValue
        val alreadyLiteral = effective != null && explicitLiteral() == effective
        if (propValue != null && row.presentConflicts.isNotEmpty() && !alreadyLiteral) {
            pendingConflict = propValue
            pendingWrite = { clear ->
                if (clear.isEmpty() && enumValue == null) {
                    commitText(text)
                } else {
                    commitClearing(propValue, clear)
                }
            }
            return PropertyWrite.Refused(emptyList())
        }
        if (enumValue != null) {
            return commitClearing(PropertyValue.Const(enumValue), emptyList())
        }
        return commitText(text)
    }

    val showExpression =
        expressionForced ||
            (row.state is PropertyRowState.Computed && !replacing) ||
            row.hint is EditorHints.Expression ||
            (row.hint != EditorHints.None && !row.hint.isCompatibleWith(row.type, row.resourceKind))
    val isRequiredAbsent = row.required && row.state is PropertyRowState.AbsentNoDefault

    Column(
        modifier.testTag(rootTag),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.key.value + if (row.required) " *" else "",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                row.typeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = theme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(stateChip(row.state), style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant)
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier = Modifier.size(48.dp).testTag("$effectiveTagPrefix-menu:${row.key.value}"),
                ) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Row actions for ${row.key.value}")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (row.bindable && !showExpression) {
                        DropdownMenuItem(
                            text = { Text("Edit as expression") },
                            onClick = {
                                menuOpen = false
                                replacing = false
                                expressionForced = true
                            },
                        )
                    }
                    if (row.state is PropertyRowState.Computed) {
                        DropdownMenuItem(
                            text = { Text("Replace with value") },
                            onClick = {
                                menuOpen = false
                                replacing = true
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(if (row.required) "Clear (required)" else "Clear") },
                        enabled =
                            !row.required &&
                                row.state !is PropertyRowState.AbsentNoDefault &&
                                row.state !is PropertyRowState.AbsentDefault,
                        onClick = {
                            menuOpen = false
                            report(commitValue(null))
                        },
                    )
                    if (!row.required && row.defaultValue != null && row.state !is PropertyRowState.AbsentDefault) {
                        DropdownMenuItem(
                            text = { Text("Reset to default") },
                            onClick = {
                                menuOpen = false
                                report(commitValue(null))
                            },
                        )
                    }
                }
            }
        }
        if (row.doc.isNotBlank()) {
            Text(row.doc, style = MaterialTheme.typography.bodySmall, color = theme.onSurfaceVariant)
        }
        if (row.hint != EditorHints.None &&
            !row.hint.isCompatibleWith(row.type, row.resourceKind) &&
            showExpression
        ) {
            Text(
                "The ${row.hint::class.simpleName} hint does not fit ${row.typeLabel}; the expression editor is shown instead.",
                style = MaterialTheme.typography.labelSmall,
                color = theme.error,
            )
        }
        if (row.state is PropertyRowState.AbsentDefault && !showExpression) {
            Text(
                "Showing the spec default; committing writes an explicit value.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            )
        }
        if (isRequiredAbsent) {
            Text(
                "Required value is missing.",
                style = MaterialTheme.typography.labelSmall,
                color = theme.error,
            )
        }
        val computedState = row.state as? PropertyRowState.Computed
        if (computedState != null && !row.bindable && !replacing) {
            Text(
                computedState.expressionText,
                style = MaterialTheme.typography.bodySmall,
                color = theme.onSurfaceVariant,
            )
        }
        if (showExpression) {
            EditableField(row, "$rootTag-control:${row.key.value}") { text -> commitExpression(text) }
            if (expressionForced && row.state !is PropertyRowState.Computed) {
                TextButton(onClick = { expressionForced = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Back to typed control")
                }
            }
        } else {
            TypedControl(
                row = row,
                onCommit = { value -> tryCommit(value) },
                tagPrefix = effectiveTagPrefix,
                onPickResource = { id ->
                    if (row.selectedResourceId != id.value) {
                        commitWithConflicts(
                            PropertyValue.Const(
                                Value.Ref(dev.rotalex.lutter.model.type.RefKind.Resource, id.value),
                            ),
                        ) { clear ->
                            if (clear.isEmpty()) pickResource(id) else commitResourceClearing(id, clear)
                        }
                    }
                },
                onRefusal = { refusal = it },
                colorSwatches = colorSwatches,
            )
        }
        if (pendingConflict != null) {
            val others = row.presentConflicts
            Text(
                "'${row.key.value}' cannot be set while ${others.joinToString(", ") { "'${it.value}'" }} is set.",
                style = MaterialTheme.typography.labelSmall,
                color = theme.error,
            )
            OutlinedButton(
                onClick = {
                    val write = pendingWrite
                    val conflicts = row.presentConflicts
                    val pending = pendingConflict
                    pendingConflict = null
                    pendingWrite = null
                    report(write?.invoke(conflicts) ?: commitClearing(pending, conflicts))
                },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Clear ${others.joinToString(", ") { it.value }} and set")
            }
            TextButton(onClick = {
                pendingConflict = null
                pendingWrite = null
            }, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("Cancel")
            }
        }
        refusal?.let {
            Text(it, color = theme.error, style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun stateChip(state: PropertyRowState): String =
    when (state) {
        is PropertyRowState.AbsentDefault -> "Default"
        is PropertyRowState.AbsentNoDefault -> "None"
        is PropertyRowState.ExplicitNull -> "None (set)"
        is PropertyRowState.Literal -> "Set"
        is PropertyRowState.Computed -> "Expression"
        is PropertyRowState.ResourceRef -> "Resource"
    }

@Composable
internal fun TypedControl(
    row: PropertyRow,
    onCommit: (Value?) -> Unit,
    onPickResource: (ResourceId) -> Unit,
    onRefusal: (String?) -> Unit,
    colorSwatches: List<Pair<String, Value.Color>> = emptyList(),
    tagPrefix: String = "inspector",
) {
    if (row.resourceKind != null) {
        ResourceModeControl(
            row = row,
            onCommit = onCommit,
            onPickResource = onPickResource,
            onRefusal = onRefusal,
            colorSwatches = colorSwatches,
            tagPrefix = tagPrefix,
        )
        return
    }
    TypedKindControl(row, onCommit, onPickResource, onRefusal, colorSwatches, tagPrefix)
}

@Composable
internal fun TypedKindControl(
    row: PropertyRow,
    onCommit: (Value?) -> Unit,
    onPickResource: (ResourceId) -> Unit,
    onRefusal: (String?) -> Unit,
    colorSwatches: List<Pair<String, Value.Color>> = emptyList(),
    tagPrefix: String = "inspector",
) {
    val hint = row.hint
    when {
        hint is EditorHints.Toggle -> {
            ToggleControl(row, onCommit, tagPrefix)
        }

        hint is EditorHints.Choice -> {
            ChoiceControl(row, hint, onCommit, tagPrefix)
        }

        hint is EditorHints.Numeric -> {
            NumericControl(row, hint, onCommit, onRefusal, tagPrefix)
        }

        hint is EditorHints.Text -> {
            TextControl(row, hint, onCommit, onRefusal, tagPrefix)
        }

        hint is EditorHints.Color -> {
            ColorControl(row, hint, onCommit, onRefusal, colorSwatches, tagPrefix)
        }

        hint is EditorHints.IconPicker -> {
            IconPickerControl(row, onCommit, onPickResource, tagPrefix)
        }

        hint is EditorHints.TokenPicker -> {
            TokenPickerControl(row, onCommit, tagPrefix)
        }

        hint is EditorHints.StringList -> {
            StringListControl(row, onCommit, tagPrefix)
        }

        hint is EditorHints.ResourcePicker -> {
            TextControl(row, EditorHints.Text(), onCommit, onRefusal, tagPrefix)
        }

        (row.type as? TypeRef.Nullable)?.inner is TypeRef.Dimension || row.type is TypeRef.Dimension -> {
            Text("Not yet supported for ${row.typeLabel}.", style = MaterialTheme.typography.bodySmall)
        }

        else -> {
            TextControl(row, EditorHints.Text(), onCommit, onRefusal, tagPrefix)
        }
    }
}

@Composable
private fun ToggleControl(
    row: PropertyRow,
    onCommit: (Value?) -> Unit,
    tagPrefix: String = "inspector",
) {
    val effectiveBool =
        when (val state = row.state) {
            is PropertyRowState.Literal -> (state.value as? Value.Bool)?.v ?: false
            is PropertyRowState.AbsentDefault -> (state.value as? Value.Bool)?.v ?: false
            else -> false
        }
    if ((row.type as? TypeRef.Nullable) != null) {
        val selected =
            when (val state = row.state) {
                is PropertyRowState.AbsentDefault, is PropertyRowState.AbsentNoDefault -> {
                    0
                }

                is PropertyRowState.Literal -> {
                    if (state.value == Value.Bool(true)) {
                        1
                    } else {
                        2
                    }
                }

                else -> {
                    -1
                }
            }
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            listOf("Default", "On", "Off").forEachIndexed { index, label ->
                SegmentedButton(
                    selected = selected == index,
                    enabled = !(index == 0 && row.required),
                    onClick = {
                        if (index == 0 && row.required) return@SegmentedButton
                        onCommit(
                            when (index) {
                                0 -> null
                                1 -> Value.Bool(true)
                                else -> Value.Bool(false)
                            },
                        )
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 3),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(label)
                }
            }
        }
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(
            checked = effectiveBool,
            onCheckedChange = { onCommit(Value.Bool(it)) },
            modifier = Modifier.size(48.dp).testTag("$tagPrefix-control:${row.key.value}"),
        )
        Spacer(Modifier.width(8.dp))
        Text(if (effectiveBool) "On" else "Off")
    }
}

@Composable
private fun ChoiceControl(
    row: PropertyRow,
    hint: EditorHints.Choice,
    onCommit: (Value?) -> Unit,
    tagPrefix: String = "inspector",
) {
    val current = currentLiteralText(row)
    when (hint.presentation) {
        EditorHints.Choice.Presentation.AlignmentGrid -> {
            AlignmentGridControl(row, current, onCommit, tagPrefix)
        }

        EditorHints.Choice.Presentation.Segmented -> {
            val density = LocalDensity.current
            val fits =
                with(density) {
                    val optionWidth = 88.dp.toPx()
                    var total = 0f
                    row.enumOptions.forEach { total += optionWidth }
                    total <= 320.dp.toPx()
                }
            if (fits && row.enumOptions.isNotEmpty()) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    row.enumOptions.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = option.name == current,
                            onClick = { onCommit(choiceValue(row, option.name)) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = row.enumOptions.size),
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("$tagPrefix-control:${row.key.value}"),
                        ) {
                            Text(option.label)
                        }
                    }
                }
            } else {
                ChoiceDropdownControl(row, current, onCommit)
            }
        }

        EditorHints.Choice.Presentation.Dropdown -> {
            ChoiceDropdownControl(row, current, onCommit)
        }
    }
}

@Composable
private fun ChoiceDropdownControl(
    row: PropertyRow,
    current: String?,
    onCommit: (Value?) -> Unit,
    tagPrefix: String = "inspector",
) {
    var expanded by remember(row.key) { mutableStateOf(false) }
    Box {
        OutlinedButton(
            onClick = { expanded = true },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("$tagPrefix-control:${row.key.value}"),
        ) {
            Text(current ?: "Choose…")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            row.enumOptions.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    trailingIcon = {
                        if (option.name == current) Icon(Icons.Filled.Check, contentDescription = "Selected")
                    },
                    onClick = {
                        expanded = false
                        onCommit(choiceValue(row, option.name))
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
    if (current != null && row.enumOptions.none { it.name == current }) {
        Text(
            "Current value '$current' is not in the installed schema.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun AlignmentGridControl(
    row: PropertyRow,
    current: String?,
    onCommit: (Value?) -> Unit,
    tagPrefix: String = "inspector",
) {
    val entries = row.enumOptions.map { it.name }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        entries.chunked(3).forEachIndexed { rowIndex, cells ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                cells.forEachIndexed { colIndex, name ->
                    val index = rowIndex * 3 + colIndex
                    val selected = name == current
                    val theme = MaterialTheme.colorScheme
                    Box(
                        Modifier
                            .size(48.dp)
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) theme.primary else theme.outline,
                                shape = RoundedCornerShape(8.dp),
                            ).background(
                                if (selected) theme.primaryContainer else theme.surface,
                                RoundedCornerShape(8.dp),
                            ).clickable { onCommit(choiceValue(row, name)) }
                            .semantics(mergeDescendants = true) { contentDescription = name }
                            .testTag("$tagPrefix-control:${row.key.value}"),
                        contentAlignment =
                            when {
                                rowIndex == 0 && colIndex == 0 -> Alignment.TopStart
                                rowIndex == 0 && colIndex == 2 -> Alignment.TopEnd
                                rowIndex == 2 && colIndex == 0 -> Alignment.BottomStart
                                rowIndex == 2 && colIndex == 2 -> Alignment.BottomEnd
                                rowIndex == 0 -> Alignment.TopCenter
                                rowIndex == 2 -> Alignment.BottomCenter
                                colIndex == 0 -> Alignment.CenterStart
                                colIndex == 2 -> Alignment.CenterEnd
                                else -> Alignment.Center
                            },
                    ) {
                        Box(
                            Modifier
                                .padding(10.dp)
                                .size(8.dp)
                                .background(theme.onSurface, RoundedCornerShape(4.dp)),
                        )
                    }
                    if (index == entries.lastIndex) Unit
                }
            }
        }
    }
}

/** The enum entry name a literal carries, in the frozen contract's reading variants. */
internal fun literalEntryName(value: Value?): String? =
    when (value) {
        is Value.Enum -> value.entry
        is Value.Str -> value.v
        is Value.Icon -> value.name
        else -> null
    }

/** Whether [value] is the right text in the wrong variant for its type. */
internal fun hasVariantNote(
    row: PropertyRow,
    value: Value?,
): Boolean {
    val inner = (row.type as? TypeRef.Nullable)?.inner ?: row.type
    return when {
        inner is TypeRef.Enum -> value is Value.Str
        inner is TypeRef.Icon -> value is Value.Str
        inner is TypeRef.Url -> value is Value.Str
        else -> false
    }
}

/** The `Value` a choice writes for [name] under the row's declared type (frozen contract). */
internal fun choiceValue(
    row: PropertyRow,
    name: String,
): Value {
    val inner = (row.type as? TypeRef.Nullable)?.inner ?: row.type
    return if (inner is TypeRef.Enum) Value.Enum(name) else Value.Str(name)
}

internal fun currentLiteralText(row: PropertyRow): String? =
    when (val state = row.state) {
        is PropertyRowState.Literal -> literalEntryName(state.value)
        is PropertyRowState.AbsentDefault -> literalEntryName(state.value)
        else -> null
    }

internal fun effectiveLiteral(row: PropertyRow): Value? =
    when (val state = row.state) {
        is PropertyRowState.Literal -> state.value
        is PropertyRowState.AbsentDefault -> state.value
        else -> null
    }

internal fun explicitLiteralValue(row: PropertyRow): Value? = (row.state as? PropertyRowState.Literal)?.value

internal fun variantName(row: PropertyRow): String {
    val inner = (row.type as? TypeRef.Nullable)?.inner ?: row.type
    return when (inner) {
        is TypeRef.Enum -> "Value.Enum"
        is TypeRef.Icon -> "Value.Icon"
        is TypeRef.Url -> "Value.Url"
        else -> "the typed value"
    }
}

internal fun iconWriteValue(
    row: PropertyRow,
    option: IconOption,
): Value {
    val inner = (row.type as? TypeRef.Nullable)?.inner ?: row.type
    return if (inner is TypeRef.Icon) Value.Icon(option.set, option.name) else Value.Str(option.name)
}

internal fun numericValue(
    type: TypeRef,
    amount: Double,
): Value =
    when (type) {
        is TypeRef.Int64 -> Value.Int64(amount.roundToLong())
        is TypeRef.Float32 -> Value.Float32(amount.toFloat())
        is TypeRef.Float64 -> Value.Float64(amount)
        is TypeRef.Dp -> Value.Dp(amount.toFloat())
        is TypeRef.Sp -> Value.Sp(amount.toFloat())
        else -> Value.Int32(amount.toInt())
    }

internal fun numericAmount(value: Value?): Double? =
    when (value) {
        is Value.Int32 -> value.v.toDouble()
        is Value.Int64 -> value.v.toDouble()
        is Value.Float32 -> value.v.toDouble()
        is Value.Float64 -> value.v
        is Value.Dp -> value.v.toDouble()
        is Value.Sp -> value.v.toDouble()
        else -> null
    }

internal fun formatNumeric(
    amount: Double,
    hint: EditorHints.Numeric,
): String {
    val shown = if (hint.unit == EditorHints.Numeric.Unit.Percent) amount * 100.0 else amount
    val trimmed =
        if (shown == shown.toLong().toDouble()) {
            shown.toLong().toString()
        } else {
            "%.4f".format(shown).trimEnd('0').trimEnd('.')
        }
    return trimmed +
        when (hint.unit) {
            EditorHints.Numeric.Unit.Dp -> "dp"
            EditorHints.Numeric.Unit.Sp -> "sp"
            EditorHints.Numeric.Unit.Percent -> "%"
            EditorHints.Numeric.Unit.Plain -> ""
        }
}

internal fun parseNumeric(
    text: String,
    hint: EditorHints.Numeric,
): Double? {
    val cleaned =
        text
            .trim()
            .removeSuffix("%")
            .removeSuffix("dp")
            .removeSuffix("sp")
            .trim()
    val amount = cleaned.toDoubleOrNull() ?: return null
    if (!amount.isFinite()) return null
    return if (hint.unit == EditorHints.Numeric.Unit.Percent) amount / 100.0 else amount
}

@Composable
private fun NumericControl(
    row: PropertyRow,
    hint: EditorHints.Numeric,
    onCommit: (Value?) -> Unit,
    onRefusal: (String?) -> Unit,
    tagPrefix: String = "inspector",
) {
    val inner = (row.type as? TypeRef.Nullable)?.inner ?: row.type
    val effective = numericAmount(effectiveLiteral(row)) ?: hint.min ?: 0.0
    var draft by remember(row.key, row.state) { mutableStateOf(formatNumeric(effective, hint)) }
    var sent by remember(row.key, row.state) { mutableStateOf(formatNumeric(effective, hint)) }
    var shiftDown by remember(row.key) { mutableStateOf(false) }

    fun commitAmount(amount: Double) {
        if (!amount.isFinite()) {
            onRefusal("Not a number")
            return
        }
        if (hint.hardRange) {
            val min = hint.min
            val max = hint.max
            if (min != null && amount < min) {
                onRefusal("Must be at least ${formatNumeric(min, hint)}")
                return
            }
            if (max != null && amount > max) {
                onRefusal("Must be at most ${formatNumeric(max, hint)}")
                return
            }
        }
        onRefusal(null)
        sent = draft
        onCommit(numericValue(inner, amount))
    }

    fun commitDraft() {
        if (draft == sent) return
        if (draft.isBlank()) {
            onRefusal(null)
            sent = draft
            onCommit(null)
            return
        }
        val amount = parseNumeric(draft, hint)
        if (amount == null) {
            onRefusal("Not a number: $draft")
            return
        }
        commitAmount(amount)
    }

    fun stepBy(steps: Int) {
        val base = parseNumeric(draft, hint) ?: effective
        val multiplier = if (shiftDown) 10.0 else 1.0
        val next = base + steps * hint.step * multiplier
        draft = formatNumeric(next, hint)
    }

    fun stepByAndCommit(steps: Int) {
        stepBy(steps)
        commitDraft()
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = {
                    draft = it
                    onRefusal(null)
                },
                label = { Text(row.key.value) },
                isError = false,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { commitDraft() }),
                suffix = {
                    val unitLabel =
                        when (hint.unit) {
                            EditorHints.Numeric.Unit.Dp -> "dp"
                            EditorHints.Numeric.Unit.Sp -> "sp"
                            EditorHints.Numeric.Unit.Percent -> "%"
                            EditorHints.Numeric.Unit.Plain -> "↔"
                        }
                    Text(
                        unitLabel,
                        modifier =
                            Modifier
                                .focusable()
                                .onPreviewKeyEvent { keyEvent ->
                                    shiftDown = keyEvent.isShiftPressed
                                    false
                                }.pointerInput(row.key, hint) {
                                    var accumulated = 0f
                                    detectHorizontalDragGestures(
                                        onDragEnd = { commitDraft() },
                                    ) { change, dragAmount ->
                                        change.consume()
                                        accumulated += dragAmount
                                        val steps = (accumulated / 16f).toInt()
                                        if (steps != 0) {
                                            accumulated -= steps * 16f
                                            val base = parseNumeric(draft, hint) ?: effective
                                            val multiplier = if (shiftDown) 10.0 else 1.0
                                            draft = formatNumeric(base + steps * hint.step * multiplier, hint)
                                        }
                                    }
                                },
                    )
                },
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .then(
                            if (row.state is PropertyRowState.AbsentDefault) {
                                Modifier.graphicsLayer { alpha = 0.55f }
                            } else {
                                Modifier
                            },
                        ).onFocusChanged { if (!it.isFocused) commitDraft() }
                        .onPreviewKeyEvent { keyEvent ->
                            if (androidx.compose.ui.input.key.KeyEventType.KeyDown != keyEvent.type) {
                                return@onPreviewKeyEvent false
                            }
                            when (keyEvent.key) {
                                Key.DirectionUp -> {
                                    stepByAndCommit(1)
                                    true
                                }

                                Key.DirectionDown -> {
                                    stepByAndCommit(-1)
                                    true
                                }

                                else -> {
                                    false
                                }
                            }
                        }.testTag("$tagPrefix-control:${row.key.value}"),
            )
            StepperButton(
                label = "−",
                onStep = { stepBy(-1) },
                onRelease = { commitDraft() },
                tag = "$tagPrefix-stepper-minus:${row.key.value}",
            )
            StepperButton(
                label = "+",
                onStep = { stepBy(1) },
                onRelease = { commitDraft() },
                tag = "$tagPrefix-stepper-plus:${row.key.value}",
            )
        }
        val min = hint.min
        val max = hint.max
        if (hint.slider && min != null && max != null) {
            val sliderValue = (parseNumeric(draft, hint) ?: effective).coerceIn(min, max)
            val steps =
                if (hint.step > 0) {
                    ((max - min) / hint.step).toInt().coerceIn(0, 10_000) - 1
                } else {
                    0
                }
            Slider(
                value = sliderValue.toFloat(),
                onValueChange = { draft = formatNumeric(it.toDouble(), hint) },
                onValueChangeFinished = { commitDraft() },
                valueRange = min.toFloat()..max.toFloat(),
                steps = steps,
                modifier = Modifier.fillMaxWidth().testTag("$tagPrefix-slider:${row.key.value}"),
            )
        }
    }
}

@Composable
private fun StepperButton(
    label: String,
    onStep: () -> Unit,
    onRelease: () -> Unit,
    tag: String,
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Box(
        Modifier
            .size(48.dp)
            .focusable()
            .semantics { contentDescription = if (label == "+") "Increase" else "Decrease" }
            .testTag(tag)
            .pointerInput(label) {
                detectTapGestures(
                    onPress = {
                        onStep()
                        val job =
                            scope.launch {
                                while (true) {
                                    kotlinx.coroutines.delay(120)
                                    onStep()
                                }
                            }
                        tryAwaitRelease()
                        job.cancel()
                        onRelease()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun TextControl(
    row: PropertyRow,
    hint: EditorHints.Text,
    onCommit: (Value?) -> Unit,
    onRefusal: (String?) -> Unit,
    tagPrefix: String = "inspector",
) {
    val isUrl = ((row.type as? TypeRef.Nullable)?.inner ?: row.type) is TypeRef.Url
    val initial =
        when (val eff = effectiveLiteral(row)) {
            is Value.Str -> eff.v
            is Value.Url -> eff.v
            else -> ""
        }
    var draft by remember(row.key, row.state) { mutableStateOf(initial) }
    var sent by remember(row.key, row.state) { mutableStateOf(initial) }

    fun commit() {
        if (draft == sent) return
        val maxLength = hint.maxLength
        if (maxLength != null && draft.length > maxLength) {
            onRefusal("At most $maxLength characters")
            return
        }
        onRefusal(null)
        sent = draft
        onCommit(if (isUrl) Value.Url(draft) else Value.Str(draft))
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = draft,
            onValueChange = {
                draft = it
                onRefusal(null)
            },
            label = { Text(row.key.value + if (row.required) " *" else "") },
            singleLine = !hint.multiline,
            supportingText =
                hint.maxLength?.let { max ->
                    {
                        Text("${draft.length}/$max")
                    }
                },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .onFocusChanged { if (!it.isFocused) commit() }
                    .testTag("$tagPrefix-control:${row.key.value}"),
        )
        if (hint.multiline) {
            OutlinedButton(
                onClick = { commit() },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Commit text")
            }
        }
    }
}

@Composable
private fun ResourceModeControl(
    row: PropertyRow,
    onCommit: (Value?) -> Unit,
    onPickResource: (ResourceId) -> Unit,
    onRefusal: (String?) -> Unit,
    colorSwatches: List<Pair<String, Value.Color>> = emptyList(),
    tagPrefix: String = "inspector",
) {
    var resourceMode by remember(row.key, row.state) {
        mutableStateOf(row.state is PropertyRowState.ResourceRef)
    }
    var query by remember(row.key) { mutableStateOf("") }

    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        listOf("Literal", "Resource").forEachIndexed { index, label ->
            SegmentedButton(
                selected = (index == 1) == resourceMode,
                onClick = { resourceMode = index == 1 },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = 2),
                modifier =
                    Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("inspector-mode:${row.key.value}"),
            ) {
                Text(label)
            }
        }
    }
    if (!resourceMode) {
        TypedKindControl(row, onCommit, onPickResource, onRefusal, colorSwatches)
        return
    }
    val options =
        if (row.resourceOptions.size > 8) {
            row.resourceOptions.filter { it.name.contains(query, ignoreCase = true) }
        } else {
            row.resourceOptions
        }
    if (row.resourceOptions.size > 8) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search resources") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        )
    }
    if (options.isEmpty()) {
        Text(
            "No ${row.resourceKind?.name?.lowercase()} resources are declared.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { option ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onPickResource(option.id) }
                        .testTag("resource-option:${row.key.value}:${option.id.value}"),
            ) {
                Text(option.name, modifier = Modifier.weight(1f))
                if (option.id.value == row.selectedResourceId) {
                    Icon(Icons.Filled.Check, contentDescription = "Selected")
                }
            }
        }
    }
}

/** Session-recent colours for the picker, most recent first; in-memory only, never persisted. */
private val recentColors = mutableListOf<Value.Color>()

@Composable
private fun ColorControl(
    row: PropertyRow,
    hint: EditorHints.Color,
    onCommit: (Value?) -> Unit,
    onRefusal: (String?) -> Unit,
    themeSwatches: List<Pair<String, Value.Color>>,
    tagPrefix: String = "inspector",
) {
    val current =
        (effectiveLiteral(row) as? Value.Color)
            ?: (row.state as? PropertyRowState.AbsentDefault)?.value as? Value.Color
            ?: Value.Color(
                dev.rotalex.lutter.model.value.ColorArgb
                    .parse("#FF000000"),
            )
    var showPicker by remember(row.key) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    .background(current.argb.toCompose(), RoundedCornerShape(8.dp))
                    .clickable { showPicker = true }
                    .testTag("$tagPrefix-control:${row.key.value}"),
            )
            Spacer(Modifier.width(8.dp))
            Text("#%08X".format(current.argb.argb))
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = { showPicker = true },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text("Pick colour")
            }
        }
        if (row.state is PropertyRowState.AbsentDefault) {
            Text(
                "Showing the spec default; picking a colour writes an explicit value.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showPicker) {
        ColorPickerContent(
            initial = current,
            hint = hint,
            themeSwatches = themeSwatches,
            onDismiss = { showPicker = false },
            onApply = { color ->
                recentColors.remove(color)
                recentColors.add(0, color)
                while (recentColors.size > 12) recentColors.removeAt(recentColors.lastIndex)
                onCommit(color)
                showPicker = false
            },
            onRefusal = onRefusal,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ColorPickerContent(
    initial: Value.Color,
    hint: EditorHints.Color,
    themeSwatches: List<Pair<String, Value.Color>>,
    onDismiss: () -> Unit,
    onApply: (Value.Color) -> Unit,
    onRefusal: (String?) -> Unit,
) {
    var hsv by remember(initial) { mutableStateOf(rgbToHsv(initial.argb)) }
    var alpha by remember(initial) { mutableStateOf(if (hint.allowAlpha) initial.argb.alpha / 255f else 1f) }
    var hexText by remember(initial) { mutableStateOf("#%08X".format(initial.argb.argb)) }
    var hexError by remember(initial) { mutableStateOf<String?>(null) }

    fun selected(): Value.Color {
        val argb = hsvToArgb(hsv[0], hsv[1], hsv[2], (alpha * 255).roundToInt())
        return Value.Color(
            dev.rotalex.lutter.model.value
                .ColorArgb(argb),
        )
    }

    fun syncHex() {
        hexText = "#%08X".format(selected().argb.argb)
        hexError = null
    }

    val content: @Composable (androidx.compose.ui.unit.Dp) -> Unit = { maxHeight ->
        Column(
            modifier = Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            androidx.compose.foundation.Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .focusable()
                    .testTag("inspector-hsv")
                    .onPreviewKeyEvent { keyEvent ->
                        if (androidx.compose.ui.input.key.KeyEventType.KeyDown != keyEvent.type) {
                            return@onPreviewKeyEvent false
                        }
                        val step = 0.05f
                        when (keyEvent.key) {
                            Key.DirectionRight -> {
                                hsv = floatArrayOf(hsv[0], (hsv[1] + step).coerceIn(0f, 1f), hsv[2])
                                syncHex()
                                true
                            }

                            Key.DirectionLeft -> {
                                hsv = floatArrayOf(hsv[0], (hsv[1] - step).coerceIn(0f, 1f), hsv[2])
                                syncHex()
                                true
                            }

                            Key.DirectionUp -> {
                                hsv = floatArrayOf(hsv[0], hsv[1], (hsv[2] + step).coerceIn(0f, 1f))
                                syncHex()
                                true
                            }

                            Key.DirectionDown -> {
                                hsv = floatArrayOf(hsv[0], hsv[1], (hsv[2] - step).coerceIn(0f, 1f))
                                syncHex()
                                true
                            }

                            else -> {
                                false
                            }
                        }
                    }.pointerInput(hint) {
                        fun update(offset: androidx.compose.ui.geometry.Offset) {
                            val s = (offset.x / size.width).coerceIn(0f, 1f)
                            val v = 1f - (offset.y / size.height).coerceIn(0f, 1f)
                            hsv = floatArrayOf(hsv[0], s, v)
                            syncHex()
                        }

                        var dragStartHsv: FloatArray? = null
                        awaitPointerEventScope {
                            while (true) {
                                var down: androidx.compose.ui.input.pointer.PointerInputChange? = null
                                while (down == null) {
                                    val event = awaitPointerEvent()
                                    down =
                                        event.changes.firstOrNull { change ->
                                            change.changedToDownIgnoreConsumed()
                                        }
                                }
                                dragStartHsv = hsv.copyOf()
                                down.consume()
                                update(down.position)
                                var released = false
                                var cancelled = false
                                while (!released) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull() ?: break
                                    if (change.isOutOfBounds(
                                            size,
                                            androidx.compose.ui.geometry
                                                .Size(0f, 0f),
                                        ) &&
                                        !change.pressed
                                    ) {
                                        cancelled = true
                                    }
                                    change.consume()
                                    if (change.changedToUpIgnoreConsumed()) {
                                        released = true
                                        if (!cancelled) {
                                            update(change.position)
                                            onApply(selected())
                                        } else {
                                            dragStartHsv?.let { hsv = it }
                                            syncHex()
                                        }
                                    } else {
                                        update(change.position)
                                    }
                                }
                                dragStartHsv = null
                            }
                        }
                    },
            ) {
                val hueColor =
                    androidx.compose.ui.graphics
                        .Color(hsvToArgb(hsv[0], 1f, 1f, 255))
                drawRect(
                    brush =
                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                            listOf(androidx.compose.ui.graphics.Color.White, hueColor),
                        ),
                )
                drawRect(
                    brush =
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(
                                androidx.compose.ui.graphics.Color.Transparent,
                                androidx.compose.ui.graphics.Color.Black,
                            ),
                        ),
                )
                drawCircle(
                    color = androidx.compose.ui.graphics.Color.White,
                    radius = 10f,
                    center =
                        androidx.compose.ui.geometry
                            .Offset(hsv[1] * size.width, (1f - hsv[2]) * size.height),
                    style =
                        androidx.compose.ui.graphics.drawscope
                            .Stroke(width = 3f),
                )
            }
            Text("Hue", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = hsv[0],
                onValueChange = {
                    hsv = floatArrayOf(it, hsv[1], hsv[2])
                    syncHex()
                },
                valueRange = 0f..360f,
                modifier = Modifier.fillMaxWidth(),
            )
            if (hint.allowAlpha) {
                Text("Alpha", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = alpha,
                    onValueChange = {
                        alpha = it
                        syncHex()
                    },
                    valueRange = 0f..1f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            OutlinedTextField(
                value = hexText,
                onValueChange = { hexText = it },
                label = { Text("Hex #AARRGGBB") },
                isError = hexError != null,
                supportingText = hexError?.let { message -> { Text(message) } },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions =
                    KeyboardActions(
                        onDone = {
                            val parsed = parseHexColor(hexText, hint.allowAlpha)
                            if (parsed == null) {
                                hexError = "Expected #RRGGBB or #AARRGGBB"
                            } else {
                                onApply(parsed)
                            }
                        },
                    ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            )
            if (themeSwatches.isNotEmpty()) {
                Text("Theme", style = MaterialTheme.typography.labelMedium)
                SwatchRow(themeSwatches) { onApply(it) }
            }
            Text("Material baseline", style = MaterialTheme.typography.labelMedium)
            SwatchRow(materialBaselineSwatches()) { onApply(it) }
            if (recentColors.isNotEmpty()) {
                Text("Recent", style = MaterialTheme.typography.labelMedium)
                SwatchRow(recentColors.map { "recent" to it }) { onApply(it) }
            }
            Row {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Cancel")
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(
                    onClick = {
                        val parsed = parseHexColor(hexText, hint.allowAlpha)
                        if (parsed == null && hexText.trim() != "#%08X".format(selected().argb.argb)) {
                            hexError = "Expected #RRGGBB or #AARRGGBB"
                        } else {
                            onApply(parsed ?: selected())
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Apply")
                }
            }
        }
    }

    androidx.compose.foundation.layout.BoxWithConstraints {
        val sheetMaxHeight = maxHeight
        if (maxWidth < 600.dp) {
            ModalBottomSheet(onDismissRequest = onDismiss) {
                Column(Modifier.padding(16.dp)) { content(sheetMaxHeight) }
            }
        } else {
            AlertDialog(
                onDismissRequest = onDismiss,
                confirmButton = {},
                dismissButton = {},
                text = { content(maxHeight) },
            )
        }
    }
}

@Composable
private fun SwatchRow(
    swatches: List<Pair<String, Value.Color>>,
    onPick: (Value.Color) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        swatches.take(8).forEach { (name, color) ->
            Box(
                Modifier
                    .size(48.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    .background(color.argb.toCompose(), RoundedCornerShape(8.dp))
                    .clickable { onPick(color) }
                    .semantics { contentDescription = name },
            )
        }
    }
}

@Composable
private fun materialBaselineSwatches(): List<Pair<String, Value.Color>> {
    val scheme = MaterialTheme.colorScheme

    fun wrap(
        name: String,
        color: androidx.compose.ui.graphics.Color,
    ): Pair<String, Value.Color> =
        name to
            Value.Color(
                dev.rotalex.lutter.model.value
                    .ColorArgb(color.toArgb()),
            )
    return listOf(
        wrap("primary", scheme.primary),
        wrap("secondary", scheme.secondary),
        wrap("tertiary", scheme.tertiary),
        wrap("error", scheme.error),
        wrap("onPrimary", scheme.onPrimary),
        wrap("onSecondary", scheme.onSecondary),
        wrap("onTertiary", scheme.onTertiary),
        wrap("surface", scheme.surface),
    )
}

internal fun androidx.compose.ui.graphics.Color.toArgb(): Int = (this.value shr 32).toInt()

private fun parseHexColor(
    text: String,
    allowAlpha: Boolean,
): Value.Color? {
    val cleaned = text.trim().removePrefix("#")
    val argb =
        when (cleaned.length) {
            6 -> {
                val rgb = cleaned.toLongOrNull(16)?.toInt() ?: return null
                if (!allowAlpha) {
                    (0xFF shl 24) or rgb
                } else {
                    (0xFF shl 24) or rgb
                }
            }

            8 -> {
                val parsed = cleaned.toLongOrNull(16) ?: return null
                val argb = parsed.toInt()
                if (!allowAlpha) (0xFF shl 24) or (argb and 0x00FFFFFF) else argb
            }

            else -> {
                return null
            }
        }
    return Value.Color(
        dev.rotalex.lutter.model.value
            .ColorArgb(argb),
    )
}

private fun rgbToHsv(color: dev.rotalex.lutter.model.value.ColorArgb): FloatArray {
    val r = color.red / 255f
    val g = color.green / 255f
    val b = color.blue / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    var h = 0f
    when {
        delta == 0f -> h = 0f
        max == r -> h = 60f * (((g - b) / delta) % 6f)
        max == g -> h = 60f * (((b - r) / delta) + 2f)
        else -> h = 60f * (((r - g) / delta) + 4f)
    }
    if (h < 0f) h += 360f
    val s = if (max == 0f) 0f else delta / max
    return floatArrayOf(h, s, max)
}

private fun hsvToArgb(
    h: Float,
    s: Float,
    v: Float,
    alpha: Int,
): Int {
    val c = v * s
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (r, g, b) =
        when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
    val ri = ((r + m) * 255).roundToInt().coerceIn(0, 255)
    val gi = ((g + m) * 255).roundToInt().coerceIn(0, 255)
    val bi = ((b + m) * 255).roundToInt().coerceIn(0, 255)
    return (alpha.coerceIn(0, 255) shl 24) or (ri shl 16) or (gi shl 8) or bi
}

@Composable
private fun IconPickerControl(
    row: PropertyRow,
    onCommit: (Value?) -> Unit,
    onPickResource: (ResourceId) -> Unit,
    tagPrefix: String = "inspector",
) {
    var query by remember(row.key) { mutableStateOf("") }
    val filtered =
        row.iconOptions.filter {
            query.isBlank() || it.name.contains(query, ignoreCase = true)
        }
    val currentName = currentLiteralText(row)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Search icons") },
            singleLine = true,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("$tagPrefix-control:${row.key.value}"),
        )
        if (currentName != null && row.iconOptions.none { it.name == currentName }) {
            Text(
                "Current icon '$currentName' is not in the selected set.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns =
                androidx.compose.foundation.lazy.grid.GridCells
                    .Adaptive(minSize = 72.dp),
            modifier = Modifier.heightIn(max = 320.dp),
        ) {
            items(filtered.size) { index ->
                val option = filtered[index]
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier =
                        Modifier
                            .heightIn(min = 48.dp)
                            .clickable { onCommit(iconWriteValue(row, option)) }
                            .semantics(mergeDescendants = true) {
                                contentDescription = option.name
                                selected = option.name == currentName
                            },
                ) {
                    val glyph = materialGlyph(option.name)
                    if (glyph != null) {
                        Icon(glyph, contentDescription = option.name)
                    } else {
                        Text(option.name.take(1).uppercase())
                    }
                    Text(option.name, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        if (row.resourceOptions.isNotEmpty()) {
            Text("Resources", style = MaterialTheme.typography.labelMedium)
            row.resourceOptions.forEach { option ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onPickResource(option.id) }
                            .testTag("resource-option:${row.key.value}:${option.id.value}"),
                ) {
                    Text(option.name)
                }
            }
        }
    }
}

private fun materialGlyph(name: String): androidx.compose.ui.graphics.vector.ImageVector? =
    when (name) {
        "home" -> androidx.compose.material.icons.Icons.Filled.Home
        "search" -> androidx.compose.material.icons.Icons.Filled.Search
        "settings" -> androidx.compose.material.icons.Icons.Filled.Settings
        "close" -> androidx.compose.material.icons.Icons.Filled.Close
        "add" -> androidx.compose.material.icons.Icons.Filled.Add
        "check" -> androidx.compose.material.icons.Icons.Filled.Check
        "delete" -> androidx.compose.material.icons.Icons.Filled.Delete
        "menu" -> androidx.compose.material.icons.Icons.Filled.Menu
        "arrow_back" -> androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack
        "favorite" -> androidx.compose.material.icons.Icons.Filled.Favorite
        "star" -> androidx.compose.material.icons.Icons.Filled.Star
        "share" -> androidx.compose.material.icons.Icons.Filled.Share
        else -> null
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TokenPickerControl(
    row: PropertyRow,
    onCommit: (Value?) -> Unit,
    tagPrefix: String = "inspector",
) {
    val kind =
        ((row.type as? TypeRef.Nullable)?.inner ?: row.type as? TypeRef.Token)
            ?.let { (it as TypeRef.Token).kind }
    var show by remember(row.key) { mutableStateOf(false) }
    var query by remember(row.key) { mutableStateOf("") }
    val current = (effectiveLiteral(row) as? Value.Token)?.name
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedButton(
            onClick = { show = true },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("$tagPrefix-control:${row.key.value}"),
        ) {
            Text(current ?: "Choose token…")
        }
        if (current != null && row.tokenOptions.none { it.name == current }) {
            Text(
                "Current token '$current' is not declared by the selected theme or Material.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (show) {
            val filtered =
                row.tokenOptions.filter {
                    query.isBlank() || it.name.contains(query, ignoreCase = true)
                }
            val picker: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (row.tokenOptions.size > 8) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text("Search tokens") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        )
                    }
                    if (filtered.isEmpty()) {
                        Text("No tokens are declared for this kind.")
                    } else {
                        Column(
                            modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            listOf("Theme", "Custom", "Material").forEach { source ->
                                val group = filtered.filter { it.source == source }
                                if (group.isNotEmpty()) {
                                    Text(source, style = MaterialTheme.typography.labelMedium)
                                    group.forEach { option ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier =
                                                Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .clickable {
                                                        if (kind != null) {
                                                            onCommit(Value.Token(kind, option.name))
                                                            show = false
                                                        }
                                                    },
                                        ) {
                                            Text(option.name, modifier = Modifier.weight(1f))
                                            if (option.name == current) {
                                                Icon(Icons.Filled.Check, contentDescription = "Selected")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row {
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { show = false }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Cancel")
                        }
                    }
                }
            }
            androidx.compose.foundation.layout.BoxWithConstraints {
                if (maxWidth < 600.dp) {
                    ModalBottomSheet(onDismissRequest = { show = false }) {
                        Column(Modifier.padding(16.dp)) { picker() }
                    }
                } else {
                    AlertDialog(
                        onDismissRequest = { show = false },
                        confirmButton = {},
                        dismissButton = {},
                        text = { picker() },
                    )
                }
            }
        }
    }
}

@Composable
private fun StringListControl(
    row: PropertyRow,
    onCommit: (Value?) -> Unit,
    tagPrefix: String = "inspector",
) {
    val rawItems = (effectiveLiteral(row) as? Value.ListOf)?.items.orEmpty()
    val initial = rawItems.map { item -> (item as? Value.Str)?.v ?: PropertyText.of(PropertyValue.Const(item)) }
    var items by remember(row.key, row.state) { mutableStateOf(initial) }
    var sent by remember(row.key, row.state) { mutableStateOf(initial) }

    fun commitList(list: List<String>) {
        if (list == sent) return
        sent = list
        onCommit(Value.ListOf(list.map { Value.Str(it) }))
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEachIndexed { index, item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = item,
                    onValueChange = { text ->
                        items = items.toMutableList().also { it[index] = text }
                    },
                    singleLine = true,
                    label = { Text(row.key.value) },
                    modifier =
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .onFocusChanged { if (!it.isFocused) commitList(items) }
                            .testTag("$tagPrefix-control:${row.key.value}"),
                )
                IconButton(
                    onClick = {
                        if (index > 0) {
                            val moved =
                                items.toMutableList().also {
                                    val element = it.removeAt(index)
                                    it.add(index - 1, element)
                                }
                            items = moved
                            commitList(moved)
                        }
                    },
                    enabled = index > 0,
                    modifier = Modifier.size(48.dp),
                ) {
                    Text("↑")
                }
                IconButton(
                    onClick = {
                        if (index < items.lastIndex) {
                            val moved =
                                items.toMutableList().also {
                                    val element = it.removeAt(index)
                                    it.add(index + 1, element)
                                }
                            items = moved
                            commitList(moved)
                        }
                    },
                    enabled = index < items.lastIndex,
                    modifier = Modifier.size(48.dp),
                ) {
                    Text("↓")
                }
                IconButton(
                    onClick = {
                        val remaining = items.toMutableList().also { it.removeAt(index) }
                        items = remaining
                        commitList(remaining)
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = "Remove item")
                }
            }
        }
        OutlinedButton(
            onClick = { items = items + "" },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text("Add item")
        }
    }
}
