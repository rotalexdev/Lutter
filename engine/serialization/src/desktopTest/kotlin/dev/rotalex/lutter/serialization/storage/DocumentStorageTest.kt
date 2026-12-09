package dev.rotalex.lutter.serialization.storage

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import kotlinx.io.Buffer
import kotlinx.io.FileSystem
import kotlinx.io.Sink
import kotlinx.io.Timeout
import kotlinx.io.files.FileNotFoundException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * The storage contract where a filesystem exists.
 *
 * `desktopTest`, not `commonTest`: the wasmJs canary also compiles `commonTest`, and
 * `SystemFileSystem` throws in a browser. The fake covers the contract; the file store
 * covers the `nonWebMain` implementation against a real directory.
 */
class DocumentStorageTest {

    private val payload = byteArrayOf(0, 1, 2, 7, 127, -1)

    @Test
    fun `a store round-trips bytes at distinct locations`() = runBlocking {
        val storage: DocumentStorage = InMemoryDocumentStorage()
        storage.write("first.forge", payload)
        storage.write("second.forge", "text\n".encodeToByteArray())

        assertContentEquals(payload, storage.read("first.forge"))
        assertContentEquals("text\n".encodeToByteArray(), storage.read("second.forge"))
    }

    @Test
    fun `a store names its missing locations`() = runBlocking {
        val storage: DocumentStorage = InMemoryDocumentStorage()
        val failure = assertFailsWith<IllegalStateException> { storage.read("absent.forge") }

        assertTrue(failure.message?.contains("absent.forge") == true, "missing location names itself")
    }

    @Test
    fun `the file store round-trips bytes and replaces on rewrite`() = runBlocking {
        val directory = Files.createTempDirectory("lutter-storage-test")
        try {
            val storage: DocumentStorage = FileDocumentStorage()
            val location = directory.resolve("doc.forge").toString()

            storage.write(location, payload)
            assertContentEquals(payload, storage.read(location))

            val replacement = "replacement\n".encodeToByteArray()
            storage.write(location, replacement)
            assertContentEquals(replacement, storage.read(location))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    /**
     * A kill mid-write loses nothing committed: the bytes land in a `.tmp` sibling and
     * move over the target, so a sink that dies after a few bytes leaves the previous
     * document byte-for-byte intact, and the next healthy write overwrites the corpse.
     */
    @Test
    fun `a write killed mid-flight leaves the previous bytes intact`() = runBlocking {
        val directory = Files.createTempDirectory("lutter-storage-test")
        try {
            val location = directory.resolve("doc.forge").toString()
            val storage: DocumentStorage = FileDocumentStorage()
            storage.write(location, payload)

            val killer = FileDocumentStorage(PartialSinkFileSystem(SystemFileSystem, budget = 2L))
            assertFailsWith<java.io.IOException> {
                killer.write(location, "replacement bytes that never fully land".encodeToByteArray())
            }
            assertContentEquals(payload, storage.read(location))

            val replacement = "replacement
".encodeToByteArray()
            storage.write(location, replacement)
            assertContentEquals(replacement, storage.read(location))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun `the file store names its missing locations`() = runBlocking {
        val directory = Files.createTempDirectory("lutter-storage-test")
        try {
            val storage: DocumentStorage = FileDocumentStorage()
            val location = directory.resolve("absent.forge").toString()
            val failure = assertFailsWith<FileNotFoundException> { storage.read(location) }

            assertTrue(failure.message?.contains(location) == true, "missing location names itself")
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}

// The contract without a filesystem: entries keyed by location, misses named like the file store.
private class InMemoryDocumentStorage : DocumentStorage {
    private val entries = mutableMapOf<String, ByteArray>()

    override suspend fun read(location: String): ByteArray =
        entries[location] ?: throw IllegalStateException("no document at '$location'")

    override suspend fun write(location: String, bytes: ByteArray) {
        entries[location] = bytes.copyOf()
    }
}


/**
 * A filesystem whose sinks die after [budget] bytes passed through, once per sink: the
 * process-killed-mid-write shape, deterministic. Everything else delegates untouched, so
 * the temp-then-move sequence runs for real and only the byte flow is interrupted.
 */
private class PartialSinkFileSystem(
    private val delegate: FileSystem,
    private val budget: Long,
) : FileSystem by delegate {

    override fun sink(path: Path, append: Boolean): Sink =
        PartialSink(delegate.sink(path, append), budget)
}

private class PartialSink(
    private val real: Sink,
    private val budget: Long,
) : Sink {

    private var written: Long = 0L

    override val timeout: Timeout get() = real.timeout

    override fun write(source: Buffer, byteCount: Long) {
        val allowed: Long = minOf(byteCount, maxOf(0L, budget - written))
        if (allowed > 0L) {
            val chunk = Buffer()
            chunk.write(source, allowed)
            real.write(chunk, allowed)
            written += allowed
        }
        if (byteCount > allowed) throw java.io.IOException("simulated kill mid-write")
    }

    override fun flush(): Unit = real.flush()

    override fun close(): Unit = real.close()
}
