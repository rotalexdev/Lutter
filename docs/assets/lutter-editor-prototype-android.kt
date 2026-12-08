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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.ui.tooling.preview.Preview

private val Bg = Color(0xFF0E1116)
private val Panel = Color(0xFF151A21)
private val Panel2 = Color(0xFF1B222C)
private val Sheet = Color(0xFF171D26)
private val Line = Color(0xFF2A3342)
private val FrameEdge = Color(0xFF3A4556)
private val Accent = Color(0xFF7C9EFF)
private val Accent2 = Color(0xFF8B7CFF)
private val Muted = Color(0xFF93A0B4)
private val Faint = Color(0xFF64748C)
private val Green = Color(0xFF4ADE80)
private val OnDark = Color(0xFFE6ECF5)

/**
 * Idealised reference prototype of the Lutter Android editor (Phase 19+24), preserved as a design
 * asset — the compact sibling of `lutter-editor-prototype.kt`. Not compiled by any module
 * (`docs/` is not a source set); render it with:
 * `fast-compose render docs/assets/lutter-editor-prototype-android.kt -o docs/assets --density 2 --wait 0`.
 *
 * The compact arrangement is the one `EditorShell` draws below the medium breakpoint: one canvas
 * pane at a time, the palette arriving as a sheet over it, and the destinations in a bottom bar.
 */
@Preview(widthDp = 720, heightDp = 1080, showBackground = true)
@Composable
fun LutterAndroidPrototype() {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            background = Bg,
            surface = Panel,
            onSurface = OnDark,
        ),
    ) {
        Box(Modifier.size(720.dp, 1080.dp).background(Bg), contentAlignment = Alignment.Center) {
            Phone()
        }
    }
}

@Composable
private fun Phone() {
    Column(
        Modifier
            .size(412.dp, 915.dp)
            .clip(RoundedCornerShape(44.dp))
            .background(Panel)
            .border(2.dp, FrameEdge, RoundedCornerShape(44.dp)),
    ) {
        StatusBar()
        AppBar()
        Hairline()
        CanvasArea(Modifier.weight(1f))
        PaletteSheet()
        BottomBar()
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
private fun AppBar() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text("Lutter", color = OnDark, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            Text("todo-list", color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(9.dp).background(Green, CircleShape))
        Spacer(Modifier.width(18.dp))
        Text("⋮", color = Muted, fontSize = 22.sp, fontWeight = FontWeight.Bold)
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
        Column(
            Modifier
                .size(300.dp, 430.dp)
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
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color(0xFF0B1220)),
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
        // The selection outline sits where the inspector's author sees it: around the greeting
        // node on the sheet, with its chip naming the resource the desktop prototype names.
        Box(
            Modifier.size(170.dp, 54.dp).offset(x = (-88).dp, y = (-178).dp)
                .border(2.dp, Accent, RoundedCornerShape(12.dp)),
        )
        Box(
            Modifier.offset(x = (-118).dp, y = (-214).dp)
                .clip(RoundedCornerShape(7.dp)).background(Accent)
                .padding(horizontal = 9.dp, vertical = 4.dp),
        ) {
            Text("m3.Text · r_greeting", color = Color(0xFF0B1220), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun PaletteSheet() {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .background(Panel2).padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Box(
            Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp)
                .background(Faint, RoundedCornerShape(2.dp)),
        )
        Spacer(Modifier.height(12.dp))
        Text("Components", color = OnDark, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("Text", Modifier.weight(1f), selected = true)
            Chip("Button", Modifier.weight(1f))
            Chip("Column", Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip("Row", Modifier.weight(1f))
            Chip("Image", Modifier.weight(1f))
            Chip("Field", Modifier.weight(1f))
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun Chip(label: String, modifier: Modifier = Modifier, selected: Boolean = false) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp))
            .background(if (selected) Accent else Panel)
            .border(1.dp, if (selected) Accent else Line, RoundedCornerShape(10.dp))
            .padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) Color(0xFF0B1220) else Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun BottomBar() {
    NavigationBar(containerColor = Panel2) {
        for ((label, selected) in listOf(
            "Canvas" to true,
            "Code" to false,
            "Actions" to false,
            "Settings" to false,
        )) {
            NavigationBarItem(
                selected = selected,
                onClick = {},
                icon = {
                    Box(
                        Modifier.size(22.dp)
                            .background(if (selected) Accent else Faint, CircleShape),
                    )
                },
                label = { Text(label, fontSize = 12.sp) },
            )
        }
    }
}
