package dev.rotalex.lutter.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The preview configuration value: presets, orientation, custom bounds, window-class migration
 * and reset — pure, session-scoped, never written to a document.
 */
class PreviewConfigurationTest {
    @Test
    fun `fit is the default and forces no width`() {
        val config = PreviewConfiguration.DEFAULT

        assertEquals(PreviewDevice.Fit, config.device)
        assertNull(config.forcedWidthDp())
        assertNull(config.frameDp())
        assertEquals(1f, config.fontScale)
        assertEquals(false, config.dark)
        assertEquals("en", config.locale)
    }

    @Test
    fun `device presets carry their dp size`() {
        assertEquals(390 to 844, PreviewDevice.Phone.sizeDp)
        assertEquals(360 to 640, PreviewDevice.SmallPhone.sizeDp)
        assertEquals(800 to 1280, PreviewDevice.Tablet.sizeDp)
        assertEquals(1280 to 800, PreviewDevice.Desktop.sizeDp)
    }

    @Test
    fun `orientation swaps the frame width and height`() {
        val phone = PreviewConfiguration.DEFAULT.copy(device = PreviewDevice.Phone)
        val landscape = phone.copy(orientation = PreviewOrientation.Landscape)

        assertEquals(390 to 844, phone.frameDp())
        assertEquals(844 to 390, landscape.frameDp())
        assertEquals(844, landscape.forcedWidthDp())
        assertEquals(390, phone.forcedWidthDp())
    }

    @Test
    fun `custom sizes are bounded and invalid ones are refused inline`() {
        val ok = PreviewConfiguration.DEFAULT.copy(customWidthDp = 500, customHeightDp = 700)

        assertEquals(500 to 700, ok.copy(device = PreviewDevice.Custom).frameDp())
        assertTrue(PreviewConfiguration.customError(239, 700) != null)
        assertTrue(PreviewConfiguration.customError(500, 2561) != null)
        assertNull(PreviewConfiguration.customError(240, 2560))
    }

    @Test
    fun `font scale offers exactly the four steps`() {
        assertEquals(listOf(0.85f, 1f, 1.3f, 2f), PreviewConfiguration.FONT_SCALES)
    }

    @Test
    fun `window classes migrate to width presets without moving the chrome`() {
        assertEquals(
            PreviewDevice.Fit,
            PreviewConfiguration.forWindowClass(EditorWindowClass.Compact),
        )
        assertEquals(
            600,
            PreviewConfiguration.DEFAULT
                .copy(
                    device = PreviewConfiguration.forWindowClass(EditorWindowClass.Medium),
                    customWidthDp = EditorWindowClass.MediumWidthDp,
                ).forcedWidthDp(),
        )
        assertEquals(
            840,
            PreviewConfiguration.DEFAULT
                .copy(
                    device = PreviewConfiguration.forWindowClass(EditorWindowClass.Expanded),
                    customWidthDp = EditorWindowClass.ExpandedWidthDp,
                ).forcedWidthDp(),
        )
    }

    @Test
    fun `reset returns to fit at unit scale in the host locale`() {
        val changed =
            PreviewConfiguration.DEFAULT.copy(
                device = PreviewDevice.Tablet,
                orientation = PreviewOrientation.Landscape,
                locale = "ar",
                fontScale = 2f,
                dark = true,
            )

        assertEquals(PreviewConfiguration.DEFAULT, changed.reset(hostLocale = "en"))
    }
}
