package dev.rotalex.lutter.builtins.compose

import androidx.compose.ui.text.font.FontFamily

/** The family these font bytes decode to, or null when they are not a decodable font. */
internal expect fun ByteArray.toFontFamily(identity: String): FontFamily?
