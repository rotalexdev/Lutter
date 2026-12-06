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

private val Bg = Color(0xFF0E1116)
private val Panel = Color(0xFF151A21)
private val Panel2 = Color(0xFF1B222C)
private val Line = Color(0xFF2A3342)
private val Accent = Color(0xFF7C9EFF)
private val Accent2 = Color(0xFF8B7CFF)
private val Muted = Color(0xFF93A0B4)
private val Faint = Color(0xFF64748C)
private val Green = Color(0xFF4ADE80)
private val Amber = Color(0xFFFBBF24)

/**
 * Idealised reference prototype of the Lutter desktop editor (Phase 19), preserved as a design
 * asset. It is not compiled by any module — `docs/` is not a source set — and exists to be
 * rendered with fast-compose and compared against the real editor as each phase lands:
 * `fast-compose render docs/assets/lutter-editor-prototype.kt -o docs/assets --density 2 --wait 0`.
 * The phone on the canvas is the todo document the scaffold generates: its greeting is the
 * `r_greeting` string resource the selection outline names.
 */
@Preview(widthDp = 1920, heightDp = 1080, showBackground = true)
@Composable
fun LutterDesktopPrototype() {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Bg,
            surface = Panel,
            onSurface = Color(0xFFE6ECF5),
        ),
    ) {
        Box(Modifier.size(1920.dp, 1080.dp).background(Bg)) {
            Column(Modifier.fillMaxSize()) {
                TopBar()
                Hairline()
                Row(Modifier.fillMaxWidth().weight(1f)) {
                    Palette()
                    CanvasArea(Modifier.weight(1f))
                    Inspector()
                }
                Hairline()
                BottomPanel()
            }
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
            Text("L", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Lutter Editor", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE6ECF5))
            Text("todo-list.lutter.json", fontSize = 12.sp, color = Muted)
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.clip(RoundedCornerShape(10.dp)).background(Panel2).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TabPill("Design", selected = true)
            TabPill("Code", selected = false)
            TabPill("Preview", selected = false)
        }
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = {}, modifier = Modifier.height(38.dp)) {
            Text("Check document", fontSize = 13.sp)
        }
        Spacer(Modifier.width(10.dp))
        Button(
            onClick = {},
            modifier = Modifier.height(38.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Accent2),
        ) {
            Text("Run preview", fontSize = 13.sp, color = Color.White)
        }
        Spacer(Modifier.width(14.dp))
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF334155)),
            contentAlignment = Alignment.Center,
        ) {
            Text("A", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun TabPill(label: String, selected: Boolean) {
    Box(
        Modifier.clip(RoundedCornerShape(7.dp))
            .background(if (selected) Accent2 else Color.Transparent)
            .padding(horizontal = 18.dp, vertical = 8.dp),
    ) {
        Text(label, fontSize = 13.sp, color = if (selected) Color.White else Muted)
    }
}

@Composable
private fun Palette() {
    Column(Modifier.width(300.dp).fillMaxHeight().background(Panel).padding(16.dp)) {
        Text("Components", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE6ECF5))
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
                Text("Command palette", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFFE6ECF5))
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
        modifier = Modifier.padding(bottom = 6.dp),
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
            Text(name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFFE6ECF5))
            Text(desc, fontSize = 11.sp, color = Faint)
        }
        Text("+", fontSize = 18.sp, color = Muted)
    }
}

@Composable
private fun CanvasArea(modifier: Modifier) {
    Box(modifier.background(Color(0xFF0B0E13)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = RoundedCornerShape(12.dp), color = Panel, modifier = Modifier.border(1.dp, Line, RoundedCornerShape(12.dp))) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    ToolText("Undo")
                    ToolText("Redo")
                    Box(Modifier.width(1.dp).height(18.dp).background(Line))
                    Spacer(Modifier.width(8.dp))
                    ToolText("-")
                    Text("100%", Modifier.padding(horizontal = 8.dp), fontSize = 12.sp, color = Color(0xFFE6ECF5))
                    ToolText("+")
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.width(1.dp).height(18.dp).background(Line))
                    Spacer(Modifier.width(8.dp))
                    ToolText("Snap")
                    ToolText("Guides")
                    ToolText("Phone")
                }
            }
            Spacer(Modifier.height(28.dp))
            PhoneFrame()
            Spacer(Modifier.height(16.dp))
            Text("Desktop preview  —  1024 x 768 window class", fontSize = 12.sp, color = Faint)
        }
    }
}

@Composable
private fun ToolText(label: String) {
    Text(label, Modifier.padding(horizontal = 8.dp), fontSize = 12.sp, color = Muted)
}

@Composable
private fun PhoneFrame() {
    Box(
        Modifier.size(392.dp, 760.dp)
            .clip(RoundedCornerShape(34.dp))
            .background(Color.White)
            .border(2.dp, Color(0xFF3A465C), RoundedCornerShape(34.dp))
            .padding(24.dp),
    ) {
        Column {
            Text("MY TASKS", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8B7CFF))
            Spacer(Modifier.height(8.dp))
            Box {
                Box(Modifier.border(2.dp, Accent2, RoundedCornerShape(4.dp)).padding(4.dp)) {
                    Text("Hello, Ada!", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color(0xFF111827))
                }
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Accent2,
                    modifier = Modifier.align(Alignment.TopStart).offset(y = (-14).dp),
                ) {
                    Text(
                        "m3.Text · text = r_greeting",
                        Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        fontSize = 11.sp,
                        color = Color.White,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("3 tasks left today", fontSize = 15.sp, color = Color(0xFF6B7280))
            Spacer(Modifier.height(20.dp))
            TaskRow("Write the release notes", done = true)
            TaskRow("Review the resource fixture", done = false)
            TaskRow("Ship Phase 19", done = false)
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = {},
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF8B7CFF)),
            ) {
                Text("Add task", fontSize = 16.sp, color = Color.White)
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                NavItem("Home", active = true)
                NavItem("List", active = false)
                NavItem("Done", active = false)
                NavItem("Settings", active = false)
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
                .background(if (done) Color(0xFF8B7CFF) else Color.Transparent)
                .border(2.dp, if (done) Color(0xFF8B7CFF) else Color(0xFF9CA3AF), RoundedCornerShape(7.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Text("OK", fontSize = 9.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            label,
            fontSize = 16.sp,
            color = if (done) Color(0xFF9CA3AF) else Color(0xFF111827),
            textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
        )
    }
}

@Composable
private fun NavItem(label: String, active: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(34.dp, 8.dp).clip(RoundedCornerShape(4.dp))
                .background(if (active) Color(0xFFEDE9FE) else Color.Transparent),
        )
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 12.sp, color = if (active) Color(0xFF111827) else Color(0xFF9CA3AF))
    }
}

@Composable
private fun Inspector() {
    Column(Modifier.width(328.dp).fillMaxHeight().background(Panel).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Inspector", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE6ECF5))
            Spacer(Modifier.weight(1f))
            Surface(shape = RoundedCornerShape(7.dp), color = Panel2) {
                Text("m3.Text", Modifier.padding(horizontal = 9.dp, vertical = 4.dp), fontSize = 12.sp, color = Accent)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            InspectorTab("Properties", active = true)
            InspectorTab("Actions", active = false)
            InspectorTab("State", active = false)
            InspectorTab("Code", active = false)
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(2.dp).background(Line)) {
            Box(Modifier.width(84.dp).height(2.dp).background(Accent2))
        }
        Spacer(Modifier.height(18.dp))
        Field("text", "Hello, Ada!")
        Spacer(Modifier.height(10.dp))
        Surface(shape = RoundedCornerShape(9.dp), color = Panel2, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("resource r_greeting", fontSize = 13.sp, color = Color(0xFFE6ECF5))
                Spacer(Modifier.height(2.dp))
                Text("locale en · stringResource(Res.string.greeting)", fontSize = 11.sp, color = Muted)
            }
        }
        Spacer(Modifier.height(20.dp))
        SectionLabel("Layout")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("spacing", Modifier.weight(1f), fontSize = 13.sp, color = Muted)
            Text("16 dp", fontSize = 13.sp, color = Color(0xFFE6ECF5))
        }
        Slider(value = 0.65f, onValueChange = {})
        Spacer(Modifier.height(8.dp))
        ToggleRow("Saveable state", checked = true)
        ToggleRow("Enabled", checked = true)
        ToggleRow("Show in preview", checked = false)
        Spacer(Modifier.height(18.dp))
        SectionLabel("Tokens")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TokenSwatch("primary", Color(0xFF8B7CFF))
            TokenSwatch("surface", Color(0xFFF8FAFC))
            TokenSwatch("onSurface", Color(0xFF111827))
        }
        Spacer(Modifier.weight(1f))
        Button(
            onClick = {},
            modifier = Modifier.fillMaxWidth().height(42.dp),
            shape = RoundedCornerShape(10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Panel2),
        ) {
            Text("Open action graph", fontSize = 13.sp, color = Color(0xFFE6ECF5))
        }
    }
}

@Composable
private fun InspectorTab(label: String, active: Boolean) {
    Text(label, fontSize = 13.sp, color = if (active) Color(0xFFE6ECF5) else Faint)
}

@Composable
private fun Field(label: String, value: String) {
    Column {
        Text(label, fontSize = 11.sp, color = Faint)
        Spacer(Modifier.height(5.dp))
        Surface(shape = RoundedCornerShape(9.dp), color = Panel2, modifier = Modifier.fillMaxWidth()) {
            Text(value, Modifier.padding(horizontal = 12.dp, vertical = 11.dp), fontSize = 14.sp, color = Color(0xFFE6ECF5))
        }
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
private fun TokenSwatch(label: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(color).border(1.dp, Line, RoundedCornerShape(10.dp)))
        Spacer(Modifier.height(5.dp))
        Text(label, fontSize = 11.sp, color = Faint)
    }
}

@Composable
private fun BottomPanel() {
    Row(Modifier.fillMaxWidth().height(208.dp).background(Panel)) {
        Column(Modifier.weight(1.25f).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Generated Kotlin", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE6ECF5))
                Spacer(Modifier.width(10.dp))
                Text("App.kt · updates as you edit", fontSize = 12.sp, color = Faint)
            }
            Spacer(Modifier.height(12.dp))
            CodeLine("package com.example.todo.generated")
            CodeLine("")
            CodeLine("@Composable fun HomeScreen(state: HomeState) {")
            CodeLine("    Column(Modifier.padding(16.dp)) {")
            CodeLine("        Text(stringResource(Res.string.greeting))")
            CodeLine("        TaskList(tasks = state.tasks)")
            CodeLine("    }")
            CodeLine("}")
        }
        Box(Modifier.width(1.dp).fillMaxHeight().background(Line))
        Column(Modifier.weight(1f).padding(16.dp)) {
            Text("Analysis", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE6ECF5))
            Spacer(Modifier.height(12.dp))
            DiagRow(Green, "0 errors", "document is clean")
            DiagRow(Amber, "1 warning", "image without contentDescription")
            DiagRow(Accent, "r_greeting", "resolves for locale en")
        }
    }
}

@Composable
private fun CodeLine(text: String) {
    Text(
        text.ifEmpty { " " },
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        color = Color(0xFFC9D4E3),
        modifier = Modifier.padding(vertical = 1.dp),
    )
}

@Composable
private fun DiagRow(dot: Color, head: String, detail: String) {
    Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(10.dp))
        Text(head, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color(0xFFE6ECF5))
        Spacer(Modifier.width(8.dp))
        Text(detail, fontSize = 12.sp, color = Muted)
    }
}
