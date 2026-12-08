package diagram

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Semantic roles derived from the dark green seed 0xFF2E7D32 (see lutter-diagram-design).
private val Paper = Color(0xFF0D120E)
private val Panel = Color(0xFF121712)
private val Panel2 = Color(0xFF1E2920)
private val Ink = Color(0xFFE2E8E0)
private val Muted = Color(0xFFBFC9BD)
private val Soft = Color(0xFF93A894)
private val Rule = Color(0xFF33413A)
private val Accent = Color(0xFF81C784)
private val AccentInk = Color(0xFF0C3818)
private val Accent2 = Color(0xFF80CBC4)

private data class Rect(val x: Float, val y: Float, val w: Float, val h: Float) {
    val cy get() = y + h / 2
}

private val EditorRect = Rect(64f, 170f, 330f, 168f)
private val DocumentRect = Rect(434f, 170f, 310f, 168f)
private val AnalyzerRect = Rect(784f, 170f, 330f, 168f)
private val CodegenRect = Rect(1154f, 170f, 382f, 168f)
private val InterpreterRect = Rect(434f, 404f, 680f, 132f)
private val DesktopRect = Rect(64f, 616f, 720f, 132f)
private val AndroidRect = Rect(816f, 616f, 720f, 132f)

@Preview(widthDp = 1600, heightDp = 860, showBackground = true)
@Composable
fun ArchitectureDiagram() {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = AccentInk,
            background = Paper,
            onBackground = Ink,
            surface = Panel,
            onSurface = Ink,
        ),
    ) {
        Box(Modifier.size(width = 1600.dp, height = 860.dp).background(Paper)) {
            Edges()
            Header()
            NodeCard(EditorRect, "INPUT", "Visual editor", "Compose components on a canvas; edit properties, state and actions in the inspector.")
            NodeCard(DocumentRect, "ARTIFACT", "Document", "A single JSON file: pages, layout, state, resources, themes and actions.")
            NodeCard(AnalyzerRect, "CHECK", "Analyzer", "Resolves resources and locales, validates every binding before anything runs.")
            NodeCard(CodegenRect, "OUTPUT", "Codegen", "Idiomatic Kotlin @Composable screens with the Material 3 theme resolved.", focal = true)
            InterpreterCard()
            NodeCard(DesktopRect, "DESKTOP", "Desktop app", "Editor and generated apps as native desktop windows.")
            NodeCard(AndroidRect, "ANDROID", "Android app", "The same editor and generated apps, touch-first on phones.")
            MaskedLabel(x = 596f, y = 360f, text = "LIVE PREVIEW")
            MaskedLabel(x = 1293f, y = 462f, text = "GENERATES")
            Text(
                "RUNS ON",
                modifier = Modifier.offset(x = 64.dp, y = 584.dp),
                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, letterSpacing = 2.sp),
                color = Soft,
            )
            Footer()
        }
    }
}

@Composable
private fun Header() {
    Column(Modifier.offset(x = 64.dp, y = 44.dp)) {
        Text(
            "LUTTER \u00b7 ARCHITECTURE",
            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, letterSpacing = 2.sp),
            color = Soft,
        )
        Spacer(Modifier.height(10.dp))
        Text("From design to running app", fontFamily = FontFamily.Serif, fontSize = 34.sp, color = Ink)
        Spacer(Modifier.height(6.dp))
        Text(
            "One document drives the editor, the generated code, and the live preview \u2014 they never drift apart.",
            fontSize = 16.sp,
            color = Muted,
        )
    }
}

@Composable
private fun Footer() {
    Column(Modifier.offset(x = 64.dp, y = 800.dp).width(1472.dp)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Rule))
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "LUTTER \u2014 DESIGN VISUALLY, SHIP COMPOSE",
                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, letterSpacing = 1.5.sp),
                color = Muted,
            )
            Spacer(Modifier.weight(1f))
            LegendLine(dashed = false)
            Spacer(Modifier.width(8.dp))
            Text("GENERATED PATH", style = mono(10f), color = Soft)
            Spacer(Modifier.width(20.dp))
            LegendLine(dashed = true)
            Spacer(Modifier.width(8.dp))
            Text("LIVE PATH", style = mono(10f), color = Soft)
        }
    }
}

private fun mono(size: Float, tracked: Float = 0f) = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = size.sp,
    letterSpacing = tracked.sp,
)

@Composable
private fun LegendLine(dashed: Boolean) {
    Canvas(Modifier.size(width = 30.dp, height = 4.dp)) {
        drawLine(
            color = Soft,
            start = Offset(0f, size.height / 2),
            end = Offset(size.width, size.height / 2),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null,
        )
    }
}

@Composable
private fun MaskedLabel(x: Float, y: Float, text: String) {
    Box(
        Modifier.offset(x = x.dp, y = y.dp).clip(RoundedCornerShape(2.dp)).background(Paper)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text, style = mono(11f, 1.sp.value), color = Soft)
    }
}

@Composable
private fun Tag(text: String, focal: Boolean = false) {
    Box(
        Modifier.clip(RoundedCornerShape(4.dp))
            .background(if (focal) Accent else Panel2)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text,
            style = mono(10f, 1.5.sp.value),
            color = if (focal) AccentInk else Soft,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun NodeCard(rect: Rect, tag: String, title: String, body: String, focal: Boolean = false) {
    Column(
        Modifier.offset(x = rect.x.dp, y = rect.y.dp).size(width = rect.w.dp, height = rect.h.dp)
            .clip(RoundedCornerShape(8.dp)).background(Panel)
            .border(if (focal) 1.5.dp else 1.dp, if (focal) Accent else Rule, RoundedCornerShape(8.dp))
            .padding(16.dp),
    ) {
        Tag(tag, focal)
        Spacer(Modifier.height(12.dp))
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Spacer(Modifier.height(5.dp))
        Text(body, fontSize = 14.sp, lineHeight = 20.sp, color = Muted)
    }
}

@Composable
private fun InterpreterCard() {
    Box(
        Modifier.offset(x = InterpreterRect.x.dp, y = InterpreterRect.y.dp)
            .size(width = InterpreterRect.w.dp, height = InterpreterRect.h.dp),
    ) {
        Column(
            Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Panel2).padding(16.dp),
        ) {
            Tag("LIVE")
            Spacer(Modifier.height(12.dp))
            Text("Interpreter", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.height(5.dp))
            Text(
                "The same document renders through the runtime while you edit \u2014 what you see is what the generated code will do.",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = Muted,
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            drawRoundRect(
                color = Soft,
                topLeft = Offset(1.dp.toPx(), 1.dp.toPx()),
                size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
                cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                style = Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)),
                ),
            )
        }
    }
}

/** All connectors, drawn before the nodes so lines sit behind boxes. */
@Composable
private fun Edges() {
    Canvas(Modifier.fillMaxSize()) {
        val s = size.width / 1600f
        fun p(x: Float, y: Float) = Offset(x * s, y * s)

        fun straight(from: Offset, to: Offset, color: Color, dashed: Boolean = false) {
            drawLine(
                color = color,
                start = from,
                end = to,
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Butt,
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4f * s, 3f * s)) else null,
            )
            arrowHead(tip = to, dir = Offset(1f, 0f), color = color, s = s)
        }

        fun vertical(x: Float, y1: Float, y2: Float, color: Color, dashed: Boolean, hopY: Float? = null) {
            val path = Path()
            path.moveTo(x * s, y1 * s)
            if (hopY == null) {
                path.lineTo(x * s, y2 * s)
            } else {
                path.lineTo(x * s, (hopY - 8f) * s)
                path.quadraticBezierTo((x + 16f) * s, hopY * s, x * s, (hopY + 8f) * s)
                path.lineTo(x * s, y2 * s)
            }
            drawPath(
                path,
                color,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Butt,
                    pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4f * s, 3f * s)) else null,
                ),
            )
            arrowHead(tip = p(x, y2), dir = Offset(0f, 1f), color = color, s = s)
        }

        // Chain: same-row neighbours, straight lines.
        straight(p(394f, 254f), p(434f, 254f), Soft)
        straight(p(744f, 254f), p(784f, 254f), Soft)
        straight(p(1114f, 254f), p(1154f, 254f), Soft)

        // Document -> Interpreter (dashed, hops over the codegen corridor at y=372).
        vertical(584f, 338f, 404f, Soft, dashed = true, hopY = 372f)

        // Codegen fan ports at thirds of its bottom edge (1154..1536): x=1281, x=1409.
        vertical(1281f, 338f, 616f, Accent, dashed = false)
        // Codegen -> Desktop: down, left along y=372 (hopping the x=1281 vertical), down into Desktop.
        val toDesktop = Path()
        toDesktop.moveTo(1409f * s, 338f * s)
        toDesktop.lineTo(1409f * s, 372f * s)
        toDesktop.lineTo(1273f * s, 372f * s)
        toDesktop.quadraticBezierTo(1281f * s, 364f * s, 1289f * s, 372f * s)
        toDesktop.lineTo(432f * s, 372f * s)
        toDesktop.quadraticBezierTo(424f * s, 372f * s, 424f * s, 380f * s)
        toDesktop.lineTo(424f * s, 616f * s)
        drawPath(toDesktop, Accent, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Butt))
        arrowHead(tip = p(424f, 616f), dir = Offset(0f, 1f), color = Accent, s = s)

        // Interpreter -> outputs (dashed).
        vertical(560f, 536f, 616f, Soft, dashed = true)
        vertical(1000f, 536f, 616f, Soft, dashed = true)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.arrowHead(tip: Offset, dir: Offset, color: Color, s: Float) {
    val back = tip - dir * (10f * s)
    val perp = Offset(-dir.y, dir.x) * (4.5f * s)
    val tri = Path()
    tri.moveTo(tip.x, tip.y)
    tri.lineTo(back.x + perp.x, back.y + perp.y)
    tri.lineTo(back.x - perp.x, back.y - perp.y)
    tri.close()
    drawPath(tri, color)
}
