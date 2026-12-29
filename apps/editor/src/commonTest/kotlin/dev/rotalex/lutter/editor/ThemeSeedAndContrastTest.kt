package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.doc.ColorRole
import dev.rotalex.lutter.model.value.ColorArgb
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The contract for seed derivation and WCAG contrast, stated from the WCAG 2.x definitions
 * and the M3 reference baseline scheme — never from observed output. Black on white is 21:1
 * by definition ((1.0 + 0.05) / (0.0 + 0.05)); a colour against itself is 1:1.
 */
class ThemeSeedAndContrastTest {
    @Test
    fun `contrast of black on white is twenty one to one`() {
        assertEquals(21.0, contrastRatio(ColorArgb.rgb(0, 0, 0), ColorArgb.rgb(255, 255, 255)), 0.001)
        assertEquals(21.0, contrastRatio(ColorArgb.rgb(255, 255, 255), ColorArgb.rgb(0, 0, 0)), 0.001)
    }

    @Test
    fun `contrast of a colour against itself is one to one`() {
        assertEquals(1.0, contrastRatio(ColorArgb.parse("#FF6200EE"), ColorArgb.parse("#FF6200EE")), 0.001)
    }

    @Test
    fun `seed generation is deterministic on a fixed seed`() {
        val seed = ColorArgb.parse("#FF6750A4")
        val first = generateRoles(seed)
        val second = generateRoles(seed)
        assertEquals(first, second)
        assertEquals(ThemeColorRoles.size, first.size, "the full role set is generated")
        for (role in listOf("primary", "onPrimary", "surface", "onSurface", "error", "onError")) {
            assertTrue(first.containsKey(ColorRole(role)), "missing generated role $role")
        }
        assertEquals(first.keys, generateRoles(ColorArgb.parse("#FF6750A4")).keys)
        assertTrue(
            generateRoles(ColorArgb.parse("#FF00696D")) != first,
            "a different seed must not generate the same scheme",
        )
    }

    @Test
    fun `generated on-colors clear the warning threshold against their pairs`() {
        val roles = generateRoles(ColorArgb.parse("#FF6750A4"))
        for ((onRole, role) in STANDARD_ON_PAIRS) {
            val on = roles.getValue(ColorRole(onRole)).light
            val base = roles.getValue(ColorRole(role)).light
            assertTrue(
                contrastRatio(on, base) >= 4.5,
                "$onRole on $role is ${contrastRatio(on, base)}:1, below 4.5:1",
            )
        }
    }
}
