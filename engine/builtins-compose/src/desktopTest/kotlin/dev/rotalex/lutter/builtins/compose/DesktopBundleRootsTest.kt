package dev.rotalex.lutter.builtins.compose

import java.nio.file.Files
import java.nio.file.Path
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
 * The layout is deliberate. `secret.txt` **exists** beside the root, so a provider that asked
 * only "does it exist" would read it and every refusal below would fail. That is the property
 * each case pins, not the `null` by itself: the bytes are readable from the process, and the
 * root still answers nothing.
 */
class DesktopBundleRootsTest {

    private val temp = createTempDirectory("lutter-bundle")

    private val root = temp.resolve("bundle").also { it.createDirectories() }

    private val secret = temp.resolve("secret.txt").also { it.writeText("secret") }

    @AfterTest
    fun cleanUp() {
        temp.toFile().deleteRecursively()
    }

    @Test
    fun `a file inside the root answers its bytes`() {
        root.resolve("document.txt").writeText("Hello")
        assertContentEquals("Hello".encodeToByteArray(), DirectoryBundleRoot(root.toFile()).bytes("document.txt"))
    }

    @Test
    fun `a nested path inside the root answers its bytes`() {
        root.resolve("legal").createDirectories()
        root.resolve("legal/LICENSE").writeText("MIT")
        assertContentEquals("MIT".encodeToByteArray(), DirectoryBundleRoot(root.toFile()).bytes("legal/LICENSE"))
    }

    @Test
    fun `a parent traversal is refused even though the file exists`() {
        assertContentEquals("secret".encodeToByteArray(), secret.toFile().readBytes())
        assertNull(DirectoryBundleRoot(root.toFile()).bytes("../secret.txt"))
    }

    @Test
    fun `an absolute path is refused even though the file exists`() {
        assertNull(DirectoryBundleRoot(root.toFile()).bytes(secret.toAbsolutePath().toString()))
    }

    @Test
    fun `a sibling whose name extends the root name is refused`() {
        val sibling = temp.resolve("bundle-evil").also { it.createDirectories() }
        sibling.resolve("s.txt").writeText("s")
        assertNull(DirectoryBundleRoot(root.toFile()).bytes("../bundle-evil/s.txt"))
    }

    @Test
    fun `redundant separators and nested parents are refused`() {
        root.resolve("legal").createDirectories()
        assertNull(DirectoryBundleRoot(root.toFile()).bytes("legal//../../secret.txt"))
    }

    @Test
    fun `a symlink inside the root that points outside is refused`() {
        val outside = temp.resolve("outside").also { it.createDirectories() }
        outside.resolve("s.txt").writeText("s")
        if (!link(root.resolve("escape"), outside)) return
        assertNull(DirectoryBundleRoot(root.toFile()).bytes("escape/s.txt"))
    }

    @Test
    fun `a dangling symlink is not a read`() {
        if (!link(root.resolve("dangling"), root.resolve("missing-target"))) return
        assertNull(DirectoryBundleRoot(root.toFile()).bytes("dangling"))
    }

    @Test
    fun `a symlinked root answers inside its target and refuses an escape`() {
        val linked = temp.resolve("link")
        if (!link(linked, root)) return
        root.resolve("inside.txt").writeText("in")
        val fromLink = DirectoryBundleRoot(linked.toFile())
        assertContentEquals("in".encodeToByteArray(), fromLink.bytes("inside.txt"))
        assertNull(fromLink.bytes("../secret.txt"))
    }

    @Test
    fun `an empty path is the directory, not a file`() {
        assertNull(DirectoryBundleRoot(root.toFile()).bytes(""))
    }

    @Test
    fun `an absent file is a miss`() {
        assertNull(DirectoryBundleRoot(root.toFile()).bytes("absent.txt"))
    }

    @Test
    fun `a missing root answers nothing`() {
        val absent = createTempDirectory("lutter-bundle-gone").toFile().also { it.deleteRecursively() }
        assertNull(DirectoryBundleRoot(absent).bytes("document.txt"))
    }

    @Test
    fun `the classpath root reads a resource and misses an absent one`() {
        val fromClasspath = ClasspathBundleRoot(DesktopBundleRootsTest::class.java.classLoader)
        assertContentEquals("classpath".encodeToByteArray(), fromClasspath.bytes("bundle/hello.txt"))
        assertNull(fromClasspath.bytes("bundle/absent.txt"))
    }

    /**
     * Creates a symbolic link, or reports that this platform will not.
     *
     * Windows refuses the call without Developer Mode or elevation, and a test that failed for
     * a privilege is a test that says nothing about the guard. Linux is where the case runs.
     */
    private fun link(link: Path, target: Path): Boolean =
        runCatching { Files.createSymbolicLink(link, target) }.isSuccess
}
