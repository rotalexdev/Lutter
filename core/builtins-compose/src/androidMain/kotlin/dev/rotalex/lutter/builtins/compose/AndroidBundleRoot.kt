package dev.rotalex.lutter.builtins.compose

import android.content.res.AssetManager
import java.io.IOException

/**
 * A [BundleRoot] over an app's `assets/` directory.
 *
 * `AssetManager` is the one Android-specific answer to "where do a host's bundled files
 * live", and it is three lines because that is all it should be: the selection rule, the
 * kind check and the fallback all live in [BundledResources], which runs the same on both
 * hosts. A missing asset is an [IOException] from the platform and a `null` here.
 */
public class AssetsBundleRoot(private val assets: AssetManager) : BundleRoot {

    override fun bytes(path: String): ByteArray? =
        try {
            assets.open(path).use { it.readBytes() }
        } catch (missing: IOException) {
            null
        }
}
