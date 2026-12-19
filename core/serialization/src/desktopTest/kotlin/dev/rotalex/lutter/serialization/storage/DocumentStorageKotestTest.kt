package dev.rotalex.lutter.serialization.storage

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.FileNotFoundException
import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * The storage contract where a filesystem exists, as a Kotest
 * spec mirroring `DocumentStorageTest` assertion for assertion.
 *
 * Third file of the T2 migration inside `:core:serialization`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class DocumentStorageKotestTest :
    FunSpec({

        val payload = byteArrayOf(0, 1, 2, 7, 127, -1)

        test("a store round-trips bytes at distinct locations") {
            runBlocking {
                val storage: DocumentStorage =
                    SpecSpecInMemoryDocumentStorage()
                storage.write("first.lutter", payload)
                storage.write("second.lutter", "text\n".encodeToByteArray())

                payload.contentEquals(storage.read("first.lutter")) shouldBe true
                "text\n".encodeToByteArray().contentEquals(storage.read("second.lutter")) shouldBe true
            }
        }

        test("a store names its missing locations") {
            runBlocking {
                val storage: DocumentStorage =
                    SpecSpecInMemoryDocumentStorage()

                val failure =
                    shouldThrow<IllegalStateException> {
                        runBlocking { storage.read("absent.lutter") }
                    }

                ("absent.lutter" in failure.message.orEmpty()) shouldBe true
            }
        }

        test("the file store round-trips bytes and replaces on rewrite") {
            runBlocking {
                val directory =
                    Files.createTempDirectory("lutter-storage-test")
                try {
                    val storage: DocumentStorage =
                        FileDocumentStorage()
                    val location =
                        directory.resolve("doc.lutter").toString()

                    storage.write(location, payload)
                    payload.contentEquals(storage.read(location)) shouldBe true

                    val replacement =
                        "replacement\n".encodeToByteArray()
                    storage.write(location, replacement)

                    replacement.contentEquals(storage.read(location)) shouldBe true
                } finally {
                    directory.toFile().deleteRecursively()
                }
            }
        }

        test("a write that cannot land its temporary leaves the previous bytes intact") {
            runBlocking {
                val directory =
                    Files.createTempDirectory("lutter-storage-test")
                try {
                    val storage: DocumentStorage =
                        FileDocumentStorage()
                    val location =
                        directory.resolve("doc.lutter").toString()
                    storage.write(location, payload)
                    File("$location.tmp").mkdir()

                    shouldThrow<IOException> {
                        runBlocking { storage.write(location, "replacement bytes".encodeToByteArray()) }
                    }
                    payload.contentEquals(storage.read(location)) shouldBe true
                } finally {
                    directory.toFile().deleteRecursively()
                }
            }
        }

        test("an interrupted write's leftover temporary is overwritten by the next write") {
            runBlocking {
                val directory =
                    Files.createTempDirectory("lutter-storage-test")
                try {
                    val storage: DocumentStorage =
                        FileDocumentStorage()
                    val location =
                        directory.resolve("doc.lutter").toString()
                    val temporary =
                        File("$location.tmp")
                    temporary.writeBytes(byteArrayOf(9, 9, 9))

                    val replacement =
                        "replacement\n".encodeToByteArray()
                    storage.write(location, replacement)

                    replacement.contentEquals(storage.read(location)) shouldBe true
                    temporary.exists() shouldBe false
                } finally {
                    directory.toFile().deleteRecursively()
                }
            }
        }

        test("the file store names its missing locations") {
            runBlocking {
                val directory =
                    Files.createTempDirectory("lutter-storage-test")
                try {
                    val storage: DocumentStorage =
                        FileDocumentStorage()
                    val location =
                        directory.resolve("absent.lutter").toString()

                    val failure =
                        shouldThrow<FileNotFoundException> {
                            runBlocking { storage.read(location) }
                        }

                    (location in failure.message.orEmpty()) shouldBe true
                } finally {
                    directory.toFile().deleteRecursively()
                }
            }
        }
    })

private class SpecSpecInMemoryDocumentStorage : DocumentStorage {
    private val entries = mutableMapOf<String, ByteArray>()

    override suspend fun read(location: String): ByteArray =
        entries[location] ?: throw IllegalStateException("no document at '$location'")

    override suspend fun write(
        location: String,
        bytes: ByteArray,
    ) {
        entries[location] = bytes.copyOf()
    }
}
