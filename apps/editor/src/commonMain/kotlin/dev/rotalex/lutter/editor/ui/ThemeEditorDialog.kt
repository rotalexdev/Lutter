package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.STANDARD_ON_PAIRS
import dev.rotalex.lutter.editor.ThemeColorRoles
import dev.rotalex.lutter.editor.contrastRatio
import dev.rotalex.lutter.editor.generateRoles
import dev.rotalex.lutter.model.doc.ColorRole
import dev.rotalex.lutter.model.doc.ColorSpec
import dev.rotalex.lutter.model.doc.ShapeRole
import dev.rotalex.lutter.model.doc.TextRole
import dev.rotalex.lutter.model.doc.ThemeBase
import dev.rotalex.lutter.model.doc.ThemeDecl
import dev.rotalex.lutter.model.doc.TokenName
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ThemeId
import dev.rotalex.lutter.model.type.TokenKind
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.ui.ColorField
import dev.rotalex.lutter.ui.DropdownField
import dev.rotalex.lutter.ui.ExpandableRow
import dev.rotalex.lutter.ui.OverflowMenuButton
import dev.rotalex.lutter.ui.SectionHeader
import dev.rotalex.lutter.ui.SheetOrDialog
import dev.rotalex.lutter.ui.SwitchRow

/**
 * The theme and token editor: themes, colour roles, seed generation, contrast warnings,
 * typography, shapes, dimensions and custom tokens, each edit one undo step through
 * `session.dispatch(Patch)` — never a direct document write.
 *
 * Drafts are held locally per editor open; Apply on a row commits that row's whole-decl
 * replacement once. The light/dark toggle flips only the hypothetical preview document
 * (per the design note: preview swaps light/dark halves; the document is not written).
 * `componentDefaults` has no UI here and is never dropped: every commit carries the
 * untouched declaration fields forward verbatim.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThemeEditorDialog(
    session: EditorSession,
    onDismiss: () -> Unit,
    compact: Boolean = false,
) {
    SheetOrDialog(
        compact = compact,
        onDismiss = onDismiss,
        modifier = Modifier.testTag("theme-editor-sheet"),
    ) {
        ThemeEditorContent(session, onDismiss, compact = compact)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThemeEditorContent(
    session: EditorSession,
    onDismiss: () -> Unit,
    compact: Boolean = false,
) {
    val document = session.document
    var selectedId by remember(document.themes) {
        mutableStateOf(document.theme ?: document.themes.keys.minByOrNull { it.value })
    }
    val decl: ThemeDecl? = selectedId?.let { document.themes[it] }
    var previewDark by remember { mutableStateOf(false) }
    var showSeedPrompt by remember { mutableStateOf(false) }
    var pendingSeed by remember { mutableStateOf<ColorArgb?>(null) }
    val draftNames = remember { mutableStateMapOf<String, String>() }
    val rowHeight = if (compact) 48.dp else 36.dp

    fun commitTheme(
        newDecl: ThemeDecl,
        label: String,
    ) {
        val old = document.themes[newDecl.id] ?: newDecl
        session.applyThemeRecord(old, newDecl, label)
    }

    fun applySeedPrompt(seed: ColorArgb) {
        val current = decl ?: return
        val generated = generateRoles(seed)
        var differ = 0
        for ((role, gen) in generated) {
            val existing = current.colors[role]
            if (existing == null || existing.light != gen.light || (existing.dark ?: existing.light) != gen.dark) {
                differ++
            }
        }
        // Hand-edited roles present and differing: regenerating overwrites them, so ask
        // first and name how many roles differ. An untouched (empty or already equal) set
        // generates directly.
        if (differ > 0 && current.colors.isNotEmpty()) {
            pendingSeed = seed
            showSeedPrompt = true
            return
        }
        commitTheme(
            current.copy(colors = generated.mapValues { (_, g) -> ColorSpec(g.light, g.dark) }),
            "Generate colours from seed",
        )
    }

    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Themes",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    val id = freshThemeId(document)
                    val created = ThemeDecl(id = id, name = "Theme ${document.themes.size + 1}")
                    session.applyThemeRecord(null, created, "Create theme")
                    selectedId = id
                },
                modifier = Modifier.heightIn(min = rowHeight).testTag("theme-create"),
            ) { Text("New theme") }
        }
        if (document.themes.isEmpty()) {
            Text(
                "No themes declared. Create one to edit colour roles and tokens.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        for ((id, themeDecl) in document.themes.toSortedMap(compareBy<ThemeId> { it.value })) {
            val isSelected = selectedId == id
            val isDocumentTheme = document.theme == id
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = rowHeight),
            ) {
                RadioButton(
                    selected = isSelected,
                    onClick = { selectedId = id },
                    modifier = Modifier.testTag("theme-row-radio:${id.value}"),
                )
                Column(Modifier.weight(1f)) {
                    Text(themeDecl.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (isDocumentTheme) {
                            "Selected theme"
                        } else {
                            id.value
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OverflowMenuButton(
                    tag = "theme-overflow:${id.value}",
                    description = "Theme actions for ${themeDecl.name}",
                    touchTarget = rowHeight,
                ) { close ->
                    DropdownMenuItem(
                        text = { Text("Duplicate") },
                        onClick = {
                            close()
                            val copyId = freshThemeId(document)
                            session.applyThemeRecord(
                                null,
                                themeDecl.copy(id = copyId, name = "${themeDecl.name} copy"),
                                "Duplicate theme",
                            )
                            selectedId = copyId
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (isDocumentTheme) "Selected theme cannot be deleted" else "Delete") },
                        enabled = !isDocumentTheme,
                        onClick = {
                            close()
                            session.applyThemeRecord(themeDecl, null, "Delete theme")
                            if (selectedId == id) {
                                selectedId = document.themes.keys.minByOrNull { it.value }
                            }
                        },
                    )
                }
            }
        }
        if (decl != null) {
            Text("Rename", style = MaterialTheme.typography.labelMedium)
            OutlinedTextField(
                value = draftNames["theme-name"] ?: decl.name,
                onValueChange = { draftNames["theme-name"] = it },
                label = { Text("Theme name") },
                singleLine = true,
                modifier =
                    Modifier.fillMaxWidth().heightIn(min = rowHeight).testTag("theme-name-field"),
            )
            TextButton(
                onClick = {
                    val newName = (draftNames["theme-name"] ?: decl.name).trim()
                    if (newName.isNotBlank() && newName != decl.name) {
                        commitTheme(decl.copy(name = newName), "Rename theme")
                    }
                },
                modifier = Modifier.heightIn(min = rowHeight).testTag("theme-rename-apply"),
            ) { Text("Apply name") }
        }
        SectionHeader(title = "Document theme") {}
        val selectionOptions: List<ThemeId?> = listOf(null) + document.themes.keys.sortedBy { it.value }
        DropdownField(
            value = document.theme,
            label = { picked -> picked?.let { document.themes[it]?.name ?: it.value } ?: "None" },
            options = selectionOptions,
            onSelect = { picked -> session.setDocumentTheme(picked) },
            tag = "theme-selection",
            compact = compact,
        )
        if (document.theme == null && document.themes.size > 1) {
            Text(
                "No theme selected: with several themes declared, custom tokens become " +
                    "token.unknown until a theme is selected.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("theme-none-warning"),
            )
        }
        SwitchRow(
            label = "Dark preview",
            consequence =
                if (previewDark) {
                    "The preview shows the dark scheme; the document is not written."
                } else {
                    "The preview shows the light scheme; the document is not written."
                },
            checked = previewDark,
            onCheckedChange = { previewDark = it },
            switchTag = "theme-preview-dark",
        )
        if (decl != null) {
            val resolved = resolvedColors(decl)
            SectionHeader(title = "Seed") {}
            var seedHex by remember(decl.id) { mutableStateOf("#FF6750A4") }
            var seedError by remember(decl.id) { mutableStateOf<String?>(null) }
            OutlinedTextField(
                value = seedHex,
                onValueChange = { seedHex = it },
                label = { Text("Seed colour #AARRGGBB") },
                isError = seedError != null,
                supportingText = seedError?.let { message -> { Text(message) } },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = rowHeight).testTag("theme-seed-hex"),
            )
            TextButton(
                onClick = {
                    val parsed =
                        dev.rotalex.lutter.ui
                            .parseHexColor(seedHex, allowAlpha = true)
                    if (parsed == null) {
                        seedError = "Expected #RRGGBB or #AARRGGBB"
                    } else {
                        seedError = null
                        applySeedPrompt(ColorArgb(parsed))
                    }
                },
                modifier = Modifier.heightIn(min = rowHeight).testTag("theme-seed-generate"),
            ) { Text("Generate from seed") }
            Text(
                "Seed derivation is HSL-based own code, not Material Color Utilities (HCT): " +
                    "the seed anchors primary, hues rotate deterministically, and the result is " +
                    "an explicit override set — same seed always generates the same roles.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SectionHeader(title = "Colour roles") {}
            val baseline = baselineColors()
            for (roleName in ThemeColorRoles) {
                val role = ColorRole(roleName)
                val spec = decl.colors[role]
                val inheritedLight = baseline[roleName]?.first ?: ColorArgb.rgb(0, 0, 0)
                val inheritedDark = baseline[roleName]?.second ?: ColorArgb.rgb(0, 0, 0)
                val shownLight = spec?.light ?: inheritedLight
                val shownDark = (spec?.dark ?: spec?.light) ?: inheritedDark
                var expanded by remember(roleName, decl.id) { mutableStateOf(false) }
                ExpandableRow(
                    expanded = expanded,
                    onToggle = { expanded = !expanded },
                    headerTag = "theme-role-row:$roleName",
                    header = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().heightIn(min = rowHeight),
                        ) {
                            Text(roleName, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            SwatchDot(argb = shownLight.argb)
                            Spacer(Modifier.width(4.dp))
                            SwatchDot(argb = shownDark.argb)
                            if (spec == null) {
                                Text(
                                    "Inherited",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                ) {
                    ColorRoleEditor(
                        roleName = roleName,
                        spec = spec,
                        inheritedLight = inheritedLight,
                        inheritedDark = inheritedDark,
                        rowHeight = rowHeight,
                        onCommit = { newSpec ->
                            commitTheme(decl.copy(colors = decl.colors + (role to newSpec)), "Edit colour $roleName")
                        },
                        onClear = {
                            val next = decl.colors - role
                            commitTheme(decl.copy(colors = next), "Clear colour $roleName")
                        },
                    )
                }
            }
            val unknownRoles = decl.colors.keys.filter { it.value !in ThemeColorRoles }
            for (role in unknownRoles.sortedBy { it.value }) {
                val spec = decl.colors.getValue(role)
                var expanded by remember(role.value, decl.id) { mutableStateOf(false) }
                ExpandableRow(
                    expanded = expanded,
                    onToggle = { expanded = !expanded },
                    headerTag = "theme-role-row:${role.value}",
                    header = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().heightIn(min = rowHeight),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(role.value, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Unknown role — token.unknown",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            SwatchDot(argb = spec.light.argb)
                        }
                    },
                ) {
                    ColorRoleEditor(
                        roleName = role.value,
                        spec = spec,
                        inheritedLight = spec.light,
                        inheritedDark = spec.dark ?: spec.light,
                        rowHeight = rowHeight,
                        onCommit = { newSpec ->
                            commitTheme(
                                decl.copy(colors = decl.colors + (role to newSpec)),
                                "Edit colour ${role.value}",
                            )
                        },
                        onClear = {
                            commitTheme(decl.copy(colors = decl.colors - role), "Clear colour ${role.value}")
                        },
                    )
                }
            }
            ContrastWarnings(decl, resolved)
            TokenMapSection(
                title = "Dimensions",
                entries =
                    decl.dimensions.entries
                        .sortedBy { it.key.value }
                        .map { it.key.value to it.value.v.toString() },
                rowHeight = rowHeight,
                tagPrefix = "theme-dimensions",
                onAdd = { name, _ -> },
                onRename = { oldName, newName -> renameDimension(session, decl, oldName, newName) },
                onRemove = { name ->
                    commitTheme(decl.copy(dimensions = decl.dimensions - TokenName(name)), "Remove dimension $name")
                },
                onValue = { name, raw ->
                    val parsed = raw.trim().toFloatOrNull()
                    if (parsed != null) {
                        commitTheme(
                            decl.copy(dimensions = decl.dimensions + (TokenName(name) to Value.Dp(parsed))),
                            "Edit dimension $name",
                        )
                    }
                },
                addValue = { name ->
                    commitTheme(
                        decl.copy(dimensions = decl.dimensions + (TokenName(name) to Value.Dp(8f))),
                        "Add dimension $name",
                    )
                },
                countReferences = { name -> countTokenReferences(document, TokenKind.Dimension, name) },
            )
            TokenMapSection(
                title = "Custom tokens",
                entries =
                    decl.custom.entries
                        .sortedBy { it.key.value }
                        .map { it.key.value to valueLabel(it.value) },
                rowHeight = rowHeight,
                tagPrefix = "theme-custom",
                onAdd = { name, _ -> },
                onRename = { oldName, newName -> renameCustom(session, decl, oldName, newName) },
                onRemove = { name ->
                    commitTheme(decl.copy(custom = decl.custom - TokenName(name)), "Remove token $name")
                },
                onValue = { name, raw ->
                    val parsed = parseCustomValue(raw)
                    if (parsed != null) {
                        commitTheme(
                            decl.copy(custom = decl.custom + (TokenName(name) to parsed)),
                            "Edit token $name",
                        )
                    }
                },
                addValue = { name ->
                    commitTheme(
                        decl.copy(custom = decl.custom + (TokenName(name) to Value.Str(""))),
                        "Add token $name",
                    )
                },
                countReferences = { name -> countTokenReferences(document, TokenKind.Color, name) },
            )
            TypographySection(session, decl, rowHeight, ::commitTheme)
            ShapesSection(session, decl, rowHeight, ::commitTheme)
        }
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = rowHeight).testTag("theme-close"),
            ) { Text("Close") }
        }
    }
    if (showSeedPrompt) {
        val seed = pendingSeed ?: ColorArgb.parse("#FF6750A4")
        val currentDecl = decl
        val differ =
            if (currentDecl == null) {
                0
            } else {
                generateRoles(seed).count { (role, gen) ->
                    val existing = currentDecl.colors[role]
                    existing == null || existing.light != gen.light || (existing.dark ?: existing.light) != gen.dark
                }
            }
        AlertDialog(
            onDismissRequest = { showSeedPrompt = false },
            title = { Text("Overwrite colour roles?") },
            text = {
                Text(
                    "Generating from this seed changes $differ colour role(s) you edited by hand. Discard those edits?",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSeedPrompt = false
                        val d = decl ?: return@Button
                        commitTheme(
                            d.copy(colors = generateRoles(seed).mapValues { (_, g) -> ColorSpec(g.light, g.dark) }),
                            "Generate colours from seed",
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("theme-seed-confirm"),
                ) { Text("Overwrite roles") }
            },
            dismissButton = {
                TextButton(
                    onClick = { showSeedPrompt = false },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("theme-seed-cancel"),
                ) { Text("Keep my edits") }
            },
            modifier = Modifier.testTag("theme-seed-prompt"),
        )
    }
}

@Composable
private fun SwatchDot(argb: Int) {
    Box(
        Modifier
            .size(28.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
            .background(Color(argb), RoundedCornerShape(6.dp)),
    )
}

@Composable
private fun ColorRoleEditor(
    roleName: String,
    spec: ColorSpec?,
    inheritedLight: ColorArgb,
    inheritedDark: ColorArgb,
    rowHeight: androidx.compose.ui.unit.Dp,
    onCommit: (ColorSpec) -> Unit,
    onClear: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Light: ${spec?.light?.toHexString() ?: inheritedLight.toHexString() + " (inherited)"}",
            style = MaterialTheme.typography.bodySmall,
        )
        ColorField(
            argb = (spec?.light ?: inheritedLight).argb,
            onApply = { picked ->
                onCommit(ColorSpec(ColorArgb(picked), spec?.dark))
            },
            allowAlpha = true,
            tag = "theme-color-light-$roleName",
        )
        Text(
            "Dark: ${(spec?.dark ?: spec?.light)?.toHexString() ?: inheritedDark.toHexString() + " (inherited)"}",
            style = MaterialTheme.typography.bodySmall,
        )
        ColorField(
            argb = ((spec?.dark ?: spec?.light) ?: inheritedDark).argb,
            onApply = { picked ->
                val base = spec ?: ColorSpec(inheritedLight, null)
                onCommit(base.copy(dark = ColorArgb(picked)))
            },
            allowAlpha = true,
            tag = "theme-color-dark-$roleName",
        )
        if (spec != null) {
            Row {
                TextButton(
                    onClick = { onClear() },
                    modifier = Modifier.heightIn(min = rowHeight).testTag("theme-color-clear-$roleName"),
                ) { Text("Clear override") }
                if (spec.dark != null) {
                    TextButton(
                        onClick = {
                            onCommit(spec.copy(dark = null))
                        },
                        modifier = Modifier.heightIn(min = rowHeight).testTag("theme-color-clear-dark-$roleName"),
                    ) { Text("Clear dark") }
                }
            }
        }
    }
}

@Composable
private fun ContrastWarnings(
    decl: ThemeDecl,
    resolved: Map<String, Pair<ColorArgb, ColorArgb>>,
) {
    val warnings =
        STANDARD_ON_PAIRS.flatMap { (onRole, role) ->
            val onPair = resolved[onRole]
            val basePair = resolved[role]
            if (onPair == null || basePair == null) {
                emptyList()
            } else {
                buildList {
                    val lightRatio = contrastRatio(onPair.first, basePair.first)
                    if (lightRatio < 4.5) add("$onRole on $role (light): %.2f:1".format(lightRatio))
                    val darkRatio = contrastRatio(onPair.second, basePair.second)
                    if (darkRatio < 4.5) add("$onRole on $role (dark): %.2f:1".format(darkRatio))
                }
            }
        }
    if (warnings.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (warning in warnings) {
                Text(
                    "Contrast warning: $warning — below 4.5:1",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("theme-contrast-warning"),
                )
            }
        }
    }
}

@Composable
private fun TokenMapSection(
    title: String,
    entries: List<Pair<String, String>>,
    rowHeight: androidx.compose.ui.unit.Dp,
    tagPrefix: String,
    onAdd: (String, Unit) -> Unit,
    onRename: (String, String) -> RenameOutcome,
    onRemove: (String) -> Unit,
    onValue: (String, String) -> Unit,
    addValue: (String) -> Unit,
    countReferences: (String) -> Int,
) {
    var newName by remember(tagPrefix) { mutableStateOf("") }
    var addError by remember(tagPrefix) { mutableStateOf<String?>(null) }
    SectionHeader(title = title) {}
    for ((name, value) in entries) {
        var renameDraft by remember(name, tagPrefix) { mutableStateOf(name) }
        var valueDraft by remember(name, tagPrefix) { mutableStateOf(value) }
        var message by remember(name, tagPrefix) { mutableStateOf<String?>(null) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                OverflowMenuButton(
                    tag = "$tagPrefix-overflow:$name",
                    description = "Token actions for $name",
                    touchTarget = rowHeight,
                ) { close ->
                    DropdownMenuItem(
                        text = { Text("Remove") },
                        onClick = {
                            close()
                            onRemove(name)
                        },
                    )
                }
            }
            OutlinedTextField(
                value = renameDraft,
                onValueChange = { renameDraft = it },
                label = { Text("Name") },
                singleLine = true,
                isError = message != null,
                supportingText = message?.let { text -> { Text(text) } },
                modifier =
                    Modifier.fillMaxWidth().heightIn(min = rowHeight).testTag("$tagPrefix-rename:$name"),
            )
            TextButton(
                onClick = {
                    val trimmed = renameDraft.trim()
                    when {
                        trimmed.isBlank() -> {
                            message = "Name cannot be blank"
                        }

                        trimmed == name -> {
                            message = null
                        }

                        entries.any { it.first == trimmed } -> {
                            message = "A token named '$trimmed' already exists"
                        }

                        else -> {
                            val refs = countReferences(name)
                            message =
                                when (val outcome = onRename(name, trimmed)) {
                                    is RenameOutcome.Blocked -> outcome.reason
                                    RenameOutcome.Done -> null
                                }
                            if (refs > 0 && message == null) {
                                message = "Renamed"
                            }
                        }
                    }
                },
                modifier = Modifier.heightIn(min = rowHeight).testTag("$tagPrefix-rename-apply:$name"),
            ) { Text("Rename") }
            OutlinedTextField(
                value = valueDraft,
                onValueChange = { valueDraft = it },
                label = { Text("Value") },
                singleLine = true,
                modifier =
                    Modifier.fillMaxWidth().heightIn(min = rowHeight).testTag("$tagPrefix-value:$name"),
            )
            TextButton(
                onClick = { onValue(name, valueDraft) },
                modifier = Modifier.heightIn(min = rowHeight).testTag("$tagPrefix-value-apply:$name"),
            ) { Text("Apply value") }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text("New token name") },
            singleLine = true,
            isError = addError != null,
            supportingText = addError?.let { text -> { Text(text) } },
            modifier =
                Modifier.weight(1f).heightIn(min = rowHeight).testTag("$tagPrefix-add-name"),
        )
        TextButton(
            onClick = {
                val trimmed = newName.trim()
                when {
                    trimmed.isBlank() -> {
                        addError = "Name cannot be blank"
                    }

                    entries.any { it.first == trimmed } -> {
                        addError = "A token named '$trimmed' already exists"
                    }

                    else -> {
                        addError = null
                        addValue(trimmed)
                        newName = ""
                    }
                }
            },
            modifier = Modifier.heightIn(min = rowHeight).testTag("$tagPrefix-add"),
        ) { Text("Add") }
    }
}

private sealed interface RenameOutcome {
    data object Done : RenameOutcome

    data class Blocked(
        val reason: String,
    ) : RenameOutcome
}

@Composable
private fun TypographySection(
    session: EditorSession,
    decl: ThemeDecl,
    rowHeight: androidx.compose.ui.unit.Dp,
    commitTheme: (ThemeDecl, String) -> Unit,
) {
    var newRole by remember(decl.id) { mutableStateOf("") }
    var addError by remember(decl.id) { mutableStateOf<String?>(null) }
    SectionHeader(title = "Typography") {}
    for ((role, spec) in decl.typography.entries.sortedBy { it.key.value }) {
        var draft by remember(role.value, decl.id) {
            mutableStateOf(spec.entries.joinToString(", ") { "${'$'}{it.key.value}=${'$'}{valueLabel(it.value)}" })
        }
        var message by remember(role.value, decl.id) { mutableStateOf<String?>(null) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(role.value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                OverflowMenuButton(
                    tag = "theme-typography-overflow:${role.value}",
                    description = "Typography actions for ${role.value}",
                    touchTarget = rowHeight,
                ) { close ->
                    DropdownMenuItem(
                        text = { Text("Remove") },
                        onClick = {
                            close()
                            commitTheme(
                                decl.copy(typography = decl.typography - role),
                                "Remove typography ${role.value}",
                            )
                        },
                    )
                }
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text("Properties key=value, …") },
                singleLine = true,
                isError = message != null,
                supportingText = message?.let { text -> { Text(text) } },
                modifier =
                    Modifier.fillMaxWidth().heightIn(min = rowHeight).testTag("theme-typography-value:${role.value}"),
            )
            TextButton(
                onClick = {
                    val parsed = parseSpecText(draft)
                    if (parsed == null) {
                        message = "Expected key=value entries, e.g. fontSize=16"
                    } else {
                        message = null
                        commitTheme(
                            decl.copy(typography = decl.typography + (role to parsed)),
                            "Edit typography ${role.value}",
                        )
                    }
                },
                modifier = Modifier.heightIn(min = rowHeight).testTag("theme-typography-apply:${role.value}"),
            ) { Text("Apply") }
            RenameRow(
                current = role.value,
                existing = decl.typography.keys.map { it.value },
                tagPrefix = "theme-typography",
                rowHeight = rowHeight,
                countReferences = { countTokenReferences(session.document, TokenKind.Typography, it) },
                onRename = { oldName, newName ->
                    val refs = countTokenReferences(session.document, TokenKind.Typography, oldName)
                    if (refs > 0) {
                        RenameOutcome.Blocked("Referenced by $refs node(s); rename blocked")
                    } else {
                        val specValue = decl.typography[TextRole(oldName)] ?: emptyMap()
                        val next = decl.typography - TextRole(oldName) + (TextRole(newName) to specValue)
                        commitTheme(decl.copy(typography = next), "Rename typography $oldName")
                        RenameOutcome.Done
                    }
                },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = newRole,
            onValueChange = { newRole = it },
            label = { Text("New typography role") },
            singleLine = true,
            isError = addError != null,
            supportingText = addError?.let { text -> { Text(text) } },
            modifier = Modifier.weight(1f).heightIn(min = rowHeight).testTag("theme-typography-add-name"),
        )
        TextButton(
            onClick = {
                val trimmed = newRole.trim()
                when {
                    trimmed.isBlank() -> {
                        addError = "Name cannot be blank"
                    }

                    decl.typography.containsKey(TextRole(trimmed)) -> {
                        addError =
                            "A role named '$trimmed' already exists"
                    }

                    else -> {
                        addError = null
                        commitTheme(
                            decl.copy(typography = decl.typography + (TextRole(trimmed) to emptyMap())),
                            "Add typography $trimmed",
                        )
                        newRole = ""
                    }
                }
            },
            modifier = Modifier.heightIn(min = rowHeight).testTag("theme-typography-add"),
        ) { Text("Add") }
    }
}

@Composable
private fun ShapesSection(
    session: EditorSession,
    decl: ThemeDecl,
    rowHeight: androidx.compose.ui.unit.Dp,
    commitTheme: (ThemeDecl, String) -> Unit,
) {
    var newRole by remember(decl.id) { mutableStateOf("") }
    var addError by remember(decl.id) { mutableStateOf<String?>(null) }
    SectionHeader(title = "Shapes") {}
    for ((role, spec) in decl.shapes.entries.sortedBy { it.key.value }) {
        var draft by remember(role.value, decl.id) {
            mutableStateOf(spec.entries.joinToString(", ") { "${'$'}{it.key.value}=${'$'}{valueLabel(it.value)}" })
        }
        var message by remember(role.value, decl.id) { mutableStateOf<String?>(null) }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(role.value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                OverflowMenuButton(
                    tag = "theme-shapes-overflow:${role.value}",
                    description = "Shape actions for ${role.value}",
                    touchTarget = rowHeight,
                ) { close ->
                    DropdownMenuItem(
                        text = { Text("Remove") },
                        onClick = {
                            close()
                            commitTheme(decl.copy(shapes = decl.shapes - role), "Remove shape ${role.value}")
                        },
                    )
                }
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text("Properties key=value, …") },
                singleLine = true,
                isError = message != null,
                supportingText = message?.let { text -> { Text(text) } },
                modifier =
                    Modifier.fillMaxWidth().heightIn(min = rowHeight).testTag("theme-shapes-value:${role.value}"),
            )
            TextButton(
                onClick = {
                    val parsed = parseSpecText(draft)
                    if (parsed == null) {
                        message = "Expected key=value entries, e.g. cornerRadius=8"
                    } else {
                        message = null
                        commitTheme(decl.copy(shapes = decl.shapes + (role to parsed)), "Edit shape ${role.value}")
                    }
                },
                modifier = Modifier.heightIn(min = rowHeight).testTag("theme-shapes-apply:${role.value}"),
            ) { Text("Apply") }
            RenameRow(
                current = role.value,
                existing = decl.shapes.keys.map { it.value },
                tagPrefix = "theme-shapes",
                rowHeight = rowHeight,
                countReferences = { countTokenReferences(session.document, TokenKind.Shape, it) },
                onRename = { oldName, newName ->
                    val refs = countTokenReferences(session.document, TokenKind.Shape, oldName)
                    if (refs > 0) {
                        RenameOutcome.Blocked("Referenced by $refs node(s); rename blocked")
                    } else {
                        val specValue = decl.shapes[ShapeRole(oldName)] ?: emptyMap()
                        val next = decl.shapes - ShapeRole(oldName) + (ShapeRole(newName) to specValue)
                        commitTheme(decl.copy(shapes = next), "Rename shape $oldName")
                        RenameOutcome.Done
                    }
                },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = newRole,
            onValueChange = { newRole = it },
            label = { Text("New shape role") },
            singleLine = true,
            isError = addError != null,
            supportingText = addError?.let { text -> { Text(text) } },
            modifier = Modifier.weight(1f).heightIn(min = rowHeight).testTag("theme-shapes-add-name"),
        )
        TextButton(
            onClick = {
                val trimmed = newRole.trim()
                when {
                    trimmed.isBlank() -> {
                        addError = "Name cannot be blank"
                    }

                    decl.shapes.containsKey(ShapeRole(trimmed)) -> {
                        addError = "A role named '$trimmed' already exists"
                    }

                    else -> {
                        addError = null
                        commitTheme(
                            decl.copy(shapes = decl.shapes + (ShapeRole(trimmed) to emptyMap())),
                            "Add shape $trimmed",
                        )
                        newRole = ""
                    }
                }
            },
            modifier = Modifier.heightIn(min = rowHeight).testTag("theme-shapes-add"),
        ) { Text("Add") }
    }
}

@Composable
private fun RenameRow(
    current: String,
    existing: List<String>,
    tagPrefix: String,
    rowHeight: androidx.compose.ui.unit.Dp,
    countReferences: (String) -> Int,
    onRename: (String, String) -> RenameOutcome,
) {
    var draft by remember(current, tagPrefix) { mutableStateOf(current) }
    var message by remember(current, tagPrefix) { mutableStateOf<String?>(null) }
    OutlinedTextField(
        value = draft,
        onValueChange = { draft = it },
        label = { Text("Name") },
        singleLine = true,
        isError = message != null,
        supportingText = message?.let { text -> { Text(text) } },
        modifier = Modifier.fillMaxWidth().heightIn(min = rowHeight).testTag("$tagPrefix-rename:$current"),
    )
    TextButton(
        onClick = {
            val trimmed = draft.trim()
            when {
                trimmed.isBlank() -> {
                    message = "Name cannot be blank"
                }

                trimmed == current -> {
                    message = null
                }

                trimmed in existing -> {
                    message = "A token named '$trimmed' already exists"
                }

                else -> {
                    message =
                        when (val outcome = onRename(current, trimmed)) {
                            is RenameOutcome.Blocked -> outcome.reason
                            RenameOutcome.Done -> null
                        }
                }
            }
        },
        modifier = Modifier.heightIn(min = rowHeight).testTag("$tagPrefix-rename-apply:$current"),
    ) { Text("Rename") }
}

private fun renameDimension(
    session: EditorSession,
    decl: ThemeDecl,
    oldName: String,
    newName: String,
): RenameOutcome {
    val refs = countTokenReferences(session.document, TokenKind.Dimension, oldName)
    if (refs > 0) return RenameOutcome.Blocked("Referenced by $refs node(s); rename blocked")
    val value = decl.dimensions[TokenName(oldName)] ?: return RenameOutcome.Done
    val next = decl.dimensions - TokenName(oldName) + (TokenName(newName) to value)
    session.applyThemeRecord(decl, decl.copy(dimensions = next), "Rename dimension $oldName")
    return RenameOutcome.Done
}

private fun renameCustom(
    session: EditorSession,
    decl: ThemeDecl,
    oldName: String,
    newName: String,
): RenameOutcome {
    val refs = countTokenReferences(session.document, TokenKind.Color, oldName)
    if (refs > 0) return RenameOutcome.Blocked("Referenced by $refs node(s); rename blocked")
    val value = decl.custom[TokenName(oldName)] ?: return RenameOutcome.Done
    val next = decl.custom - TokenName(oldName) + (TokenName(newName) to value)
    session.applyThemeRecord(decl, decl.copy(custom = next), "Rename token $oldName")
    return RenameOutcome.Done
}

internal fun resolvedColors(decl: ThemeDecl): Map<String, Pair<ColorArgb, ColorArgb>> {
    val baseline = baselineColors()
    return ThemeColorRoles.associateWith { role ->
        val spec = decl.colors[ColorRole(role)]
        val (baseLight, baseDark) = baseline[role] ?: (ColorArgb.rgb(0, 0, 0) to ColorArgb.rgb(255, 255, 255))
        (spec?.light ?: baseLight) to ((spec?.dark ?: spec?.light) ?: baseDark)
    }
}

internal fun baselineColors(): Map<String, Pair<ColorArgb, ColorArgb>> =
    mapOf(
        "primary" to (ColorArgb.parse("#FF6750A4") to ColorArgb.parse("#FFD0BCFF")),
        "onPrimary" to (ColorArgb.parse("#FFFFFFFF") to ColorArgb.parse("#FF381E72")),
        "primaryContainer" to (ColorArgb.parse("#FFEADDFF") to ColorArgb.parse("#FF4F378B")),
        "onPrimaryContainer" to (ColorArgb.parse("#FF21005D") to ColorArgb.parse("#FFEADDFF")),
        "inversePrimary" to (ColorArgb.parse("#FFD0BCFF") to ColorArgb.parse("#FF6750A4")),
        "secondary" to (ColorArgb.parse("#FF625B71") to ColorArgb.parse("#FFCCC2DC")),
        "onSecondary" to (ColorArgb.parse("#FFFFFFFF") to ColorArgb.parse("#FF332D41")),
        "secondaryContainer" to (ColorArgb.parse("#FFE8DEF8") to ColorArgb.parse("#FF4A4458")),
        "onSecondaryContainer" to (ColorArgb.parse("#FF1D192B") to ColorArgb.parse("#FFE8DEF8")),
        "tertiary" to (ColorArgb.parse("#FF7D5260") to ColorArgb.parse("#FFEFB8C8")),
        "onTertiary" to (ColorArgb.parse("#FFFFFFFF") to ColorArgb.parse("#FF633B48")),
        "tertiaryContainer" to (ColorArgb.parse("#FFFFD8E4") to ColorArgb.parse("#FF633B48")),
        "onTertiaryContainer" to (ColorArgb.parse("#FF31111D") to ColorArgb.parse("#FFFFD8E4")),
        "background" to (ColorArgb.parse("#FFFEF7FF") to ColorArgb.parse("#FF141218")),
        "onBackground" to (ColorArgb.parse("#FF1D1B20") to ColorArgb.parse("#FFFEF7FF")),
        "surface" to (ColorArgb.parse("#FFFEF7FF") to ColorArgb.parse("#FF141218")),
        "onSurface" to (ColorArgb.parse("#FF1D1B20") to ColorArgb.parse("#FFE6E0E9")),
        "surfaceVariant" to (ColorArgb.parse("#FFE6E0E9") to ColorArgb.parse("#FF49454F")),
        "onSurfaceVariant" to (ColorArgb.parse("#FF44474F") to ColorArgb.parse("#FFCAC4D0")),
        "surfaceTint" to (ColorArgb.parse("#FF6750A4") to ColorArgb.parse("#FFD0BCFF")),
        "inverseSurface" to (ColorArgb.parse("#FF322F35") to ColorArgb.parse("#FFE6E0E9")),
        "inverseOnSurface" to (ColorArgb.parse("#FFF5EFF7") to ColorArgb.parse("#FF322F35")),
        "error" to (ColorArgb.parse("#FFBA1A1A") to ColorArgb.parse("#FFFFB4AB")),
        "onError" to (ColorArgb.parse("#FFFFFFFF") to ColorArgb.parse("#FF690005")),
        "errorContainer" to (ColorArgb.parse("#FFFFDAD6") to ColorArgb.parse("#FF93000A")),
        "onErrorContainer" to (ColorArgb.parse("#FF410002") to ColorArgb.parse("#FFFFDAD6")),
        "outline" to (ColorArgb.parse("#FF79747E") to ColorArgb.parse("#FF938F99")),
        "outlineVariant" to (ColorArgb.parse("#FFCAC4D0") to ColorArgb.parse("#FF49454F")),
        "scrim" to (ColorArgb.parse("#FF000000") to ColorArgb.parse("#FF000000")),
        "surfaceBright" to (ColorArgb.parse("#FFFEF7FF") to ColorArgb.parse("#FF141218")),
        "surfaceContainer" to (ColorArgb.parse("#FFF3EDF7") to ColorArgb.parse("#FF211F26")),
        "surfaceContainerHigh" to (ColorArgb.parse("#FFECE6F0") to ColorArgb.parse("#FF2B2930")),
        "surfaceContainerHighest" to (ColorArgb.parse("#FFE6E0E9") to ColorArgb.parse("#FF322F35")),
        "surfaceContainerLow" to (ColorArgb.parse("#FFF7F2FA") to ColorArgb.parse("#FF1D1B20")),
        "surfaceContainerLowest" to (ColorArgb.parse("#FFFFFFFF") to ColorArgb.parse("#FF0F0D13")),
        "surfaceDim" to (ColorArgb.parse("#FFDED8E1") to ColorArgb.parse("#FF141218")),
    )

internal fun freshThemeId(document: UiDocument): ThemeId {
    var n = document.themes.size + 1
    while (true) {
        val candidate = ThemeId("theme$n")
        if (candidate !in document.themes) return candidate
        n++
    }
}

internal fun countTokenReferences(
    document: UiDocument,
    kind: TokenKind,
    name: String,
): Int {
    var count = 0

    fun visit(value: Value) {
        when (value) {
            is Value.Token -> {
                if (value.kind == kind && value.name == name) count++
            }

            is Value.ListOf -> {
                value.items.forEach(::visit)
            }

            is Value.MapOf -> {
                visit(value.value)
                value.entries.values.forEach(::visit)
            }

            is Value.Obj -> {
                value.fields.values.forEach(::visit)
            }

            else -> {
                Unit
            }
        }
    }

    fun visitProp(prop: PropertyValue) {
        when (prop) {
            is PropertyValue.Const -> visit(prop.value)
            is PropertyValue.Computed -> Unit
        }
    }
    for (id in document.nodes.ids()) {
        val node = document.nodes.require(id)
        node.props.values.forEach(::visitProp)
        node.modifiers.forEach { modifier -> modifier.args.values.forEach(::visitProp) }
    }
    return count
}

internal fun valueLabel(value: Value): String =
    when (value) {
        is Value.Str -> value.v
        is Value.Dp -> value.v.toString()
        is Value.Sp -> value.v.toString()
        is Value.Bool -> value.v.toString()
        is Value.Color -> value.argb.toHexString()
        is Value.Enum -> value.entry
        is Value.Url -> value.v
        else -> value.toString()
    }

internal fun parseCustomValue(raw: String): Value? {
    val trimmed = raw.trim()
    if (trimmed.startsWith("#")) {
        val parsed =
            dev.rotalex.lutter.ui
                .parseHexColor(trimmed, allowAlpha = true) ?: return null
        return Value.Color(ColorArgb(parsed))
    }
    val dp = trimmed.removeSuffix("dp").trim().toFloatOrNull()
    if (dp != null && (trimmed.endsWith("dp") || trimmed.toFloatOrNull() != null)) {
        return if (trimmed.endsWith("dp")) Value.Dp(dp) else Value.Dp(dp)
    }
    return when (trimmed) {
        "true" -> Value.Bool(true)
        "false" -> Value.Bool(false)
        else -> Value.Str(trimmed)
    }
}

internal fun parseSpecText(raw: String): Map<PropertyKey, Value>? {
    if (raw.isBlank()) return emptyMap()
    val out = mutableMapOf<PropertyKey, Value>()
    for (part in raw.split(",")) {
        val entry = part.trim()
        if (entry.isEmpty()) continue
        val eq = entry.indexOf('=')
        if (eq <= 0) return null
        val key = PropertyKey(entry.substring(0, eq).trim())
        val parsed = parseCustomValue(entry.substring(eq + 1)) ?: return null
        out[key] = parsed
    }
    return out
}

internal fun previewDocumentForTheme(
    document: UiDocument,
    dark: Boolean,
): UiDocument {
    val selected =
        document.theme?.let { document.themes[it] }
            ?: document.themes.values.singleOrNull()
            ?: return document
    val swapped =
        selected.colors.mapValues { (_, spec) ->
            ColorSpec(
                light = spec.dark ?: spec.light,
                dark = if (dark) spec.light else spec.dark,
            )
        }
    // Dark preview: light half shows the dark scheme. Light preview: original.
    val themed =
        if (dark) {
            selected.copy(colors = swapped)
        } else {
            selected
        }
    return document.copy(themes = document.themes + (selected.id to themed))
}
