package dev.rotalex.lutter.builtins.compose

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import java.io.File

@Suppress("UNUSED_PARAMETER")
internal actual fun ByteArray.toFontFamily(identity: String): FontFamily? {
    val temp: File = try {
        File.createTempFile("lutter-font-", ".tmp")
    } catch (failure: Throwable) {
        return null
    }
    try {
        temp.writeBytes(this)
        val typeface: Typeface? = Typeface.createFromFile(temp)
        return typeface?.let { FontFamily(it) }
    } catch (failure: Throwable) {
        return null
    } finally {
        temp.delete()
    }
}
