package dev.rotalex.lutter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A colour value edited as a packed `0xAARRGGBB` Int: swatch, hex readout, and a picker
 * (HSV field, hue/alpha sliders, hex text, swatch rows) in a sheet or a dialog.
 *
 * Raw Int on purpose: `:core:ui` may not depend on `:core:model` (the module graph keeps
 * this leaf dependency-free), so the typed wrapper that turns an edit into a model colour
 * lives with the caller. [parseHexColor] is the one hex parser both sides share.
 */
@Composable
public fun ColorField(
    argb: Int,
    onApply: (Int) -> Unit,
    modifier: Modifier = Modifier,
    allowAlpha: Boolean = true,
    swatches: List<Pair<String, Int>> = emptyList(),
    recent: List<Int> = emptyList(),
    tag: String = "color-field",
    pickLabel: String = "Pick colour",
) {
    var showPicker by remember(argb) { mutableStateOf(false) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(48.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    .background(Color(argb), RoundedCornerShape(8.dp))
                    .clickable { showPicker = true }
                    .testTag(if (tag.startsWith("inspector")) tag else "$tag-swatch"),
            )
            Spacer(Modifier.width(8.dp))
            Text("#%08X".format(argb))
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = { showPicker = true },
                modifier = Modifier.heightIn(min = 48.dp).testTag("$tag-pick"),
            ) {
                Text(pickLabel)
            }
        }
    }
    if (showPicker) {
        ColorPicker(
            initialArgb = argb,
            allowAlpha = allowAlpha,
            swatches = swatches,
            recent = recent,
            tag = tag,
            onDismiss = { showPicker = false },
            onApply = { picked ->
                onApply(picked)
                showPicker = false
            },
        )
    }
}

/** Parses `#RRGGBB` or `#AARRGGBB` (with or without `#`) into a packed argb Int, or null. */
public fun parseHexColor(
    text: String,
    allowAlpha: Boolean,
): Int? {
    val cleaned = text.trim().removePrefix("#")
    return when (cleaned.length) {
        6 -> {
            val rgb = cleaned.toLongOrNull(16)?.toInt() ?: return null
            (0xFF shl 24) or rgb
        }

        8 -> {
            val parsed = cleaned.toLongOrNull(16)?.toInt() ?: return null
            if (allowAlpha) parsed else (0xFF shl 24) or (parsed and 0x00FFFFFF)
        }

        else -> {
            null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun ColorPicker(
    initialArgb: Int,
    allowAlpha: Boolean,
    swatches: List<Pair<String, Int>>,
    recent: List<Int>,
    tag: String,
    onDismiss: () -> Unit,
    onApply: (Int) -> Unit,
) {
    var hsv by remember(initialArgb) { mutableStateOf(rgbToHsv(initialArgb)) }
    var alpha by remember(initialArgb) {
        mutableStateOf(if (allowAlpha) ((initialArgb ushr 24) and 0xFF) / 255f else 1f)
    }
    var hexText by remember(initialArgb) { mutableStateOf("#%08X".format(initialArgb)) }
    var hexError by remember(initialArgb) { mutableStateOf<String?>(null) }

    fun selected(): Int = hsvToArgb(hsv[0], hsv[1], hsv[2], if (allowAlpha) (alpha * 255).roundToInt() else 255)

    fun syncHex() {
        hexText = "#%08X".format(selected())
        hexError = null
    }

    val content: @Composable (Dp) -> Unit = { maxHeight ->
        Column(
            modifier = Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .focusable()
                    .testTag("inspector-hsv")
                    .onPreviewKeyEvent { keyEvent ->
                        if (KeyEventType.KeyDown != keyEvent.type) {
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
                    }.pointerInput(allowAlpha) {
                        fun update(offset: Offset) {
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
                val hueColor = Color(hsvToArgb(hsv[0], 1f, 1f, 255))
                drawRect(
                    brush = Brush.horizontalGradient(listOf(Color.White, hueColor)),
                )
                drawRect(
                    brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)),
                )
                drawCircle(
                    color = Color.White,
                    radius = 10f,
                    center = Offset(hsv[1] * size.width, (1f - hsv[2]) * size.height),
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
            if (allowAlpha) {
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
                            val parsed = parseHexColor(hexText, allowAlpha)
                            if (parsed == null) {
                                hexError = "Expected #RRGGBB or #AARRGGBB"
                            } else {
                                onApply(parsed)
                            }
                        },
                    ),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("$tag-hex"),
            )
            if (swatches.isNotEmpty()) {
                Text("Theme", style = MaterialTheme.typography.labelMedium)
                SwatchRow(swatches) { onApply(it) }
            }
            if (recent.isNotEmpty()) {
                Text("Recent", style = MaterialTheme.typography.labelMedium)
                SwatchRow(recent.map { "recent" to it }) { onApply(it) }
            }
            Row {
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Cancel")
                }
                Spacer(Modifier.weight(1f))
                OutlinedButton(
                    onClick = {
                        val parsed = parseHexColor(hexText, allowAlpha)
                        if (parsed == null && hexText.trim() != "#%08X".format(selected())) {
                            hexError = "Expected #RRGGBB or #AARRGGBB"
                        } else {
                            onApply(parsed ?: selected())
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("$tag-apply"),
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
    swatches: List<Pair<String, Int>>,
    onPick: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        swatches.take(8).forEach { (name, argb) ->
            Box(
                Modifier
                    .size(48.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    .background(Color(argb), RoundedCornerShape(8.dp))
                    .clickable { onPick(argb) }
                    .semantics { contentDescription = name },
            )
        }
    }
}

private fun rgbToHsv(argb: Int): FloatArray {
    val r = ((argb ushr 16) and 0xFF) / 255f
    val g = ((argb ushr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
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
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = v - c
    val (r, g, b) =
        when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(x, c, 0f)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
    val ri = ((r + m) * 255).roundToInt().coerceIn(0, 255)
    val gi = ((g + m) * 255).roundToInt().coerceIn(0, 255)
    val bi = ((b + m) * 255).roundToInt().coerceIn(0, 255)
    return (alpha.coerceIn(0, 255) shl 24) or (ri shl 16) or (gi shl 8) or bi
}
