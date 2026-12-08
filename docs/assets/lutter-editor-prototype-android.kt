package prototype

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.ui.tooling.preview.Preview

private val Seed = Color(0xFF2E7D32)

/**
 * The dark scheme derived from [Seed] following Material 3's tonal roles: primary and the
 * containers step along the seed's hue, secondary desaturates it, tertiary rotates toward
 * teal, and the surfaces are green-tinted neutrals stepped by surface container tone.
 */
private val DarkScheme = darkColorScheme(
    primary = Color(0xFF81C784),
    onPrimary = Color(0xFF0F3D14),
    primaryContainer = Color(0xFF1B5E20),
    onPrimaryContainer = Color(0xFFA5D6A7),
    secondary = Color(0xFFB0C4AE),
    onSecondary = Color(0xFF1C2B1C),
    secondaryContainer = Color(0xFF2F4330),
    onSecondaryContainer = Color(0xFFC9D9C5),
    tertiary = Color(0xFF80CBC4),
    onTertiary = Color(0xFF003731),
    tertiaryContainer = Color(0xFF00695C),
    onTertiaryContainer = Color(0xFFB2DFDB),
    background = Color(0xFF0D120E),
    onBackground = Color(0xFFE2E8E0),
    surface = Color(0xFF121712),
    onSurface = Color(0xFFE2E8E0),
    surfaceVariant = Color(0xFF1E2920),
    onSurfaceVariant = Color(0xFFBFC9BD),
    surfaceTint = Color(0xFF81C784),
    inverseSurface = Color(0xFFE2E8E0),
    inverseOnSurface = Color(0xFF121712),
    inversePrimary = Seed,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF5B6B5D),
    outlineVariant = Color(0xFF2E3B30),
    scrim = Color.Black,
    surfaceDim = Color(0xFF0D120E),
    surfaceBright = Color(0xFF394439),
    surfaceContainerLowest = Color(0xFF090C0A),
    surfaceContainerLow = Color(0xFF10150F),
    surfaceContainer = Color(0xFF1B231C),
    surfaceContainerHigh = Color(0xFF232C23),
    surfaceContainerHighest = Color(0xFF2E382E),
)

private val Bg = DarkScheme.background
private val Panel = DarkScheme.surface
private val Panel2 = DarkScheme.surfaceContainerHigh
private val Line = DarkScheme.outlineVariant
private val Accent = DarkScheme.primary
private val Accent2 = DarkScheme.tertiary
private val Muted = DarkScheme.onSurfaceVariant
private val Faint = DarkScheme.outline
private val Green = Color(0xFF66BB6A)
private val Amber = Color(0xFFFFC46B)
private val OnDark = DarkScheme.onSurface
private val Ink = DarkScheme.onPrimary
private val Sheet = DarkScheme.surfaceContainer
private val FrameEdge = DarkScheme.outline

/**
 * Idealised reference prototypes of the Lutter Android editor (Phase 19+24), preserved as design
 * assets — the compact siblings of `lutter-editor-prototype.kt`. Not compiled by any module
 * (`docs/` is not a source set); render with:
 * `fast-compose render docs/assets/lutter-editor-prototype-android.kt -o docs/assets --density 2 --wait 0`.
 *
 * The flow `EditorShell` should take on a phone: a Projects hub first (open or create, no
 * chrome of its own), then the editor screen with no bottom bar — a Design/Code segmented
 * control and icon buttons that raise the palette, inspector and actions sheets over the canvas.
 */
@Preview(widthDp = 720, heightDp = 1080, showBackground = true)
@Composable
fun AndroidHomePrototype() {
    PhoneFrame(editor = false) { modifier ->
        ProjectsHome(modifier)
    }
}

@Preview(widthDp = 720, heightDp = 1080, showBackground = true)
@Composable
fun AndroidCanvasPrototype() {
    PhoneFrame(editor = true) { modifier ->
        EditorSegmented(code = false)
        CanvasArea(modifier)
        PaletteSheet()
    }
}

@Preview(widthDp = 720, heightDp = 1080, showBackground = true)
@Composable
fun AndroidInspectorPrototype() {
    PhoneFrame(editor = true) { modifier ->
        EditorSegmented(code = false)
        CanvasArea(modifier)
        InspectorSheet()
    }
}

@Preview(widthDp = 720, heightDp = 1080, showBackground = true)
@Composable
fun AndroidActionsPrototype() {
    PhoneFrame(editor = true) { modifier ->
        EditorSegmented(code = false)
        CanvasArea(modifier)
        ActionsSheet()
    }
}

@Preview(widthDp = 720, heightDp = 1080, showBackground = true)
@Composable
fun AndroidCodePrototype() {
    PhoneFrame(editor = true) { modifier ->
        EditorSegmented(code = true)
        CodeView(modifier)
    }
}

@Composable
private fun PhoneFrame(editor: Boolean, body: @Composable (Modifier) -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
    ) {
        Box(Modifier.size(720.dp, 1080.dp).background(Bg), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .size(412.dp, 915.dp)
                    .clip(RoundedCornerShape(44.dp))
                    .background(Panel)
                    .border(2.dp, FrameEdge, RoundedCornerShape(44.dp)),
            ) {
                StatusBar()
                if (editor) EditorAppBar() else HomeAppBar()
                Hairline()
                body(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatusBar() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("9:41", color = OnDark, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.size(4.dp, 6.dp).background(OnDark, RoundedCornerShape(1.dp)))
            Box(Modifier.size(4.dp, 9.dp).background(OnDark, RoundedCornerShape(1.dp)))
            Box(Modifier.size(4.dp, 12.dp).background(OnDark, RoundedCornerShape(1.dp)))
            Box(Modifier.size(4.dp, 15.dp).background(Faint, RoundedCornerShape(1.dp)))
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier.size(24.dp, 12.dp)
                .border(1.dp, OnDark, RoundedCornerShape(4.dp))
                .padding(2.dp),
        ) {
            Box(Modifier.fillMaxSize().background(Green, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
private fun HomeAppBar() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text("Lutter", color = OnDark, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text("Projects", color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = {},
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
            shape = RoundedCornerShape(20.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("New", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(4.dp))
        IconButton(onClick = {}) {
            Icon(Icons.Filled.MoreVert, contentDescription = null, tint = Muted)
        }
    }
}

@Composable
private fun EditorAppBar() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = {}) {
            Icon(Icons.Filled.ArrowBack, contentDescription = null, tint = OnDark)
        }
        Column {
            Text("todo-list", color = OnDark, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text("Saved · Expanded pinned", color = Muted, fontSize = 11.sp)
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = {}) {
            Icon(Icons.Filled.Layers, contentDescription = null, tint = Muted)
        }
        IconButton(onClick = {}) {
            Icon(Icons.Filled.Tune, contentDescription = null, tint = Muted)
        }
        IconButton(onClick = {}) {
            Icon(Icons.Filled.Bolt, contentDescription = null, tint = Muted)
        }
        IconButton(onClick = {}) {
            Icon(Icons.Filled.MoreVert, contentDescription = null, tint = Muted)
        }
    }
}

/** The editor's one mode switch: what is drawn, or the code it generates. */
@Composable
private fun EditorSegmented(code: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Panel2).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Segment("Design", selected = !code, modifier = Modifier.weight(1f))
            Segment("Code", selected = code, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Segment(label: String, selected: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(if (selected) Accent else Color.Transparent)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Ink else Muted,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun Hairline() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
}

@Composable
private fun CanvasArea(modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxSize().background(Panel2).padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        // The card and its selection furniture share one wrapper sized to the card, so the
        // outline hugs the greeting node wherever the sheet over the canvas pushes the card.
        Box(Modifier.size(300.dp, 430.dp).offset(y = 48.dp)) {
            Column(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Sheet)
                    .border(1.dp, Line, RoundedCornerShape(18.dp))
                    .padding(22.dp),
            ) {
                Text("Hello", color = OnDark, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(18.dp))
                Box(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Panel)
                        .border(1.dp, Line, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 13.dp),
                ) {
                    Text("New task", color = Faint, fontSize = 15.sp)
                }
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {},
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Add", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(22.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(Accent))
                    Spacer(Modifier.width(12.dp))
                    Text("Buy milk", color = OnDark, fontSize = 15.sp)
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(18.dp).clip(RoundedCornerShape(5.dp))
                            .border(1.5.dp, Accent, RoundedCornerShape(5.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text("Write the thing", color = Muted, fontSize = 15.sp)
                }
            }
            Box(
                Modifier.offset(x = 14.dp, y = 14.dp).size(120.dp, 54.dp)
                    .border(2.dp, Accent, RoundedCornerShape(12.dp)),
            )
            Box(
                Modifier.offset(x = 6.dp, y = (-16).dp)
                    .clip(RoundedCornerShape(7.dp)).background(Accent)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text("m3.Text \u00b7 r_greeting", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** The handle every sheet in the compact arrangement opens by. */
@Composable
private fun SheetHandle() {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Box(Modifier.size(36.dp, 4.dp).background(Faint, RoundedCornerShape(2.dp)))
    }
}

@Composable
private fun PaletteSheet() {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(Panel2).padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        SheetHandle()
        Spacer(Modifier.height(12.dp))
        Text("Components", color = OnDark, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("Registry-driven, sections from the schema", color = Faint, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("T", "Text", Modifier.weight(1f), selected = true)
            Chip("B", "Button", Modifier.weight(1f))
            Chip("C", "Column", Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("R", "Row", Modifier.weight(1f))
            Chip("I", "Image", Modifier.weight(1f))
            Chip("F", "Field", Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Chip(glyph: String, label: String, modifier: Modifier = Modifier, selected: Boolean = false) {
    Row(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(if (selected) Accent else Panel)
            .border(1.dp, if (selected) Accent else Line, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(20.dp).clip(RoundedCornerShape(6.dp))
                .background(if (selected) DarkScheme.primaryContainer else Panel2),
            contentAlignment = Alignment.Center,
        ) {
            Text(glyph, color = if (selected) OnDark else Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(8.dp))
        Text(label, color = if (selected) Ink else Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun InspectorSheet() {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(Panel2).padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        SheetHandle()
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Inspector", color = OnDark, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(7.dp)).background(Panel)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text("m3.Button", color = Accent, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Properties", fontSize = 13.sp, color = OnDark, fontWeight = FontWeight.Medium)
            Text("Actions", fontSize = 13.sp, color = Faint)
            Text("State", fontSize = 13.sp, color = Faint)
            Text("Code", fontSize = 13.sp, color = Faint)
        }
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth().height(2.dp).background(Line)) {
            Box(Modifier.width(64.dp).height(2.dp).background(Accent2))
        }
        Spacer(Modifier.height(16.dp))
        SheetField("text", "Fetch")
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("spacing", Modifier.weight(1f), fontSize = 13.sp, color = Muted)
            Text("16 dp", fontSize = 13.sp, color = OnDark)
        }
        Slider(value = 0.65f, onValueChange = {})
        ToggleRow("Saveable state", checked = true)
        ToggleRow("Enabled", checked = true)
        Spacer(Modifier.height(14.dp))
        Text("ACCESSIBILITY", fontSize = 11.sp, color = Faint, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        SheetField("a11yLabel", "Save now")
        Spacer(Modifier.height(4.dp))
        Text("Spoken by screen readers", color = Faint, fontSize = 11.sp)
        Spacer(Modifier.height(12.dp))
        Text("a11yRole", fontSize = 11.sp, color = Faint)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RoleChip("Button", selected = true, modifier = Modifier.weight(1f))
            RoleChip("Checkbox", selected = false, modifier = Modifier.weight(1f))
            RoleChip("Switch", selected = false, modifier = Modifier.weight(1f))
        }
        ToggleRow("a11yHidden", checked = false)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun SheetField(label: String, value: String) {
    Column {
        Text(label, fontSize = 11.sp, color = Faint)
        Spacer(Modifier.height(5.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(Panel)
                .border(1.dp, Line, RoundedCornerShape(9.dp))
                .padding(horizontal = 12.dp, vertical = 11.dp),
        ) {
            Text(value, color = OnDark, fontSize = 14.sp)
        }
    }
}

@Composable
private fun RoleChip(label: String, selected: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(20.dp))
            .background(if (selected) Accent else Panel)
            .border(1.dp, if (selected) Accent else Line, RoundedCornerShape(20.dp))
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) Ink else Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp, color = Muted)
        Switch(checked = checked, onCheckedChange = {})
    }
}

@Composable
private fun ActionsSheet() {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(Panel2).padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        SheetHandle()
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Actions", color = OnDark, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("onClick", color = Accent, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel)
                .border(1.dp, Line, RoundedCornerShape(12.dp)).padding(14.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("1 · flow.await", color = Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF3A2E12))
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        Text("Pending", color = Amber, fontSize = 11.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                BranchRow("call", "host.call fetch  ->  result")
                BranchRow("then", "state.set note = \"ok\"")
                BranchRow("error", "state.set note = \"failed\"")
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Panel)
                .border(1.dp, Line, RoundedCornerShape(12.dp)).padding(14.dp),
        ) {
            Text("2 · nav.navigate  ->  Away", color = OnDark, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Leaving the page cancels the pending call; its status returns to idle.",
            color = Muted,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun BranchRow(arm: String, step: String) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(52.dp).clip(RoundedCornerShape(6.dp)).background(Panel2)
                .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Text(arm, color = Accent, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.width(10.dp))
        Text(step, color = OnDark, fontSize = 12.5.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun CodeView(modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(Color(0xFF0B0F14)).padding(horizontal = 18.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.clip(RoundedCornerShape(8.dp)).background(Panel2)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text("HomeScreen.kt", color = OnDark, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.Monospace)
            }
            Spacer(Modifier.width(8.dp))
            Text("App.kt", color = Faint, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.weight(1f))
            Text("generated", color = Faint, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(14.dp))
        val lines: List<List<Pair<String, Color>>> = listOf(
            listOf("package" to Accent2, " com.example.generated.screens" to Muted),
            listOf(),
            listOf("@Composable" to Amber, " fun " to Accent2, "HomeScreen" to OnDark, "(host: AppHost) {" to Muted),
            listOf("    " to Muted, "val " to Accent2, "scope = rememberCoroutineScope()" to OnDark),
            listOf("    scope.launch {" to Muted),
            listOf("        try {" to Muted),
            listOf("            state.status = " to OnDark, "\"pending\"" to Green),
            listOf("            state.result = host.fetch()" to OnDark),
            listOf("            state.status = " to OnDark, "\"idle\"" to Green),
            listOf("        } catch " to Accent2, "(e: CancellationException) {" to Muted),
            listOf("            state.status = " to OnDark, "\"idle\"" to Green, "; throw e" to Muted),
            listOf("        } catch " to Accent2, "(e: Exception) {" to Muted),
            listOf("            state.error = e.message ?:" to OnDark),
            listOf("                \"host call failed\"" to Green),
            listOf("            state.status = " to OnDark, "\"error\"" to Green),
            listOf("        }" to Muted),
            listOf("    }" to Muted),
            listOf("}" to Muted),
        )
        lines.forEachIndexed { index, parts ->
            Row(Modifier.padding(vertical = 2.dp)) {
                Text(
                    (index + 1).toString(),
                    modifier = Modifier.width(28.dp),
                    color = Faint,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
                for ((text, color) in parts) {
                    Text(text, color = color, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                }
                if (parts.isEmpty()) Text(" ", fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

/** The hub a project is opened from: recents first, templates below, no chrome of its own. */
@Composable
private fun ProjectsHome(modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().background(Panel).padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Text("Your projects", color = OnDark, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(4.dp))
        Text("Open one to keep editing, or start something new.", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .border(1.dp, Line, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, tint = Ink, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text("New project", color = OnDark, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text("Blank canvas or a template", color = Muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        ProjectCard("T", Accent, Ink, "todo-list", "Edited just now · 1 page · 1 resource", editingNow = true)
        Spacer(Modifier.height(10.dp))
        ProjectCard("C", DarkScheme.tertiary, Ink, "counter", "Edited yesterday · 1 page", editingNow = false)
        Spacer(Modifier.height(10.dp))
        ProjectCard("S", DarkScheme.primaryContainer, OnDark, "settings-app", "Edited last week · 2 pages", editingNow = false)
        Spacer(Modifier.height(24.dp))
        Text("TEMPLATES", color = Faint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TemplateCard("Counter", "State + button", Modifier.weight(1f))
            TemplateCard("Settings", "List + toggles", Modifier.weight(1f))
            TemplateCard("Blank", "Start empty", Modifier.weight(1f))
        }
        Spacer(Modifier.weight(1f))
        Text("Projects live on this device; open one to edit offline.", color = Faint, fontSize = 12.sp)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ProjectCard(
    letter: String,
    tile: Color,
    letterColor: Color,
    name: String,
    meta: String,
    editingNow: Boolean,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel2)
            .border(1.dp, Line, RoundedCornerShape(16.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(tile),
            contentAlignment = Alignment.Center,
        ) {
            Text(letter, color = letterColor, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = OnDark, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                if (editingNow) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(20.dp)).background(DarkScheme.primaryContainer)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        Text(
                            "Editing now",
                            color = DarkScheme.onPrimaryContainer,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(meta, color = Muted, fontSize = 12.sp)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = Faint)
    }
}

@Composable
private fun TemplateCard(title: String, detail: String, modifier: Modifier = Modifier) {
    Column(
        modifier.height(104.dp).clip(RoundedCornerShape(16.dp)).background(Panel)
            .border(1.dp, Line, RoundedCornerShape(16.dp)).padding(14.dp),
    ) {
        Text(title.first().uppercase(), color = Accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(title, color = OnDark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Text(detail, color = Muted, fontSize = 11.sp)
    }
}
