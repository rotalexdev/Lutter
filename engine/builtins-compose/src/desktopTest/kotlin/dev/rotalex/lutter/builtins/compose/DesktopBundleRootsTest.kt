package dev.rotalex.lutter.builtins.compose

import java.nio.file.Files
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNull

/**
 * The two desktop roots, and the one thing about them that is not a one-liner: a document
 * writes its own paths, so [DirectoryBundleRoot] must refuse every path that leaves the root.
 *
 * A temporary directory per test, because a traversal test that reuses a fixture directory
 * eventually passes for the wrong reason.
 */
class DesktopBundleRootsTest {

    private val root = createTempDirectory("lutter-bundle").also { it.createDirectories() }

    private val secret = root.resolveSibling("lutter-bundle-secret.txt").also { it.writeText("secret") }

    @AfterTest
    fun cleanUp() {
        root.toFile().deleteRecursively()
        secret.toFile().delete()
    }

    @Test
    fun `a file inside the root answers its bytes`() {
        val document = root.resolve("document.txt")
        document.writeText("Hello")
        assertContentEquals("Hello".encodeToByteArray(), DirectoryBundleRoot(root.toFile()).bytes("document.txt"))
    }

    @Test
    fun `a nested path inside the root answers its bytes`() {
        root.resolve("legal").createDirectories()
        root.resolve("legal/LICENSE").writeText("MIT")
        assertContentEquals("MIT".encodeToByteArray(), DirectoryBundleRoot(root.toFile()).bytes("legal/LICENSE"))
    }

    @Test
    fun `a parent traversal is refused even when the file exists`() {
        // The bytes are readable from the process, so a root that only asked "does it exist"
        // would answer them.
        assertContentEquals("secret".encodeToByteArray(), secret.toFile().readBytes())
        assertNull(DirectoryBundleRoot(root.toFile()).bytes("../${secret.fileName}"))
    }

    @Test
    fun `an absolute path is refused`() {
        assertNull(DirectoryBundleRoot(root.toFile()).bytes(secret.toAbsolutePath().toString()))
    }

    @Test
    fun `an absent file is a miss`() {
        assertNull(DirectoryBundleRoot(root.toFile()).bytes("absent.txt"))
    }

    @Test
    fun `the directory itself is not a file`() {
        assertNull(DirectoryBundleRoot(root.toFile()).bytes(""))
    }

    @Test
    fun `a missing root answers nothing`() {
        val absent = Files.createTempDirectory("lutter-bundle-gone").toFile().also { it.deleteRecursively() }
        assertNull(DirectoryBundleRoot(absent).bytes("document.txt"))
    }

    @Test
    fun `the classpath root reads a resource and misses an absent one`() {
        val root = ClasspathBundleRoot(DesktopBundleRootsTest::class.java.classLoader)
        assertContentEquals("classpath".encodeToByteArray(), root.bytes("bundle/hello.txt"))
        assertNull(root.bytes("bundle/absent.txt"))
    }
}
