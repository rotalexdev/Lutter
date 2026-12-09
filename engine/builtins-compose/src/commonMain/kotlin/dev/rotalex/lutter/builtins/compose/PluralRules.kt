package dev.rotalex.lutter.builtins.compose

import dev.rotalex.lutter.model.doc.PluralCategory

/**
 * CLDR cardinal plural selection for integer counts, by language subtag.
 *
 * The rule table is the integer slice of CLDR's cardinal rules — the categories
 * a whole-number count can reach — over the languages documents declare here;
 * an unlisted language answers `other`, which every plural declaration must
 * carry, so an unlisted language still renders.
 */
internal fun pluralCategory(language: String, count: Int): PluralCategory {
    val n: Int = kotlin.math.abs(count)
    return when (language.lowercase()) {
        "ar" -> when {
            n == 0 -> PluralCategory.Zero
            n == 1 -> PluralCategory.One
            n == 2 -> PluralCategory.Two
            n % 100 in 3..10 -> PluralCategory.Few
            n % 100 in 11..99 -> PluralCategory.Many
            else -> PluralCategory.Other
        }

        "ru", "uk", "be", "hr", "sr", "bs" -> when {
            n % 10 == 1 && n % 100 != 11 -> PluralCategory.One
            n % 10 in 2..4 && n % 100 !in 12..14 -> PluralCategory.Few
            else -> PluralCategory.Many
        }

        "pl" -> when {
            n == 1 -> PluralCategory.One
            n % 10 in 2..4 && n % 100 !in 12..14 -> PluralCategory.Few
            n != 1 && (n % 10 in 0..1 || n % 10 in 5..9 || n % 100 in 12..14) -> PluralCategory.Many
            else -> PluralCategory.Other
        }

        "cs", "sk" -> when {
            n == 1 -> PluralCategory.One
            n in 2..4 -> PluralCategory.Few
            else -> PluralCategory.Other
        }

        "he" -> when {
            n == 1 -> PluralCategory.One
            n == 2 -> PluralCategory.Two
            n % 10 == 0 && n > 10 -> PluralCategory.Many
            else -> PluralCategory.Other
        }

        "sl" -> when {
            n % 100 == 1 -> PluralCategory.One
            n % 100 == 2 -> PluralCategory.Two
            n % 100 in 3..4 -> PluralCategory.Few
            else -> PluralCategory.Other
        }

        "ga" -> when {
            n == 1 -> PluralCategory.One
            n == 2 -> PluralCategory.Two
            n in 3..6 -> PluralCategory.Few
            n in 7..10 -> PluralCategory.Many
            else -> PluralCategory.Other
        }

        "fr" -> when {
            n in 0..1 -> PluralCategory.One
            n % 1_000_000 == 0 -> PluralCategory.Many
            else -> PluralCategory.Other
        }

        "ja", "zh", "ko", "id", "vi", "th", "ms" -> PluralCategory.Other

        else -> if (n == 1) PluralCategory.One else PluralCategory.Other
    }
}
