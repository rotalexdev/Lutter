package dev.rotalex.lutter.builtins.compose

import java.io.File
import java.nio.file.Files

/**
 * A [BundleRoot] over a directory of the host's choosing.
 *
 * The guard is the point of this class. A document names its own paths, and a document is
 * untrusted input the moment a user opens someone else's file, so `../../etc/passwd` must
 * resolve to nothing rather than to a read. Both sides are canonicalised first — which
 * resolves `..` and every symlink on the way — and the file must then be a regular file
 * inside the root. A root that cannot be canonicalised answers nothing, because a check
 * that cannot run is not a check that passed.
 */
public class DirectoryBundleRoot(private val directory: File) : BundleRoot {

    override fun bytes(path: String): ByteArray? {
        val base = runCatching { directory.canonicalFile.toPath() }.getOrNull() ?: return null
        val file = runCatching { File(directory, path).canonicalFile.toPath() }.getOrNull() ?: return null
        if (!file.startsWith(base)) return null
        return runCatching { if (Files.isRegularFile(file)) Files.readAllBytes(file) else null }.getOrNull()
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
