package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.Inspector
import dev.rotalex.lutter.editor.InspectorModel
import dev.rotalex.lutter.editor.ModifierCatalogEntry
import dev.rotalex.lutter.editor.ModifierRow
import dev.rotalex.lutter.editor.PropertyEdit
import dev.rotalex.lutter.editor.PropertyRow
import dev.rotalex.lutter.editor.PropertyText
import dev.rotalex.lutter.editor.PropertyWrite
import dev.rotalex.lutter.model.doc.ModifierEntry
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.value.Value
import kotlin.math.roundToInt

/**
 * The shape a `layout.padding` entry is written in. Which arguments are present picks the
 * emitted call, so the selector shows exactly the fields of the chosen shape and a commit
 * writes exactly those arguments — absent axes stay absent, never zero-filled.
 */
private val ALL_PADDING_KEYS = setOf("all", "horizontal", "vertical")

/**
 * The seeding rule for one padding axis, with no exceptions: the axis's own value if
 * present, else `all` if present, else the surviving axis, else the documented default
 * (8dp). Shared by the row editor, the add form, and the model tests.
 */
internal fun seededPaddingAxis(
    args: Map<PropertyKey, PropertyValue>,
    axis: String,
): PropertyValue {
    val surviving =
        when (axis) {
            "horizontal" -> "vertical"
            "vertical" -> "horizontal"
            else -> null
        }
    return args[PropertyKey(axis)]
        ?: args[PropertyKey("all")]
        ?: surviving?.let { args[PropertyKey(it)] }
        ?: PropertyValue.Const(Value.Dp(8f))
}

/**
 * The exact argument map a padding shape commit writes for [key] = [value] over [current]:
 * non-padding arguments carried verbatim, padding arguments replaced by the chosen shape
 * seeded through [seededPaddingAxis], then the committed pair applied. This is the write
 * `shapeCommit` performs; it lives outside the composable so tests drive the same code.
 */
internal fun paddingShapeWrite(
    current: Map<PropertyKey, PropertyValue>,
    shape: PaddingShape,
    key: PropertyKey,
    value: PropertyValue?,
): Map<PropertyKey, PropertyValue> {
    val extras = current.filterKeys { it.value !in ALL_PADDING_KEYS }

    fun axisValue(axis: String): PropertyValue = seededPaddingAxis(current, axis)

    val shaped: Map<PropertyKey, PropertyValue> =
        when (shape) {
            PaddingShape.All -> {
                mapOf(
                    PropertyKey("all") to
                        (
                            current[PropertyKey("all")]
                                ?: current[PropertyKey("horizontal")]
                                ?: current[PropertyKey("vertical")]
                                ?: PropertyValue.Const(Value.Dp(8f))
                        ),
                )
            }

            PaddingShape.HorizontalVertical -> {
                mapOf(
                    PropertyKey("horizontal") to axisValue("horizontal"),
                    PropertyKey("vertical") to axisValue("vertical"),
                )
            }

            PaddingShape.Horizontal -> {
                mapOf(PropertyKey("horizontal") to axisValue("horizontal"))
            }

            PaddingShape.Vertical -> {
                mapOf(PropertyKey("vertical") to axisValue("vertical"))
            }
        }
    return buildMap {
        putAll(extras)
        for ((axisKey, axisValue2) in shaped) {
            put(axisKey, current[axisKey] ?: axisValue2)
        }
        if (key in shaped) {
            if (value == null) remove(key) else put(key, value)
        }
    }
}

/** The value a shape switch seeds a missing axis with, read off the row's shown value. */
private fun seedRowKey(key: PropertyKey?): PropertyKey? = key

private fun seededValueForWrite(row: PropertyRow): PropertyValue? =
    when (val state = row.state) {
        is dev.rotalex.lutter.editor.PropertyRowState.Literal -> PropertyValue.Const(state.value)
        is dev.rotalex.lutter.editor.PropertyRowState.AbsentDefault -> PropertyValue.Const(state.value)
        else -> null
    }

internal enum class PaddingShape(
    val label: String,
    val keys: List<String>,
) {
    All("All", listOf("all")),
    HorizontalVertical("Horizontal + Vertical", listOf("horizontal", "vertical")),
    Horizontal("Horizontal", listOf("horizontal")),
    Vertical("Vertical", listOf("vertical")),
}

/**
 * The shape a padding entry's present arguments imply: `all` present reads as All (it wins at
 * emission), both axes as Horizontal + Vertical, one axis as that axis, none as All.
 */
internal fun impliedPaddingShape(present: Set<String>): PaddingShape =
    when {
        "all" in present -> PaddingShape.All
        "horizontal" in present && "vertical" in present -> PaddingShape.HorizontalVertical
        "horizontal" in present -> PaddingShape.Horizontal
        "vertical" in present -> PaddingShape.Vertical
        else -> PaddingShape.All
    }

/**
 * The always-present Modifiers section: header with the add affordance and the order note,
 * then one row per chain entry. An empty chain is the point of the section, not a reason to
 * hide it.
 */
@Composable
internal fun ModifiersSection(
    session: EditorSession,
    model: InspectorModel,
    onAdded: () -> Unit,
) {
    var catalogOpen by remember(model.node) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Modifiers",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = { catalogOpen = true },
                enabled = model.acceptsModifiers,
                modifier = Modifier.heightIn(min = 48.dp).testTag("modifier-add"),
            ) {
                Text("Add modifier")
            }
        }
        Text(
            "Modifiers apply in list order, top first.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!model.acceptsModifiers) {
            Text(
                "This component does not accept modifiers",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        model.modifiers.forEach { mod ->
            key(model.node, mod.index, mod.type) {
                ModifierEntryRow(
                    session = session,
                    node = model.node,
                    mod = mod,
                    isFirst = mod.index == 0,
                    isLast = mod.index == model.modifiers.lastIndex,
                )
            }
        }
    }
    if (catalogOpen) {
        ModifierCatalogSheet(
            session = session,
            model = model,
            onDismiss = { catalogOpen = false },
            onAdded = {
                catalogOpen = false
                onAdded()
            },
        )
    }
}

/**
 * Why duplicating an entry of [type] would be illegal for [node] right now, or null when
 * it is legal: the catalog entry's own availability for this node (policy, scopes, align).
 */
private fun duplicateUnavailableReason(
    catalog: List<dev.rotalex.lutter.editor.ModifierCatalogEntry>,
    type: dev.rotalex.lutter.model.ids.ModifierType,
): String? {
    val entry = catalog.firstOrNull { it.type == type } ?: return null
    return if (entry.available) {
        null
    } else {
        "Duplicate unavailable: ${entry.unavailableReason ?: "not allowed here"}"
    }
}

private fun catalogEntriesFor(
    session: EditorSession,
    node: NodeId,
): List<dev.rotalex.lutter.editor.ModifierCatalogEntry> =
    dev.rotalex.lutter.editor.Inspector
        .of(session.document, session.schema, node)
        ?.modifierCatalog
        .orEmpty()

/**
 * One chain entry: drag handle, names, its typed argument controls, and the row menu. Every
 * write is index-addressed through the session's whole-chain helpers, so a second entry of
 * the same type is never edited by accident. Unknown entries show their arguments as
 * expressions behind a warning and keep every chain operation except editing by type.
 */
@Composable
private fun ModifierEntryRow(
    session: EditorSession,
    node: NodeId,
    mod: ModifierRow,
    isFirst: Boolean,
    isLast: Boolean,
) {
    var expanded by remember(node, mod.index, mod.type) { mutableStateOf(true) }
    var menuOpen by remember(node, mod.index, mod.type) { mutableStateOf(false) }
    var dragOffset by remember(node, mod.index, mod.type) { mutableFloatStateOf(0f) }
    val hasArgs = mod.args.isNotEmpty()
    val theme = MaterialTheme.colorScheme
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, dragOffset.roundToInt()) }
                .testTag("modifier:${mod.index}:${mod.type.value}"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier =
                    Modifier
                        .size(48.dp)
                        .semantics { contentDescription = "Drag ${mod.displayName} to reorder" }
                        .testTag("modifier-drag:${mod.index}:${mod.type.value}")
                        .pointerInput(node, mod.index, mod.type, isFirst, isLast) {
                            var accumulated = 0f
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    val threshold = 48.dp.toPx()
                                    when {
                                        accumulated > threshold && !isLast -> {
                                            session.moveModifier(node, mod.index, mod.index + 1)
                                        }

                                        accumulated < -threshold && !isFirst -> {
                                            session.moveModifier(node, mod.index, mod.index - 1)
                                        }
                                    }
                                    accumulated = 0f
                                    dragOffset = 0f
                                },
                                onDragCancel = {
                                    accumulated = 0f
                                    dragOffset = 0f
                                },
                            ) { change, dragAmount ->
                                change.consume()
                                accumulated += dragAmount
                                dragOffset = accumulated
                            }
                        },
                contentAlignment = Alignment.Center,
            ) {
                Text("≡", style = MaterialTheme.typography.titleLarge)
            }
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .clickable(enabled = hasArgs) { expanded = !expanded },
            ) {
                Text(mod.displayName, style = MaterialTheme.typography.titleSmall)
                Text(
                    mod.type.value,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onSurfaceVariant,
                )
                if (mod.description.isNotBlank()) {
                    Text(
                        mod.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant,
                    )
                }
            }
            if (!mod.known) {
                Text(
                    "⚠",
                    style = MaterialTheme.typography.titleMedium,
                    color = theme.error,
                    modifier =
                        Modifier.semantics {
                            contentDescription = "Not in the installed catalog: ${mod.type.value}"
                        },
                )
                Spacer(Modifier.width(4.dp))
            }
            if (hasArgs) {
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier =
                        Modifier
                            .size(48.dp)
                            .semantics {
                                contentDescription =
                                    if (expanded) {
                                        "Collapse ${mod.displayName}"
                                    } else {
                                        "Expand ${mod.displayName}"
                                    }
                            },
                ) {
                    Text(if (expanded) "▾" else "▸", style = MaterialTheme.typography.titleMedium)
                }
            }
            Box {
                IconButton(
                    onClick = { menuOpen = true },
                    modifier =
                        Modifier
                            .size(48.dp)
                            .testTag("modifier-menu:${mod.index}:${mod.type.value}"),
                ) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Modifier actions for ${mod.displayName}")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Move up") },
                        enabled = !isFirst,
                        onClick = {
                            menuOpen = false
                            session.moveModifier(node, mod.index, mod.index - 1)
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    DropdownMenuItem(
                        text = { Text("Move down") },
                        enabled = !isLast,
                        onClick = {
                            menuOpen = false
                            session.moveModifier(node, mod.index, mod.index + 1)
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    val duplicateReason =
                        duplicateUnavailableReason(catalogEntriesFor(session, node), mod.type)
                    DropdownMenuItem(
                        text = { Text("Duplicate") },
                        enabled = duplicateReason == null,
                        onClick = {
                            menuOpen = false
                            session.duplicateModifierAt(node, mod.index)
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    if (duplicateReason != null) {
                        DropdownMenuItem(
                            text = { Text(duplicateReason) },
                            enabled = false,
                            onClick = { },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Remove") },
                        onClick = {
                            menuOpen = false
                            session.removeModifierAt(node, mod.index)
                        },
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                    if (mod.args.any { it.required }) {
                        DropdownMenuItem(
                            text = { Text("Required arguments cannot be cleared; remove the modifier instead") },
                            enabled = false,
                            onClick = { },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                }
            }
        }
        if (!mod.known) {
            Text(
                "Not in the installed catalog — kept exactly as written.",
                style = MaterialTheme.typography.labelSmall,
                color = theme.error,
            )
        }
        if (expanded) {
            if (mod.known && mod.type.value == "layout.padding") {
                PaddingRowFields(session, node, mod)
            } else {
                mod.args.forEach { row ->
                    ModifierArgField(session, node, mod.index, mod.type.value, row)
                }
            }
        }
    }
}

/**
 * One modifier argument's field: the same typed row a property renders, committing through
 * the index-addressed chain write for this entry's position.
 */
@Composable
private fun ModifierArgField(
    session: EditorSession,
    node: NodeId,
    index: Int,
    type: String,
    row: PropertyRow,
) {
    val document = session.document
    val theme =
        document.theme?.let { document.themes[it] }
            ?: if (document.themes.size == 1) document.themes.values.single() else null
    TypedRowField(
        row = row,
        commitValue = { session.setModifierArgAt(node, index, row.key, it) },
        commitText = { session.setModifierArgTextAt(node, index, row.key, it) },
        pickResource = { id ->
            session.setModifierArgAt(
                node,
                index,
                row.key,
                PropertyValue.Const(Value.Ref(RefKind.Resource, id.value)),
            )
        },
        commitClearing = { value, clear ->
            val current =
                session.document.nodes[node]
                    ?.modifiers
                    ?.getOrNull(index)
                    ?.args
                    .orEmpty()
            val kept = current - clear.toSet()
            val updated = if (value == null) kept else kept + (row.key to value)
            session.replaceModifierAt(
                node,
                index,
                ModifierEntry(
                    session.document.nodes[node]
                        ?.modifiers
                        ?.getOrNull(index)
                        ?.type
                        ?: dev.rotalex.lutter.model.ids
                            .ModifierType(type),
                    updated,
                ),
            )
        },
        clearSibling = { session.setModifierArgAt(node, index, it, null) },
        rootTag = "modifier:$index:$type:${row.key.value}",
        colorSwatches = theme?.colors?.map { (role, spec) -> role.value to Value.Color(spec.light) }.orEmpty(),
    )
}

/**
 * A padding entry's fields under its shape selector. Committing any field writes the entry
 * with exactly the chosen shape's arguments, so a shadowed axis survives display but not a
 * commit made from the form.
 */
@Composable
private fun PaddingRowFields(
    session: EditorSession,
    node: NodeId,
    mod: ModifierRow,
) {
    val present =
        mod.args
            .filter {
                it.state is dev.rotalex.lutter.editor.PropertyRowState.Literal ||
                    it.state is dev.rotalex.lutter.editor.PropertyRowState.Computed
            }.map { it.key.value }
            .toSet()
    var shape by remember(node, mod.index, present) { mutableStateOf(impliedPaddingShape(present)) }
    val shadowed =
        shape == PaddingShape.All && present.any { it == "horizontal" || it == "vertical" }

    fun shapeCommit(
        key: PropertyKey,
        value: PropertyValue?,
    ): PropertyWrite {
        val current =
            session.document.nodes[node]
                ?.modifiers
                ?.getOrNull(mod.index)
                ?.args
                .orEmpty()
        val updated = paddingShapeWrite(current, shape, key, value)
        return session.replaceModifierAt(node, mod.index, ModifierEntry(mod.type, updated))
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PaddingShapeSelector(shape) { picked ->
            shape = picked
            val seedRow = mod.args.firstOrNull { it.key.value in picked.keys }
            if (seedRow != null) {
                shapeCommit(seedRow.key, seededValueForWrite(seedRow))
            }
        }
        if (shadowed) {
            Text(
                "Axis arguments are present but shadowed by all; committing writes a clean shape.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        mod.args
            .filter { it.key.value in shape.keys }
            .forEach { row ->
                val document = session.document
                val theme =
                    document.theme?.let { document.themes[it] }
                        ?: if (document.themes.size == 1) document.themes.values.single() else null
                TypedRowField(
                    row = row,
                    commitValue = { shapeCommit(row.key, it) },
                    commitText = { text ->
                        when (val parsed = PropertyText.apply(text)) {
                            is PropertyEdit.Unparseable -> PropertyWrite.Unparseable(parsed.message)
                            is PropertyEdit.Value -> shapeCommit(row.key, parsed.value)
                        }
                    },
                    pickResource = { id ->
                        shapeCommit(
                            row.key,
                            PropertyValue.Const(Value.Ref(RefKind.Resource, id.value)),
                        )
                    },
                    clearSibling = { shapeCommit(it, null) },
                    rootTag = "modifier:${mod.index}:${mod.type.value}:${row.key.value}",
                    colorSwatches =
                        theme?.colors?.map { (role, spec) -> role.value to Value.Color(spec.light) }.orEmpty(),
                )
            }
    }
}

/**
 * The padding shape selector: All, Horizontal + Vertical, Horizontal, Vertical. Sold with
 * the add form and with row editing alike, because the shape is what the emit cases read.
 */
@Composable
internal fun PaddingShapeSelector(
    selected: PaddingShape,
    onSelect: (PaddingShape) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth < 600.dp) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.horizontalScroll(rememberScrollState()).fillMaxWidth(),
            ) {
                PaddingShape.entries.forEachIndexed { index, shape ->
                    SegmentedButton(
                        selected = shape == selected,
                        onClick = { onSelect(shape) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = PaddingShape.entries.size),
                        modifier = Modifier.requiredWidth(200.dp).heightIn(min = 48.dp),
                    ) {
                        Text(shape.label, maxLines = 1)
                    }
                }
            }
        } else {
            PaddingShapeRow(shapes = PaddingShape.entries, selected = selected, onSelect = onSelect)
        }
    }
}

/**
 * One row of the padding shape selector on wide windows, where a single row of four
 * carries every label. At compact widths the selector instead scrolls horizontally at
 * full label width, so no label wraps mid-word and the last option peeks in as the cue.
 */
@Composable
private fun PaddingShapeRow(
    shapes: List<PaddingShape>,
    selected: PaddingShape,
    onSelect: (PaddingShape) -> Unit,
) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        shapes.forEachIndexed { index, shape ->
            SegmentedButton(
                selected = shape == selected,
                onClick = { onSelect(shape) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = shapes.size),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            ) {
                Text(shape.label, maxLines = 1)
            }
        }
    }
}

/**
 * The add catalog: search, grouped entries with their legality on their face, and the inline
 * form a parameterized entry opens. Nothing reaches the document until Add commits one
 * whole-chain write; Cancel and dismissal write nothing.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ModifierCatalogSheet(
    session: EditorSession,
    model: InspectorModel,
    onDismiss: () -> Unit,
    onAdded: () -> Unit,
) {
    var query by remember(model.node) { mutableStateOf("") }
    var formEntry by remember(model.node) { mutableStateOf<ModifierCatalogEntry?>(null) }
    val entries = Inspector.filterCatalog(model.modifierCatalog, query)
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Add modifier", style = MaterialTheme.typography.titleLarge)
            val editing = formEntry
            if (editing == null) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("Search modifiers") },
                    singleLine = true,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("modifier-search"),
                )
                Column(
                    modifier =
                        Modifier
                            .heightIn(max = 480.dp)
                            .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (entries.isEmpty()) {
                        Text(
                            "No modifiers match \"$query\".",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                    }
                    entries.groupBy { it.group }.entries.forEach { (group, groupEntries) ->
                        Text(
                            group,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        groupEntries.forEach { entry ->
                            CatalogEntryRow(entry) {
                                if (entry.args.isEmpty()) {
                                    val write =
                                        session.addModifier(model.node, ModifierEntry(entry.type, emptyMap()))
                                    if (write is PropertyWrite.Applied) {
                                        onAdded()
                                    } else {
                                        formEntry = entry
                                    }
                                } else {
                                    formEntry = entry
                                }
                            }
                        }
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text("Cancel")
                }
            } else {
                ModifierAddForm(
                    session = session,
                    model = model,
                    entry = editing,
                    onCancel = { formEntry = null },
                    onDismiss = { formEntry = null },
                    onAdded = onAdded,
                )
            }
        }
    }
    AlertDialog(onDismissRequest = onDismiss, confirmButton = {}, text = { content() })
}

/**
 * One catalog entry: name, type, description and parameter summary, its in-chain mark or its
 * unavailable reason. Unavailable entries are visible and disabled — discoverable beats
 * hidden, and no planner will save a person from an entry that was never offered honestly.
 */
@Composable
private fun CatalogEntryRow(
    entry: ModifierCatalogEntry,
    onPick: () -> Unit,
) {
    val theme = MaterialTheme.colorScheme
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .then(
                    if (entry.available) {
                        Modifier.clickable { onPick() }
                    } else {
                        Modifier.semantics { disabled() }
                    },
                ).semantics { role = Role.Button }
                .testTag("modifier-catalog:${entry.type.value}")
                .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.displayName,
                style = MaterialTheme.typography.titleSmall,
                color = if (entry.available) theme.onSurface else theme.onSurfaceVariant,
            )
            Text(entry.type.value, style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant)
            if (entry.description.isNotBlank()) {
                Text(entry.description, style = MaterialTheme.typography.bodySmall, color = theme.onSurfaceVariant)
            }
            Text(entry.paramSummary, style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant)
            if (entry.inChain > 0) {
                Text("In chain ×${entry.inChain}", style = MaterialTheme.typography.labelSmall, color = theme.primary)
            }
            entry.unavailableReason?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = theme.error)
            }
        }
    }
}

/**
 * The form row for [buffered]: the seeded row re-pointed at the buffered literal, so what
 * the form shows is what Add will write. A cleared buffer entry reverts to the seed.
 */
private fun bufferedRow(
    seeded: PropertyRow,
    buffered: PropertyValue?,
): PropertyRow {
    val value = (buffered as? PropertyValue.Const)?.value ?: return seeded
    return PropertyRow(
        key = seeded.key,
        type = seeded.type,
        required = seeded.required,
        doc = seeded.doc,
        text = seeded.text,
        isExpression = seeded.isExpression,
        editor = seeded.editor,
        resourceKind = seeded.resourceKind,
        resourceOptions = seeded.resourceOptions,
        selectedResourceId =
            (value as? Value.Ref)
                ?.takeIf { it.kind == RefKind.Resource }
                ?.id,
        hint = seeded.hint,
        state =
            when {
                value is Value.Ref && value.kind == RefKind.Resource -> {
                    dev.rotalex.lutter.editor.PropertyRowState
                        .ResourceRef(ResourceId(value.id))
                }

                seeded.state is dev.rotalex.lutter.editor.PropertyRowState.AbsentDefault -> {
                    seeded.state
                }

                else -> {
                    dev.rotalex.lutter.editor.PropertyRowState
                        .Literal(value)
                }
            },
        bindable = seeded.bindable,
        typeLabel = seeded.typeLabel,
        defaultValue = seeded.defaultValue,
        presentConflicts = seeded.presentConflicts,
        enumOptions = seeded.enumOptions,
        iconOptions = seeded.iconOptions,
        tokenOptions = seeded.tokenOptions,
    )
}

/**
 * Every way [args] still cannot be added: a missing required argument, a hard-range
 * violation, or a value of the wrong variant family for its parameter. Empty means valid.
 */
internal fun validateBuffer(
    entry: ModifierCatalogEntry,
    args: Map<PropertyKey, PropertyValue>,
    isPadding: Boolean,
    shape: PaddingShape,
): List<String> {
    val problems = mutableListOf<String>()
    val declared = if (isPadding) entry.args.filter { it.key.value in shape.keys } else entry.args
    for (row in declared) {
        val value = (args[row.key] as? PropertyValue.Const)?.value
        if (row.required && value == null) {
            problems += "${row.key.value} is required"
            continue
        }
        if (value == null) continue
        val hint = row.hint
        if (hint is dev.rotalex.lutter.schema.component.EditorHints.Numeric) {
            val amount = numericAmount(value)
            if (amount != null && hint.hardRange) {
                hint.min?.let {
                    if (amount <
                        it
                    ) {
                        problems +=
                            "${row.key.value} must be at least ${formatNumeric(it, hint)}"
                    }
                }
                hint.max?.let {
                    if (amount >
                        it
                    ) {
                        problems +=
                            "${row.key.value} must be at most ${formatNumeric(it, hint)}"
                    }
                }
            }
        }
        val inner = (row.type as? dev.rotalex.lutter.model.type.TypeRef.Nullable)?.inner ?: row.type
        val wrongVariant =
            when (inner) {
                is dev.rotalex.lutter.model.type.TypeRef.Enum -> {
                    value !is Value.Enum
                }

                is dev.rotalex.lutter.model.type.TypeRef.Url -> {
                    value !is Value.Url
                }

                is dev.rotalex.lutter.model.type.TypeRef.Icon -> {
                    value !is Value.Icon && value !is Value.Ref
                }

                else -> {
                    false
                }
            }
        if (wrongVariant) {
            problems += "${row.key.value} has the wrong kind of value"
        }
    }
    return problems
}

/**
 * The add form for a parameterized modifier: the catalog entry's seeded rows through the
 * same typed controls the inspector uses, buffered locally. Add validates required
 * parameters and outstanding refusals inline and only then dispatches; Cancel returns to
 * the list having written nothing.
 */
@Composable
private fun ModifierAddForm(
    session: EditorSession,
    model: InspectorModel,
    entry: ModifierCatalogEntry,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onAdded: () -> Unit,
) {
    var buffer by remember(entry.type) {
        mutableStateOf(
            entry.args
                .mapNotNull { row -> effectiveLiteral(row)?.let { row.key to PropertyValue.Const(it) } }
                .toMap(),
        )
    }
    var refusal by remember(entry.type) { mutableStateOf<String?>(null) }
    var formError by remember(entry.type) { mutableStateOf<String?>(null) }
    val isPadding = entry.type.value == "layout.padding"
    var shape by remember(entry.type) { mutableStateOf(PaddingShape.All) }
    val document = session.document
    val theme =
        document.theme?.let { document.themes[it] }
            ?: if (document.themes.size == 1) document.themes.values.single() else null
    val swatches = theme?.colors?.map { (role, spec) -> role.value to Value.Color(spec.light) }.orEmpty()
    Column(
        modifier = Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Add ${entry.displayName}", style = MaterialTheme.typography.titleMedium)
        Text(
            entry.type.value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isPadding) {
            PaddingShapeSelector(shape) { shape = it }
        }
        val visibleArgs =
            if (isPadding) {
                entry.args.filter { it.key.value in shape.keys }
            } else {
                entry.args
            }
        visibleArgs.forEach { seededRow ->
            val row = bufferedRow(seededRow, buffer[seededRow.key])
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(row.key.value, style = MaterialTheme.typography.labelLarge)
                TypedControl(
                    row = row,
                    tagPrefix = "modifier-form",
                    onCommit = { value ->
                        buffer =
                            if (value == null) {
                                buffer - row.key
                            } else {
                                buffer + (row.key to PropertyValue.Const(value))
                            }
                        formError = null
                        refusal = null
                    },
                    onRefusal = { message ->
                        refusal = message
                        if (message != null) {
                            buffer = buffer - row.key
                        }
                    },
                    onPickResource = { id ->
                        buffer = buffer + (row.key to PropertyValue.Const(Value.Ref(RefKind.Resource, id.value)))
                    },
                    colorSwatches = swatches,
                )
            }
        }
        refusal?.let {
            Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
        if (refusal == null) {
            formError?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.heightIn(min = 48.dp).testTag("modifier-form-cancel"),
            ) {
                Text("Cancel")
            }
            Spacer(Modifier.weight(1f))
            OutlinedButton(
                onClick = {
                    val args =
                        if (isPadding) {
                            buffer.filterKeys { it.value in shape.keys }
                        } else {
                            buffer
                        }
                    val invalid = validateBuffer(entry, args, isPadding, shape)
                    val missingRequired = invalid.firstOrNull { it.endsWith(" is required") }
                    when {
                        missingRequired != null -> {
                            formError = missingRequired
                        }

                        refusal != null -> {
                            formError = refusal
                        }

                        invalid.isNotEmpty() -> {
                            formError = invalid.joinToString("; ")
                        }

                        else -> {
                            val write = session.addModifier(model.node, ModifierEntry(entry.type, args))
                            if (write is PropertyWrite.Applied) {
                                onAdded()
                            } else {
                                formError = "The editor refused this modifier."
                            }
                        }
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp).testTag("modifier-form-add"),
            ) {
                Text("Add")
            }
        }
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Text("Close")
        }
    }
}
