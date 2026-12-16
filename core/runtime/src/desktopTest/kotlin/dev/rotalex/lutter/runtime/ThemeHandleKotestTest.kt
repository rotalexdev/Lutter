package dev.rotalex.lutter.runtime

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import dev.rotalex.lutter.model.doc.TextRole
import dev.rotalex.lutter.model.doc.TextStyleSpec
import dev.rotalex.lutter.model.doc.ThemeDecl
import dev.rotalex.lutter.model.doc.TokenName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ThemeId
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.value.Value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

/**
 * The theme handle as a Kotest spec, mirroring `ThemeHandleTest`
 * assertion for assertion: a typography role becomes a real
 * `TextStyle`, absent keys keep the default, and a key this engine
 * cannot spell refuses the whole role.
 *
 * Fifth file of the T2 migration inside `:core:runtime`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ThemeHandleKotestTest :
    FunSpec({

        val fontSize: PropertyKey = PropertyKey("fontSize")
        val lineHeight: PropertyKey = PropertyKey("lineHeight")
        val letterSpacing: PropertyKey = PropertyKey("letterSpacing")
        val color: PropertyKey = PropertyKey("color")
        val teal: Color = ColorArgb.parse("#FF00695C").toCompose()

        test("a role carrying a size becomes a real TextStyle") {
            val style: TextStyle =
                textStyleOf(mapOf(fontSize to Value.Sp(28f))).shouldNotBeNull()

            style.fontSize shouldBe 28.sp
        }

        test("an absent key keeps the default, which is the argument codegen leaves out") {
            val style: TextStyle =
                textStyleOf(mapOf(fontSize to Value.Sp(28f))).shouldNotBeNull()

            style.lineHeight shouldBe TextUnit.Unspecified
            style.letterSpacing shouldBe TextUnit.Unspecified
            style.color shouldBe Color.Unspecified
        }

        test("every key a role may carry is spelled") {
            val style: TextStyle =
                textStyleOf(
                    mapOf(
                        fontSize to Value.Sp(12f),
                        lineHeight to Value.Sp(16f),
                        letterSpacing to Value.Sp(2f),
                        color to Value.Color(ColorArgb.parse("#FF00695C")),
                    ),
                ).shouldNotBeNull()

            style.fontSize shouldBe 12.sp
            style.lineHeight shouldBe 16.sp
            style.letterSpacing shouldBe 2.sp
            style.color shouldBe teal
        }

        test("a key this engine does not spell refuses the whole role") {
            textStyleOf(mapOf(PropertyKey("baselineShift") to Value.Sp(1f))).shouldBeNull()
        }

        test("a key carrying the wrong kind refuses rather than being dropped") {
            textStyleOf(mapOf(fontSize to Value.Dp(28f))).shouldBeNull()
        }

        test("an empty role draws as the default, because an absent key is not a refusal") {
            val style: TextStyle =
                textStyleOf(emptyMap()).shouldNotBeNull()

            style.fontSize shouldBe TextUnit.Unspecified
            style.lineHeight shouldBe TextUnit.Unspecified
            style.letterSpacing shouldBe TextUnit.Unspecified
            style.color shouldBe Color.Unspecified
        }

        test("a name the theme declares is the document's, and a name it does not is Material's") {
            val brand: ThemeDecl =
                ThemeDecl(
                    id = ThemeId("t_brand"),
                    name = "Brand",
                    typography = mapOf(TextRole("caption") to mapOf(fontSize to Value.Sp(28f))),
                )

            val declared: TextStyleSpec =
                typographyRole(brand, TokenName("caption")).shouldNotBeNull()

            textStyleOf(declared).shouldNotBeNull().fontSize shouldBe 28.sp

            typographyRole(brand, TokenName("md.typography.bodyLarge")).shouldBeNull()
            typographyRole(null, TokenName("md.typography.bodyLarge")).shouldBeNull()
        }
    })
