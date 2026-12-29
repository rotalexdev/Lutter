package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.doc.ColorRole
import dev.rotalex.lutter.model.value.ColorArgb
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The 36 Material 3 colour roles the runtime (`UiScreen.colorSchemeOf`) and codegen
 * (`ThemeEmitter.ColorRoles`) actually resolve, in the order `colorSchemeOf` publishes
 * them. Derived from those two lists; a role neither side reads is not offered here.
 */
public val ThemeColorRoles: List<String> =
    listOf(
        "primary",
        "onPrimary",
        "primaryContainer",
        "onPrimaryContainer",
        "inversePrimary",
        "secondary",
        "onSecondary",
        "secondaryContainer",
        "onSecondaryContainer",
        "tertiary",
        "onTertiary",
        "tertiaryContainer",
        "onTertiaryContainer",
        "background",
        "onBackground",
        "surface",
        "onSurface",
        "surfaceVariant",
        "onSurfaceVariant",
        "surfaceTint",
        "inverseSurface",
        "inverseOnSurface",
        "error",
        "onError",
        "errorContainer",
        "onErrorContainer",
        "outline",
        "outlineVariant",
        "scrim",
        "surfaceBright",
        "surfaceContainer",
        "surfaceContainerHigh",
        "surfaceContainerHighest",
        "surfaceContainerLow",
        "surfaceContainerLowest",
        "surfaceDim",
    )

/** A light/dark pair generated for one role. Mirrors the model's `ColorSpec` shape. */
public data class GeneratedColor(
    public val light: ColorArgb,
    public val dark: ColorArgb,
)

/** The foreground/background pairs WCAG contrast is checked on: on-role to base role. */
public val STANDARD_ON_PAIRS: List<Pair<String, String>> =
    listOf(
        "onPrimary" to "primary",
        "onPrimaryContainer" to "primaryContainer",
        "onSecondary" to "secondary",
        "onSecondaryContainer" to "secondaryContainer",
        "onTertiary" to "tertiary",
        "onTertiaryContainer" to "tertiaryContainer",
        "onBackground" to "background",
        "onSurface" to "surface",
        "onSurfaceVariant" to "surfaceVariant",
        "inverseOnSurface" to "inverseSurface",
        "onError" to "error",
        "onErrorContainer" to "errorContainer",
    )

internal data class Hsl(
    val h: Float,
    val s: Float,
    val l: Float,
)

/**
 * Generates the full role set from [seed] by a deterministic tonal derivation in own code.
 *
 * How this differs from Material Color Utilities: MCU puts the seed into HCT (hue,
 * chroma, tone in L*a*b*), builds tonal palettes at fixed tones (primary key tone 40
 * light / 80 dark, and so on), and derives secondary/tertiary/neutral palettes by hue
 * rotation and chroma scaling. This derivation works in HSL instead: hues rotate from
 * the seed's hue, saturation is scaled per role family, and lightness is picked per
 * role. The result is a coherent, readable scheme anchored on the seed colour — the
 * seed itself lands close to `primary` — but it is NOT HCT-identical and must never be
 * presented as the M3 baseline scheme. There is no material-color-utilities dependency
 * in this repository, and adding one needs owner approval; this is the own-code stand-in.
 *
 * Determinism is the contract: same seed, byte-identical roles, on every target. All
 * rounding goes through [roundToInt] on the final channels only.
 */
public fun generateRoles(seed: ColorArgb): Map<ColorRole, GeneratedColor> {
    val seedHsl = rgbToHsl(seed)

    fun tone(
        hueShift: Float,
        saturationScale: Float,
        lightLightness: Float,
        darkLightness: Float,
    ): GeneratedColor {
        val sat = (seedHsl.s * saturationScale).coerceIn(0f, 1f)
        return GeneratedColor(
            light = hslToRgb(Hsl(normHue(seedHsl.h + hueShift), sat, lightLightness)),
            dark = hslToRgb(Hsl(normHue(seedHsl.h + hueShift), sat, darkLightness)),
        )
    }

    val primary = tone(0f, 1f, 0.40f, 0.80f)
    val secondary = tone(0f, 0.45f, 0.40f, 0.80f)
    val tertiary = tone(60f, 0.70f, 0.40f, 0.80f)
    val neutral = Hsl(seedHsl.h, (seedHsl.s * 0.10f).coerceIn(0f, 1f), 0.10f)
    val neutralVariant = Hsl(seedHsl.h, (seedHsl.s * 0.20f).coerceIn(0f, 1f), 0.10f)
    val error =
        GeneratedColor(
            light = ColorArgb.parse("#FFBA1A1A"),
            dark = ColorArgb.parse("#FFFFB4AB"),
        )

    fun onFor(
        pair: GeneratedColor,
        darkText: Boolean,
    ): GeneratedColor =
        GeneratedColor(
            light = if (darkText) ColorArgb.rgb(255, 255, 255) else ColorArgb.rgb(0, 0, 0),
            dark = if (darkText) ColorArgb.rgb(0, 0, 0) else ColorArgb.rgb(255, 255, 255),
        )

    val onPrimary = onFor(primary, darkText = true)
    val onSecondary = onFor(secondary, darkText = true)
    val onTertiary = onFor(tertiary, darkText = true)
    val onError = onFor(error, darkText = true)
    val surface =
        GeneratedColor(
            light = hslToRgb(neutral.copy(l = 0.98f)),
            dark = hslToRgb(neutral.copy(l = 0.06f)),
        )
    val onSurface = onFor(surface, darkText = false)
    val background = surface
    val onBackground = onSurface
    val surfaceVariant =
        GeneratedColor(
            light = hslToRgb(neutralVariant.copy(l = 0.90f)),
            dark = hslToRgb(neutralVariant.copy(l = 0.30f)),
        )
    val onSurfaceVariant = onFor(surfaceVariant, darkText = false)
    val primaryContainer = tone(0f, 0.85f, 0.90f, 0.30f)
    val onPrimaryContainer = onFor(primaryContainer, darkText = false)
    val secondaryContainer = tone(0f, 0.40f, 0.90f, 0.30f)
    val onSecondaryContainer = onFor(secondaryContainer, darkText = false)
    val tertiaryContainer = tone(60f, 0.60f, 0.90f, 0.30f)
    val onTertiaryContainer = onFor(tertiaryContainer, darkText = false)
    val errorContainer =
        GeneratedColor(
            light = ColorArgb.parse("#FFFFDAD6"),
            dark = ColorArgb.parse("#FF93000A"),
        )
    val onErrorContainer = onFor(errorContainer, darkText = false)
    val inverseSurface =
        GeneratedColor(
            light = hslToRgb(neutral.copy(l = 0.20f)),
            dark = hslToRgb(neutral.copy(l = 0.90f)),
        )
    val inverseOnSurface = onFor(inverseSurface, darkText = true)
    val outline =
        GeneratedColor(
            light = hslToRgb(neutralVariant.copy(l = 0.50f)),
            dark = hslToRgb(neutralVariant.copy(l = 0.60f)),
        )
    val outlineVariant =
        GeneratedColor(
            light = hslToRgb(neutralVariant.copy(l = 0.80f)),
            dark = hslToRgb(neutralVariant.copy(l = 0.30f)),
        )
    val scrim = GeneratedColor(light = ColorArgb.rgb(0, 0, 0), dark = ColorArgb.rgb(0, 0, 0))
    val byRole =
        mapOf(
            "primary" to primary,
            "onPrimary" to onPrimary,
            "primaryContainer" to primaryContainer,
            "onPrimaryContainer" to onPrimaryContainer,
            "inversePrimary" to primary.copy(light = primary.dark, dark = primary.light),
            "secondary" to secondary,
            "onSecondary" to onSecondary,
            "secondaryContainer" to secondaryContainer,
            "onSecondaryContainer" to onSecondaryContainer,
            "tertiary" to tertiary,
            "onTertiary" to onTertiary,
            "tertiaryContainer" to tertiaryContainer,
            "onTertiaryContainer" to onTertiaryContainer,
            "background" to background,
            "onBackground" to onBackground,
            "surface" to surface,
            "onSurface" to onSurface,
            "surfaceVariant" to surfaceVariant,
            "onSurfaceVariant" to onSurfaceVariant,
            "surfaceTint" to primary,
            "inverseSurface" to inverseSurface,
            "inverseOnSurface" to inverseOnSurface,
            "error" to error,
            "onError" to onError,
            "errorContainer" to errorContainer,
            "onErrorContainer" to onErrorContainer,
            "outline" to outline,
            "outlineVariant" to outlineVariant,
            "scrim" to scrim,
            "surfaceBright" to
                GeneratedColor(light = hslToRgb(neutral.copy(l = 0.98f)), dark = hslToRgb(neutral.copy(l = 0.24f))),
            "surfaceContainer" to
                GeneratedColor(light = hslToRgb(neutral.copy(l = 0.94f)), dark = hslToRgb(neutral.copy(l = 0.12f))),
            "surfaceContainerHigh" to
                GeneratedColor(light = hslToRgb(neutral.copy(l = 0.92f)), dark = hslToRgb(neutral.copy(l = 0.17f))),
            "surfaceContainerHighest" to
                GeneratedColor(light = hslToRgb(neutral.copy(l = 0.90f)), dark = hslToRgb(neutral.copy(l = 0.22f))),
            "surfaceContainerLow" to
                GeneratedColor(light = hslToRgb(neutral.copy(l = 0.96f)), dark = hslToRgb(neutral.copy(l = 0.10f))),
            "surfaceContainerLowest" to
                GeneratedColor(light = ColorArgb.rgb(255, 255, 255), dark = hslToRgb(neutral.copy(l = 0.04f))),
            "surfaceDim" to
                GeneratedColor(light = hslToRgb(neutral.copy(l = 0.87f)), dark = hslToRgb(neutral.copy(l = 0.06f))),
        )
    return ThemeColorRoles.associate { ColorRole(it) to byRole.getValue(it) }
}

/** WCAG 2.x relative luminance of [color], alpha ignored (contrast is over opaque pairs). */
public fun relativeLuminance(color: ColorArgb): Double {
    fun linearize(channel: Int): Double {
        val c = channel / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * linearize(color.red) + 0.7152 * linearize(color.green) + 0.0722 * linearize(color.blue)
}

/** WCAG contrast ratio between [a] and [b]: `(Llighter + 0.05) / (Ldarker + 0.05)`. */
public fun contrastRatio(
    a: ColorArgb,
    b: ColorArgb,
): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val lighter = maxOf(la, lb)
    val darker = minOf(la, lb)
    return (lighter + 0.05) / (darker + 0.05)
}

private fun normHue(h: Float): Float {
    var out = h % 360f
    if (out < 0f) out += 360f
    return out
}

internal fun rgbToHsl(color: ColorArgb): Hsl {
    val r = color.red / 255f
    val g = color.green / 255f
    val b = color.blue / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    val lightness = (max + min) / 2f
    if (delta == 0f) return Hsl(0f, 0f, lightness)
    val saturation =
        if (lightness > 0.5f) delta / (2f - max - min) else delta / (max + min)
    val hue =
        when (max) {
            r -> 60f * (((g - b) / delta) % 6f)
            g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
    return Hsl(normHue(hue), saturation.coerceIn(0f, 1f), lightness)
}

internal fun hslToRgb(hsl: Hsl): ColorArgb {
    val h = normHue(hsl.h) / 60f
    val s = hsl.s.coerceIn(0f, 1f)
    val l = hsl.l.coerceIn(0f, 1f)
    val chroma = (1f - abs(2f * l - 1f)) * s
    val x = chroma * (1f - abs(h % 2f - 1f))
    val m = l - chroma / 2f
    val (r, g, b) =
        when {
            h < 1f -> Triple(chroma, x, 0f)
            h < 2f -> Triple(x, chroma, 0f)
            h < 3f -> Triple(0f, chroma, x)
            h < 4f -> Triple(0f, x, chroma)
            h < 5f -> Triple(x, 0f, chroma)
            else -> Triple(chroma, 0f, x)
        }
    return ColorArgb.rgb(
        ((r + m) * 255f).roundToInt().coerceIn(0, 255),
        ((g + m) * 255f).roundToInt().coerceIn(0, 255),
        ((b + m) * 255f).roundToInt().coerceIn(0, 255),
    )
}
