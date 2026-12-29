package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.UiDocument

/** The device frame the preview lays out at, or fit when the page takes the canvas as it comes. */
public enum class PreviewDevice(
    public val sizeDp: Pair<Int, Int>?,
) {
    /** The page takes the whole canvas, as it always did. */
    Fit(null),

    /** A phone at 390 by 844 dp. */
    Phone(390 to 844),

    /** A small phone at 360 by 640 dp. */
    SmallPhone(360 to 640),

    /** A tablet at 800 by 1280 dp. */
    Tablet(800 to 1280),

    /** A desktop window at 1280 by 800 dp. */
    Desktop(1280 to 800),

    /** A frame the author sizes by hand, within [PreviewConfiguration] bounds. */
    Custom(null),
}

/** Which way up the frame stands. */
public enum class PreviewOrientation {
    Portrait,
    Landscape,
}

/**
 * How the preview is drawn: its frame, locale, font scale and scheme.
 *
 * Session state, never document state: changing any of it re-renders and writes nothing. Fit is
 * the default, so an untouched configuration draws exactly the canvas that always existed.
 */
public data class PreviewConfiguration(
    public val device: PreviewDevice = PreviewDevice.Fit,
    public val orientation: PreviewOrientation = PreviewOrientation.Portrait,
    public val customWidthDp: Int = 390,
    public val customHeightDp: Int = 844,
    public val locale: String = "en",
    public val fontScale: Float = 1f,
    public val dark: Boolean = false,
) {
    /** The frame size in dp at this orientation, or null under [PreviewDevice.Fit]. */
    public fun frameDp(): Pair<Int, Int>? {
        val base: Pair<Int, Int> =
            when (device) {
                PreviewDevice.Fit -> return null
                PreviewDevice.Custom -> customWidthDp to customHeightDp
                else -> device.sizeDp ?: return null
            }
        return if (orientation == PreviewOrientation.Landscape) {
            base.second to base.first
        } else {
            base
        }
    }

    /** The width distinct breakpoints answer for, or null when the frame is the window's. */
    public fun forcedWidthDp(): Int? = frameDp()?.first

    /** This configuration back at fit, unit scale, light scheme and the host locale. */
    public fun reset(hostLocale: String): PreviewConfiguration = DEFAULT.copy(locale = hostLocale)

    public companion object {
        /** The untouched configuration: fit everything, at the host's own locale. */
        public val DEFAULT: PreviewConfiguration = PreviewConfiguration()

        /** The font scales the preview bar offers, in order. */
        public val FONT_SCALES: List<Float> = listOf(0.85f, 1f, 1.3f, 2f)

        /** The smallest custom frame edge, in dp. */
        public const val MIN_CUSTOM_DP: Int = 240

        /** The largest custom frame edge, in dp. */
        public const val MAX_CUSTOM_DP: Int = 2560

        /** The inline error for a custom size outside the bounds, or null when it fits. */
        public fun customError(
            widthDp: Int,
            heightDp: Int,
        ): String? =
            if (widthDp in MIN_CUSTOM_DP..MAX_CUSTOM_DP && heightDp in MIN_CUSTOM_DP..MAX_CUSTOM_DP) {
                null
            } else {
                "Custom size must be between $MIN_CUSTOM_DP and $MAX_CUSTOM_DP dp"
            }

        /** The width preset a pinned editor window class used to force. */
        public fun forWindowClass(windowClass: EditorWindowClass): PreviewDevice =
            when (windowClass) {
                EditorWindowClass.Compact -> PreviewDevice.Fit
                EditorWindowClass.Medium -> PreviewDevice.Custom
                EditorWindowClass.Expanded -> PreviewDevice.Custom
            }

        /**
         * Every locale the selector offers for [document]: the host's, each one its resource
         * qualifiers declare, and `ar` so layout direction can be checked before translations
         * exist.
         */
        public fun locales(
            document: UiDocument,
            hostLocale: String,
        ): List<String> =
            listOf(hostLocale) +
                document.resources.values
                    .flatMap { decl -> decl.variants }
                    .flatMap { variant -> variant.qualifiers }
                    .filterIsInstance<Qualifier.Locale>()
                    .map { it.tag }
                    .distinct() +
                "ar"
    }
}
