package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.diagnostic.Severity

/**
 * Every finding the document currently carries, one clickable row each (Phase 27, T4).
 *
 * A row is the finding's severity dot, its code, its message and where it sits — the same
 * four facts the analysis surface reads — and clicking it hands the finding to [onSelect],
 * which the shell answers by selecting what the finding names and showing the inspector on
 * it. The panel itself holds no session: it renders what it is given, so the wording of
 * "clean" is the only state it owns.
 *
 * Severity colors come from the theme roles (error for errors, tertiary for warnings) so
 * the dot's meaning survives a theme change; the code text carries the same distinction
 * in words, because a color alone would be a signal some readers cannot use.
 */
@Composable
public fun DiagnosticsPane(
    diagnostics: List<Diagnostic>,
    onSelect: (Diagnostic) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.testTag("diagnostics-pane")) {
        Text(
            text = "Diagnostics",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )
        if (diagnostics.isEmpty()) {
            Text(
                text = "No diagnostics — this document analyzes clean.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            return
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(diagnostics.size) { index ->
                val diagnostic: Diagnostic = diagnostics[index]
                DiagnosticRow(
                    diagnostic = diagnostic,
                    onClick = { onSelect(diagnostic) },
                    modifier = Modifier.testTag("diagnostic:${diagnostic.code.value}"),
                )
            }
        }
    }
}

@Composable
private fun DiagnosticRow(
    diagnostic: Diagnostic,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dotColor = when (diagnostic.severity) {
        Severity.Error -> MaterialTheme.colorScheme.error
        Severity.Warning -> MaterialTheme.colorScheme.tertiary
        Severity.Info -> MaterialTheme.colorScheme.outline
    }
    Column(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(10.dp))
            Text(
                text = diagnostic.code.value,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = diagnostic.severity.name,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = diagnostic.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        val where: String = diagnosticLocationCaption(diagnostic)
        if (where.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = where,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Where a finding sits, in the shell's own vocabulary: node, page or declaration, then
 * the path the diagnostic model spells (slot and index, property, step).
 */
internal fun diagnosticLocationCaption(diagnostic: Diagnostic): String {
    val location: dev.rotalex.lutter.model.diagnostic.DiagnosticLocation = diagnostic.location
    val head: String = when {
        location.nodeId != null -> location.nodeId.toString()
        location.pageId != null -> "page ${location.pageId}"
        location.componentDeclId != null -> "component ${location.componentDeclId}"
        else -> "document"
    }
    val property: String? = location.property?.value
    val tail: List<String> = location.path + listOfNotNull(property)
    return if (tail.isEmpty()) head else head + " · " + tail.joinToString(" / ")
}
