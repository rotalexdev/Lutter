package dev.rotalex.lutter.builtins.compose

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import java.io.ByteArrayInputStream

@Suppress("UNUSED_PARAMETER")
internal actual fun ByteArray.toFontFamily(identity: String): FontFamily? {
    val typeface: Typeface? = try {
        Typeface.createFromStream(ByteArrayInputStream(this))
    } catch (failure: Throwable) {
        null
    }
    return typeface?.let { FontFamily(it) }
}
