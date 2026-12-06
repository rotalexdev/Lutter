package dev.rotalex.lutter.builtins.compose

import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * A [BundleRoot] over a directory of the host's choosing.
 *
 * The guard is the point of this class. A document names its own paths, and a document is
 * untrusted input the moment a user opens someone else's file, so `../../etc/passwd` must
 * resolve to nothing rather than to a read.
 *
 * Both sides are resolved with `toRealPath()` first, which is what makes the check hold on
 * every target rather than only on Unix: it normalises `..` and redundant separators, and it
 * follows symlinks and Windows reparse points, which `File.canonicalFile` does not do on
 * Windows. The resolved file must then be a regular file inside the resolved root. An absolute
 * path resolves to itself, so it fails the containment check instead of being re-rooted; a
 * missing file, a directory, a dangling link or a path the platform cannot resolve answers
 * `null`, because a check that cannot run is not a check that passed.
 */
public class DirectoryBundleRoot(private val directory: File) : BundleRoot {

    override fun bytes(path: String): ByteArray? {
        val base: Path = runCatching { directory.toPath().toRealPath() }.getOrNull() ?: return null
        val real: Path = runCatching { base.resolve(path).toRealPath() }.getOrNull() ?: return null
        if (!real.startsWith(base)) return null
        return runCatching { if (Files.isRegularFile(real)) Files.readAllBytes(real) else null }.getOrNull()
    }
}

/**
 * A [BundleRoot] over the classpath, for a desktop app that ships its files inside the jar.
 *
 * [loader] is explicit because "the classpath" is not one thing: a test asks the loader that
 * compiled it, and a plugin host asks its own.
 */
public class ClasspathBundleRoot(private val loader: ClassLoader) : BundleRoot {

    override fun bytes(path: String): ByteArray? =
        runCatching { loader.getResourceAsStream(path)?.use { it.readBytes() } }.getOrNull()
}
