package dev.rotalex.lutter.builtins.compose

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr

@OptIn(InternalComposeUiApi::class)
internal actual fun ByteArray.toFontFamily(identity: String): FontFamily? {
    try {
        FontMgr.default?.makeFromData(Data.makeFromBytes(this)) ?: return null
    } catch (failure: Throwable) {
        return null
    }
    return FontFamily(Font(identity, this))
}
