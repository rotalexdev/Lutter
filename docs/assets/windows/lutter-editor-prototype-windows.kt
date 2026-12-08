package prototype

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Code
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.Canvas
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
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

/**
 * Idealised reference prototype of the Lutter desktop editor (Phase 19), preserved as a design
 * asset. It is not compiled by any module — `docs/` is not a source set — and exists to be
 * rendered with fast-compose and compared against the real editor as each phase lands:
 * `fast-compose render docs/assets/windows/lutter-editor-prototype-windows.kt -o docs/assets --density 2 --wait 0`.
 * The phone on the canvas is the todo document the scaffold generates: its greeting is the
 * `r_greeting` string resource the selection outline names.
 */
@Preview(widthDp = 1920, heightDp = 1080, showBackground = true)
@Composable
fun LutterDesktopPrototype() {
    DesktopShell(actionsMode = false)
}

/** The actions graph in focus: the same shell, the inspector on its Actions tab. */
@Preview(widthDp = 1920, heightDp = 1080, showBackground = true)
@Composable
fun LutterDesktopActionsPrototype() {
    DesktopShell(actionsMode = true)
}

/** Creating a project: the same template row and size presets as the phone flow, as a dialog. */
@Preview(widthDp = 1920, heightDp = 1080, showBackground = true)
@Composable
fun LutterDesktopNewProjectPrototype() {
    DesktopShell(actionsMode = false, newProject = true)
}

@Composable
private fun DesktopShell(actionsMode: Boolean, newProject: Boolean = false) {
    MaterialTheme(
        colorScheme = DarkScheme,
    ) {
        Box(Modifier.size(1920.dp, 1080.dp).background(Bg)) {
            Column(Modifier.fillMaxSize()) {
                TopBar()
                Hairline()
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    Palette()
                    CanvasArea(Modifier.weight(1f))
                    Inspector(actionsMode = actionsMode)
                }
                Hairline()
                BottomPanel()
            }
            if (newProject) NewProjectDialog()
        }
    }
}

@Composable
private fun Hairline() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
}

@Composable
private fun TopBar() {
    Row(
        Modifier.fillMaxWidth().height(62.dp).background(Panel).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(Accent2),
            contentAlignment = Alignment.Center,
        ) {
            Text("L", color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Lutter Editor", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = OnDark)
            Text("todo-list.lutter.json", fontSize = 12.sp, color = Muted)
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(8.dp).background(Green, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text("Saved", fontSize = 12.sp, color = Muted)
        Spacer(Modifier.width(18.dp))
        OutlinedButton(onClick = {}, modifier = Modifier.height(38.dp)) {
            Text("Check document", fontSize = 13.sp)
        }
        Spacer(Modifier.width(10.dp))
        Button(
            onClick = {},
            modifier = Modifier.height(38.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent2),
        ) {
            Text("Run preview", fontSize = 13.sp, color = Ink)
        }
        Spacer(Modifier.width(14.dp))
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF334155)),
            contentAlignment = Alignment.Center,
        ) {
            Text("A", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
        WindowCaptionButtons()
    }
}

@Composable
private fun TabPill(label: String, selected: Boolean) {
    Box(
        Modifier.clip(RoundedCornerShape(7.dp))
            .background(if (selected) Accent2 else Color.Transparent)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Text(label, fontSize = 13.sp, color = if (selected) Ink else Muted)
    }
}

@Composable
private fun Palette() {
    Column(Modifier.width(300.dp).fillMaxHeight().background(Panel).padding(16.dp)) {
        Text("Components", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = OnDark)
        Spacer(Modifier.height(4.dp))
        Text("Drag onto the canvas, or click to insert", fontSize = 12.sp, color = Faint)
        Spacer(Modifier.height(14.dp))
        Surface(shape = RoundedCornerShape(9.dp), color = Panel2, modifier = Modifier.fillMaxWidth()) {
            Text(
                "Search components...    Ctrl K",
                Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                fontSize = 13.sp,
                color = Faint,
            )
        }
        Spacer(Modifier.height(18.dp))
        SectionLabel("Layout")
        ComponentRow("C", "core.Column", "vertical stack", Color(0xFF38BDF8))
        ComponentRow("R", "core.Row", "horizontal stack", Color(0xFF38BDF8))
        ComponentRow("B", "core.Box", "layered container", Color(0xFF38BDF8))
        Spacer(Modifier.height(10.dp))
        SectionLabel("Material 3")
        ComponentRow("T", "m3.Text", "label or heading", Accent)
        ComponentRow("B", "m3.Button", "primary action", Accent2)
        ComponentRow("I", "m3.Image", "resource image", Color(0xFFF472B6))
        ComponentRow("S", "m3.Slider", "bound value input", Color(0xFF4ADE80))
        ComponentRow("S", "m3.Switch", "boolean state", Color(0xFF4ADE80))
        ComponentRow("C", "m3.Card", "grouped content", Amber)
        Spacer(Modifier.height(10.dp))
        SectionLabel("Session")
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Panel2,
            modifier = Modifier.fillMaxWidth().border(1.dp, Line, RoundedCornerShape(10.dp)),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("Command palette", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = OnDark)
                Spacer(Modifier.height(3.dp))
                Text("Every editor capability, one searchable list.", fontSize = 12.sp, color = Muted)
            }
        }
        Spacer(Modifier.weight(1f))
        Text("Palette is registry-driven: a new schema component appears here with no second edit.", fontSize = 11.sp, color = Faint)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = Faint,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun ComponentRow(glyph: String, name: String, desc: String, color: Color) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(glyph, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = OnDark)
            Text(desc, fontSize = 11.sp, color = Faint)
        }
        Text("+", fontSize = 18.sp, color = Muted)
    }
}

@Composable
private fun CanvasArea(modifier: Modifier) {
    Box(modifier.background(Color(0xFF0B0E13))) {
        Column(
            Modifier.align(Alignment.TopCenter).padding(top = 76.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PhoneFrame()
            Spacer(Modifier.height(16.dp))
            Text("Desktop preview  —  1024 x 768 window class", fontSize = 12.sp, color = Faint)
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Panel,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp)
                .border(1.dp, Line, RoundedCornerShape(24.dp)),
        ) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CanvasTool { UndoGlyph(Muted) }
                CanvasTool { RedoGlyph(Muted) }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.width(1.dp).height(18.dp).background(Line))
                Spacer(Modifier.width(8.dp))
                CanvasTool { Icon(Icons.Filled.Remove, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp)) }
                Text("100%", Modifier.padding(horizontal = 6.dp), fontSize = 12.sp, color = OnDark)
                CanvasTool { Icon(Icons.Filled.Add, contentDescription = null, tint = Muted, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.width(1.dp).height(18.dp).background(Line))
                Spacer(Modifier.width(8.dp))
                CanvasTool { GridGlyph(Muted) }
                CanvasTool { RulerGlyph(Muted) }
                CanvasTool { PhoneGlyph(Muted) }
            }
        }
        ModeToggleDesktop(modifier = Modifier.align(Alignment.TopEnd).padding(16.dp))
        BreakpointRail(modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp))
    }
}

/** Undo/redo draw the official Material path data; grid, ruler and device glyphs follow the
 * same geometry. Drawn on Canvas because the preview bundle omits those icon files. */
@Composable
private fun UndoGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension / 24f
        val path = Path().apply {
            moveTo(12.5f * s, 8f * s)
            cubicTo(9.85f * s, 8f * s, 7.45f * s, 8.99f * s, 5.6f * s, 10.6f * s)
            lineTo(2f * s, 7f * s)
            lineTo(2f * s, 16f * s)
            lineTo(11f * s, 16f * s)
            lineTo(7.38f * s, 12.38f * s)
            cubicTo(8.77f * s, 11.22f * s, 10.54f * s, 10.5f * s, 12.5f * s, 10.5f * s)
            cubicTo(16.04f * s, 10.5f * s, 19.05f * s, 12.81f * s, 20.1f * s, 16f * s)
            lineTo(22.47f * s, 15.22f * s)
            cubicTo(21.08f * s, 11.03f * s, 17.15f * s, 8f * s, 12.5f * s, 8f * s)
            close()
        }
        drawPath(path, tint)
    }
}

@Composable
private fun RedoGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val s = size.minDimension / 24f
        val path = Path().apply {
            moveTo(18.4f * s, 10.6f * s)
            cubicTo(16.55f * s, 8.99f * s, 14.15f * s, 8f * s, 11.5f * s, 8f * s)
            cubicTo(6.85f * s, 8f * s, 2.92f * s, 11.03f * s, 1.54f * s, 15.22f * s)
            lineTo(3.9f * s, 16f * s)
            cubicTo(3.9f * s, 11.8f * s, 7f * s, 10.5f * s, 11.5f * s, 10.5f * s)
            cubicTo(13.45f * s, 10.5f * s, 15.23f * s, 11.22f * s, 16.62f * s, 12.38f * s)
            lineTo(13f * s, 16f * s)
            lineTo(22f * s, 16f * s)
            lineTo(22f * s, 7f * s)
            lineTo(18.4f * s, 10.6f * s)
            close()
        }
        drawPath(path, tint)
    }
}

@Composable
private fun GridGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val u = size.minDimension / 24f
        for (row in 0..1) {
            for (col in 0..1) {
                drawRect(
                    color = tint,
                    topLeft = Offset((3f + col * 10f) * u, (3f + row * 10f) * u),
                    size = Size(8f * u, 8f * u),
                )
            }
        }
    }
}

@Composable
private fun RulerGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val u = size.minDimension / 24f
        drawLine(
            color = tint,
            start = Offset(4f * u, 20f * u),
            end = Offset(20f * u, 4f * u),
            strokeWidth = 3.4f * u,
            cap = StrokeCap.Square,
        )
        for (center in listOf(15f to 9f, 12f to 12f, 9f to 15f)) {
            drawLine(
                color = Panel,
                start = Offset((center.first - 1.7f) * u, (center.second - 1.7f) * u),
                end = Offset((center.first + 1.7f) * u, (center.second + 1.7f) * u),
                strokeWidth = 1.1f * u,
                cap = StrokeCap.Square,
            )
        }
    }
}

@Composable
private fun PhoneGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val u = size.minDimension / 24f
        drawRoundRect(
            color = tint,
            topLeft = Offset(7f * u, 2f * u),
            size = Size(10f * u, 20f * u),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.5f * u, 2.5f * u),
            style = Stroke(width = 1.8f * u),
        )
    }
}

@Composable
private fun TabletGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val u = size.minDimension / 24f
        drawRoundRect(
            color = tint,
            topLeft = Offset(5f * u, 2f * u),
            size = Size(14f * u, 20f * u),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.5f * u, 2.5f * u),
            style = Stroke(width = 1.8f * u),
        )
    }
}

@Composable
private fun DesktopGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val u = size.minDimension / 24f
        drawRoundRect(
            color = tint,
            topLeft = Offset(2f * u, 4f * u),
            size = Size(20f * u, 12f * u),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f * u, 1.5f * u),
            style = Stroke(width = 1.8f * u),
        )
        drawLine(tint, Offset(12f * u, 16f * u), Offset(12f * u, 20f * u), strokeWidth = 1.8f * u)
        drawLine(
            tint,
            Offset(7f * u, 21f * u),
            Offset(17f * u, 21f * u),
            strokeWidth = 1.8f * u,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun CanvasTool(glyph: @Composable () -> Unit) {
    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
        glyph()
    }
}

@Composable
private fun BreakpointGlyphIcon(selected: Boolean, glyph: @Composable (Color) -> Unit) {
    Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(20.dp))
            .background(if (selected) Accent2 else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        glyph(if (selected) Ink else Muted)
    }
}

/** The mode switch floats at the canvas top-right, icons only, like the phone toggle. */
@Composable
private fun ModeToggleDesktop(modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(24.dp)).background(Panel2)
            .border(1.dp, Line, RoundedCornerShape(24.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        DesktopModeIcon(Icons.Filled.Edit, selected = true)
        DesktopModeIcon(Icons.Filled.Code, selected = false)
        DesktopModeIcon(Icons.Filled.PlayArrow, selected = false)
    }
}

/** Breakpoints rail vertically at the canvas right edge, Expanded pinned on desktop. */
@Composable
private fun BreakpointRail(modifier: Modifier = Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(24.dp)).background(Panel2)
            .border(1.dp, Line, RoundedCornerShape(24.dp)).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BreakpointGlyphIcon(selected = false) { PhoneGlyph(it) }
        BreakpointGlyphIcon(selected = false) { TabletGlyph(it) }
        BreakpointGlyphIcon(selected = true) { DesktopGlyph(it) }
    }
}

@Composable
private fun DesktopModeIcon(icon: ImageVector, selected: Boolean) {
    Box(
        Modifier.size(36.dp).clip(RoundedCornerShape(20.dp))
            .background(if (selected) Accent2 else Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) Ink else Muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun PhoneFrame() {
    Box(
        Modifier.size(392.dp, 640.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(Color.White)
            .border(2.dp, Color(0xFF3A465C), RoundedCornerShape(34.dp))
            .padding(24.dp),
    ) {
        Column {
            Text("MY TASKS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1B5E20))
            Spacer(Modifier.height(38.dp))
            Box {
                Box(Modifier.border(2.dp, Accent2, RoundedCornerShape(4.dp)).padding(10.dp)) {
                    Text("Hello, Ada!", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color(0xFF14201A))
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Accent2,
                    modifier = Modifier.align(Alignment.TopStart).offset(y = (-26).dp),
                ) {
                    Text(
                        "m3.Text · r_greeting",
                        Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        fontSize = 11.sp,
                        color = Ink,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("3 tasks left today", fontSize = 15.sp, color = Color(0xFF5F6F61))
            Spacer(Modifier.height(20.dp))
            TaskRow("Write the release notes", done = true)
            TaskRow("Review the resource fixture", done = false)
            TaskRow("Ship Phase 19", done = false)
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = {},
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1B5E20)),
            ) {
                Text("Add task", fontSize = 16.sp, color = Color.White)
            }
            Spacer(Modifier.weight(1f))
            MaterialTheme(colorScheme = generatedLightScheme()) {
                NavigationBar(containerColor = Color.White) {
                NavigationBarItem(
                    selected = true,
                    onClick = {},
                    icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                    label = { Text("Home") },
                )
                NavigationBarItem(
                    selected = false,
                    onClick = {},
                    icon = { Icon(Icons.Filled.List, contentDescription = null) },
                    label = { Text("List") },
                )
                NavigationBarItem(
                    selected = false,
                    onClick = {},
                    icon = { Icon(Icons.Filled.Done, contentDescription = null) },
                    label = { Text("Done") },
                )
                NavigationBarItem(
                    selected = false,
                    onClick = {},
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    label = { Text("Settings") },
                )
                }
            }
        }
    }
}

@Composable
private fun TaskRow(label: String, done: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(24.dp).clip(RoundedCornerShape(7.dp))
                .background(if (done) Color(0xFF1B5E20) else Color.Transparent)
                .border(2.dp, if (done) Color(0xFF1B5E20) else Color(0xFF8A9A8C), RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Text("OK", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            fontSize = 16.sp,
            color = if (done) Color(0xFF8A9A8C) else Color(0xFF14201A),
            textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
        )
    }
}

/** The generated app's own light scheme: the white phone surface it draws on. */
private fun generatedLightScheme() = lightColorScheme(
    primary = Color(0xFF1B5E20),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC8E6C9),
    onPrimaryContainer = Color(0xFF1B5E20),
    secondaryContainer = Color(0xFFC8E6C9),
    onSecondaryContainer = Color(0xFF1B5E20),
    background = Color.White,
    onBackground = Color(0xFF14201A),
    surface = Color.White,
    onSurface = Color(0xFF14201A),
    surfaceVariant = Color(0xFFF1F5F2),
    onSurfaceVariant = Color(0xFF5F6F61),
)

@Composable
private fun Inspector(actionsMode: Boolean = false) {
    Column(Modifier.width(328.dp).fillMaxHeight().background(Panel).padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Inspector", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = OnDark)
            Spacer(Modifier.weight(1f))
            Surface(shape = RoundedCornerShape(7.dp), color = Panel2) {
                Text("m3.Text", Modifier.padding(horizontal = 9.dp, vertical = 4.dp), fontSize = 12.sp, color = Accent)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            InspectorTab("Properties", active = !actionsMode)
            InspectorTab("Actions", active = actionsMode)
            InspectorTab("State", active = false)
            InspectorTab("Code", active = false)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(2.dp).background(Line)) {
            Box(
                Modifier.offset(x = if (actionsMode) 78.dp else 0.dp)
                    .width(if (actionsMode) 44.dp else 62.dp).height(2.dp).background(Accent2),
            )
        }
        Spacer(Modifier.height(10.dp))
        if (actionsMode) {
            ActionsSteps()
        } else {
        Field("text", "Hello, Ada!")
        Spacer(Modifier.height(8.dp))
        Surface(shape = RoundedCornerShape(9.dp), color = Panel2, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("resource r_greeting", fontSize = 13.sp, color = OnDark)
                Spacer(Modifier.height(2.dp))
                Text("locale en · Res.string.greeting", fontSize = 11.sp, color = Muted)
            }
        }
        Spacer(Modifier.height(12.dp))
        SectionLabel("Layout")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("spacing", Modifier.weight(1f), fontSize = 13.sp, color = Muted)
            Text("16 dp", fontSize = 13.sp, color = OnDark)
        }
        Slider(value = 0.65f, onValueChange = {}, modifier = Modifier.height(28.dp))
        Spacer(Modifier.height(8.dp))
        ToggleRow("Saveable state", checked = true)
        ToggleRow("Enabled", checked = true)
        Spacer(Modifier.height(10.dp))
        SectionLabel("Accessibility")
        Spacer(Modifier.height(6.dp))
        Field("a11yLabel", "Save now")
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("a11yRole", Modifier.weight(1f), fontSize = 13.sp, color = Muted)
            Surface(shape = RoundedCornerShape(7.dp), color = Panel2) {
                Text("Button", Modifier.padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 12.sp, color = Accent)
            }
        }
        ToggleRow("a11yHidden", checked = false)
        Spacer(Modifier.height(6.dp))
        Field("a11yFocusOrder", "2")
        Spacer(Modifier.height(8.dp))
        SectionLabel("Tokens")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TokenSwatch("primary", Color(0xFF1B5E20))
            TokenSwatch("surface", Color(0xFFF8FAFC))
            TokenSwatch("onSurface", Color(0xFF14201A))
        }
        }
        Spacer(Modifier.weight(1f))
        if (actionsMode) Button(
            onClick = {},
            modifier = Modifier.fillMaxWidth().height(42.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Panel2),
        ) {
            Text("Open action graph", fontSize = 13.sp, color = OnDark)
        }
    }
}

@Composable
private fun ActionsSteps() {
    Surface(shape = RoundedCornerShape(10.dp), color = Panel2, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("flow.await", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Accent, fontFamily = FontFamily.Monospace)
                Spacer(Modifier.weight(1f))
                Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFF3A2E12)) {
                    Text("Pending", Modifier.padding(horizontal = 9.dp, vertical = 3.dp), fontSize = 11.sp, color = Amber)
                }
            }
            Spacer(Modifier.height(10.dp))
            BranchRow("call", "host.call fetch  ->  result")
            BranchRow("then", "state.set note = \"ok\"")
            BranchRow("error", "state.set note = \"failed\"")
        }
    }
    Spacer(Modifier.height(10.dp))
    Surface(shape = RoundedCornerShape(10.dp), color = Panel2, modifier = Modifier.fillMaxWidth()) {
        Text(
            "nav.navigate  ->  Away",
            Modifier.padding(12.dp),
            fontSize = 13.sp,
            color = OnDark,
            fontFamily = FontFamily.Monospace,
        )
    }
    Spacer(Modifier.height(14.dp))
    Text(
        "Awaited calls write their result, status and error states; leaving the page cancels the call.",
        fontSize = 12.sp,
        color = Muted,
    )
}

@Composable
private fun BranchRow(arm: String, step: String) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.width(52.dp).clip(RoundedCornerShape(6.dp)).background(Panel)
                .padding(horizontal = 7.dp, vertical = 3.dp),
        ) {
            Text(arm, fontSize = 11.sp, color = Accent, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.width(10.dp))
        Text(step, fontSize = 12.5.sp, color = OnDark, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun InspectorTab(label: String, active: Boolean) {
    Text(label, fontSize = 13.sp, color = if (active) OnDark else Faint)
}

@Composable
private fun Field(label: String, value: String) {
    Column {
        Text(label, fontSize = 11.sp, color = Faint)
        Spacer(Modifier.height(5.dp))
        Surface(shape = RoundedCornerShape(9.dp), color = Panel2, modifier = Modifier.fillMaxWidth()) {
            Text(value, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 14.sp, color = OnDark)
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp, color = Muted)
        Switch(checked = checked, onCheckedChange = {}, modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun TokenSwatch(label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(color).border(1.dp, Line, RoundedCornerShape(10.dp)))
        Spacer(Modifier.height(5.dp))
        Text(label, fontSize = 11.sp, color = Faint)
    }
}

@Composable
private fun NewProjectDialog() {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).padding(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Panel2,
            modifier = Modifier.width(680.dp),
        ) {
            Column(Modifier.padding(28.dp)) {
                Text("New project", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = OnDark)
                Spacer(Modifier.height(3.dp))
                Text("Start from a template and a size; both stay editable.", fontSize = 12.sp, color = Muted)
                Spacer(Modifier.height(20.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("TEMPLATES", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Faint)
                    Spacer(Modifier.weight(1f))
                    Text("View all", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Accent2)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DesktopTemplateCard("Counter", "State + button", selected = true, modifier = Modifier.width(220.dp))
                    DesktopTemplateCard("Settings", "List + toggles", selected = false, modifier = Modifier.width(220.dp))
                    DesktopTemplateCard("Todo list", "Tasks starter", selected = false, modifier = Modifier.width(220.dp))
                }
                Spacer(Modifier.height(22.dp))
                Text("START SIZE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Faint)
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(Panel).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TabPill("Compact", selected = true)
                    TabPill("Medium", selected = false)
                    TabPill("Expanded", selected = false)
                }
                Spacer(Modifier.height(8.dp))
                Text("Compact arrangement · under 600dp", fontSize = 12.sp, color = Muted)
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Surface(shape = RoundedCornerShape(12.dp), color = Panel) {
                        Text(
                            "Cancel",
                            Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = OnDark,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Surface(shape = RoundedCornerShape(12.dp), color = Accent2) {
                        Text(
                            "Create project",
                            Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Ink,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopTemplateCard(title: String, detail: String, selected: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier.height(124.dp).clip(RoundedCornerShape(16.dp)).background(Panel)
            .border(if (selected) 2.dp else 1.dp, if (selected) Accent2 else Line, RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) {
        Text(title.first().uppercase(), color = Accent2, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Text(title, color = OnDark, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(detail, color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun BottomPanel() {
    Row(Modifier.fillMaxWidth().height(200.dp).background(Panel)) {
        Column(Modifier.weight(1.25f).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Generated Kotlin", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OnDark)
                Spacer(Modifier.width(10.dp))
                Text("App.kt · updates as you edit", fontSize = 12.sp, color = Faint)
            }
            Spacer(Modifier.height(12.dp))
            CodeLine(listOf("package" to Accent2, " com.example.todo.generated" to Muted))
            CodeLine(listOf())
            CodeLine(
                listOf(
                    "@Composable" to Amber,
                    " fun " to Accent2,
                    "HomeScreen" to OnDark,
                    "(state: HomeState) {" to Muted,
                ),
            )
            CodeLine(
                listOf(
                    "    Column" to OnDark,
                    "(Modifier.padding(" to Muted,
                    "16" to Amber,
                    ".dp)) {" to Muted,
                ),
            )
            CodeLine(
                listOf(
                    "        Text" to OnDark,
                    "(stringResource(" to Muted,
                    "Res.string.greeting" to OnDark,
                    "))" to Muted,
                ),
            )
            CodeLine(
                listOf(
                    "        TaskList" to OnDark,
                    "(tasks = " to Muted,
                    "state.tasks" to OnDark,
                    ")" to Muted,
                ),
            )
            CodeLine(listOf("    }" to Muted))
            CodeLine(listOf("}" to Muted))
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Line))
        Column(Modifier.weight(1f).padding(16.dp)) {
            Text("Analysis", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OnDark)
            Spacer(Modifier.height(12.dp))
            DiagRow(Green, "0 errors", "document is clean")
            DiagRow(Amber, "1 warning", "image without contentDescription")
            DiagRow(Accent, "r_greeting", "resolves for locale en")
        }
    }
}

@Composable
private fun CodeLine(parts: List<Pair<String, Color>>) {
    Row(Modifier.padding(vertical = 1.dp)) {
        if (parts.isEmpty()) {
            Text(" ", fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = Color(0xFFC9D4E3))
        }
        for ((text, color) in parts) {
            Text(text, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = color)
        }
    }
}

@Composable
private fun DiagRow(dot: Color, head: String, detail: String) {
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(10.dp))
        Text(head, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = OnDark)
        Spacer(Modifier.width(8.dp))
        Text(detail, fontSize = 12.sp, color = Muted)
    }
}

/** Windows caption buttons: the original Segoe glyphs (minimise bar, hollow square, diagonal
 * cross) converted to Canvas vectors, in the 46x32dp caption slots Windows uses. */
@Composable
private fun WindowCaptionButtons() {
    Row(Modifier.padding(start = 8.dp)) {
        Box(Modifier.size(width = 46.dp, height = 32.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(12.dp)) {
                val u = size.minDimension / 12f
                drawRect(color = OnDark, topLeft = Offset(2f * u, 5.25f * u), size = Size(8f * u, 1.5f * u))
            }
        }
        Box(Modifier.size(width = 46.dp, height = 32.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(12.dp)) {
                val u = size.minDimension / 12f
                drawRect(
                    color = OnDark,
                    topLeft = Offset(2.5f * u, 2.5f * u),
                    size = Size(7f * u, 7f * u),
                    style = Stroke(width = 1f * u),
                )
            }
        }
        Box(Modifier.size(width = 46.dp, height = 32.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(12.dp)) {
                val u = size.minDimension / 12f
                drawLine(
                    color = OnDark,
                    start = Offset(2.2f * u, 2.2f * u),
                    end = Offset(9.8f * u, 9.8f * u),
                    strokeWidth = 1.2f * u,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = OnDark,
                    start = Offset(9.8f * u, 2.2f * u),
                    end = Offset(2.2f * u, 9.8f * u),
                    strokeWidth = 1.2f * u,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
