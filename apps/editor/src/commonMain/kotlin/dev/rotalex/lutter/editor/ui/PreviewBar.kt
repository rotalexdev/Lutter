package dev.rotalex.lutter.editor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.rotalex.lutter.editor.PreviewConfiguration
import dev.rotalex.lutter.editor.PreviewDevice
import dev.rotalex.lutter.editor.PreviewOrientation
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.ui.DropdownField

/**
 * The preview controls above the canvas: device, orientation, locale, font scale, scheme and
 * run mode, in one bar — no new sheet host, and no second home for canvas actions.
 *
 * Every control mutates only [config] (or [running]): nothing here dispatches a command, so
 * preview configuration never enters the document or its history.
 */
@Composable
internal fun PreviewBar(
    document: UiDocument,
    hostLocale: String,
    config: PreviewConfiguration,
    onConfigChange: (PreviewConfiguration) -> Unit,
    running: Boolean,
    onRunningChange: (Boolean) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    var open: Boolean by remember { mutableStateOf(false) }
    var customOpen: Boolean by remember { mutableStateOf(false) }
    val locales: List<String> =
        remember(document, hostLocale) {
            PreviewConfiguration.locales(document, hostLocale)
        }
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.fillMaxWidth().testTag("preview-bar"),
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = if (compact) 6.dp else 2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Button(
                    onClick = { onRunningChange(!running) },
                    modifier =
                        Modifier.heightIn(min = if (compact) 48.dp else 36.dp).testTag("run-toggle"),
                ) {
                    Icon(
                        if (running) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = if (running) "Stop" else "Run",
                    )
                    Text(
                        text = if (running) "Stop" else "Run",
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
                IconButton(
                    onClick = { open = !open },
                    modifier =
                        Modifier.size(if (compact) 48.dp else 36.dp).testTag("preview-controls-toggle"),
                ) {
                    Icon(
                        Icons.Filled.ScreenRotation,
                        contentDescription = "Preview settings",
                    )
                }
                Text(
                    text =
                        listOfNotNull(
                            config.device.takeIf { it != PreviewDevice.Fit }?.name,
                            config.locale.takeIf { it.isNotBlank() },
                            if (config.fontScale != 1f) "${config.fontScale}x" else null,
                            if (config.dark) "dark" else null,
                        ).joinToString(" · ")
                            .ifBlank { "Fit" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
            Box(modifier = Modifier.weight(1f, fill = false)) {
                DropdownMenu(
                    expanded = open,
                    onDismissRequest = { open = false },
                    modifier = Modifier.widthIn(min = 280.dp, max = 360.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DropdownField(
                            value = config.device,
                            label = { device ->
                                when (device) {
                                    PreviewDevice.Fit -> "Fit"
                                    PreviewDevice.Custom -> "Custom"
                                    else -> device.name
                                }
                            },
                            options = PreviewDevice.entries,
                            onSelect = { device ->
                                onConfigChange(config.copy(device = device))
                                customOpen = device == PreviewDevice.Custom
                            },
                            tag = "preview-device",
                            compact = compact,
                        )
                        if (customOpen || config.device == PreviewDevice.Custom) {
                            var widthText: String by remember(config.customWidthDp) {
                                mutableStateOf(config.customWidthDp.toString())
                            }
                            var heightText: String by remember(config.customHeightDp) {
                                mutableStateOf(config.customHeightDp.toString())
                            }
                            val width = widthText.toIntOrNull() ?: -1
                            val height = heightText.toIntOrNull() ?: -1
                            val error = PreviewConfiguration.customError(width, height)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = widthText,
                                    onValueChange = { widthText = it },
                                    label = { Text("Width dp") },
                                    singleLine = true,
                                    isError = error != null,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f).testTag("preview-custom-width"),
                                )
                                OutlinedTextField(
                                    value = heightText,
                                    onValueChange = { heightText = it },
                                    label = { Text("Height dp") },
                                    singleLine = true,
                                    isError = error != null,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f).testTag("preview-custom-height"),
                                )
                            }
                            if (error != null) {
                                Text(
                                    text = error,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.testTag("preview-custom-error"),
                                )
                            } else {
                                Button(
                                    onClick = {
                                        onConfigChange(
                                            config.copy(
                                                device = PreviewDevice.Custom,
                                                customWidthDp = width,
                                                customHeightDp = height,
                                            ),
                                        )
                                    },
                                    modifier = Modifier.testTag("preview-custom-apply"),
                                ) {
                                    Text("Apply size")
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            IconButton(
                                onClick = {
                                    onConfigChange(
                                        config.copy(
                                            orientation =
                                                if (config.orientation == PreviewOrientation.Portrait) {
                                                    PreviewOrientation.Landscape
                                                } else {
                                                    PreviewOrientation.Portrait
                                                },
                                        ),
                                    )
                                },
                                modifier =
                                    Modifier
                                        .size(if (compact) 48.dp else 40.dp)
                                        .testTag("preview-orientation")
                                        .semantics {
                                            contentDescription =
                                                if (config.orientation == PreviewOrientation.Portrait) {
                                                    "Landscape"
                                                } else {
                                                    "Portrait"
                                                }
                                        },
                            ) {
                                Icon(Icons.Filled.ScreenRotation, contentDescription = null)
                            }
                            IconButton(
                                onClick = { onConfigChange(config.copy(dark = !config.dark)) },
                                modifier =
                                    Modifier
                                        .size(if (compact) 48.dp else 40.dp)
                                        .testTag("preview-dark")
                                        .semantics {
                                            contentDescription =
                                                if (config.dark) "Light preview" else "Dark preview"
                                        },
                            ) {
                                Icon(
                                    if (config.dark) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                    contentDescription = null,
                                )
                            }
                            Text(
                                text =
                                    if (config.orientation == PreviewOrientation.Portrait) {
                                        "Portrait"
                                    } else {
                                        "Landscape"
                                    },
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        DropdownField(
                            value = config.locale,
                            label = { it },
                            options = locales,
                            onSelect = { onConfigChange(config.copy(locale = it)) },
                            tag = "preview-locale",
                            compact = compact,
                        )
                        DropdownField(
                            value = config.fontScale,
                            label = { "${it}x" },
                            options = PreviewConfiguration.FONT_SCALES,
                            onSelect = { onConfigChange(config.copy(fontScale = it)) },
                            tag = "preview-font-scale",
                            compact = compact,
                        )
                        Surface(shape = RoundedCornerShape(8.dp)) {
                            Button(
                                onClick = { onConfigChange(config.reset(hostLocale)) },
                                modifier = Modifier.testTag("preview-reset"),
                            ) {
                                Text("Reset preview")
                            }
                        }
                    }
                }
            }
        }
    }
}
