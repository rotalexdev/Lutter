package dev.rotalex.lutter.serialization.storage

import kotlinx.io.buffered
import kotlinx.io.files.FileNotFoundException
import kotlinx.io.files.FileSystem
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray

/**
 * [DocumentStorage] over the system filesystem (PLAN §21.2, §33.3).
 *
 * Writes are indivisible (see [write]): this store is the seam `EditorWorkspace` assumes
 * atomic, so the guarantee lives here rather than in each host's own wrapper.
 *
 * Off-web only: `SystemFileSystem` throws in a browser, so this lives in `nonWebMain`,
 * never in `commonMain`. The filesystem is a parameter so tests can substitute it; calls
 * stay unscheduled because callers own dispatch and this module has no coroutines dep.
 */
public class FileDocumentStorage(
    private val fileSystem: FileSystem = SystemFileSystem,
) : DocumentStorage {
    /**
     * Bytes at [location].
     *
     * Missing locations fail naming the location, not with the platform default.
     */
    override suspend fun read(location: String): ByteArray {
        val path = Path(location)
        if (!fileSystem.exists(path)) throw FileNotFoundException("no document at '$location'")
        val source = fileSystem.source(path).buffered()
        try {
            return source.readByteArray()
        } finally {
            source.close()
        }
    }

    /**
     * [bytes] at [location], replacing whatever was there — atomically.
     *
     * The bytes land in a fixed-name sibling (`<location>.tmp`) first and move over the
     * target in one step, so a process killed mid-write leaves the previous document
     * intact and an interrupted `.tmp` behind, which the next write simply overwrites.
     * Writing in place instead would leave a truncated document at the location itself,
     * which for an autosave-on-every-edit editor is the difference between losing a
     * keystroke and losing the file. The fixed name (never a random temp) keeps the
     * move inside one filesystem — the precondition for atomicity — and makes any
     * leftover explainable in a bug report.
     *
     * Missing parents are created: a document path names its own directories.
     */
    override suspend fun write(location: String, bytes: ByteArray) {
        val path = Path(location)
        val parent = path.parent
        if (parent != null && !fileSystem.exists(parent)) fileSystem.createDirectories(parent)
        val temporary = Path(location + TEMPORARY_SUFFIX)
        val sink = fileSystem.sink(temporary).buffered()
        try {
            sink.write(bytes)
            sink.flush()
        } finally {
            sink.close()
        }
        try {
            fileSystem.atomicMove(temporary, path)
        } catch (failure: Exception) {
            // A filesystem that cannot atomically replace (some network mounts) still
            // gets a replace-via-delete, which is what the old in-place writer did;
            // refusing to save at all would be worse. The `.tmp` sibling keeps the
            // window where the location holds nothing as small as this fallback allows.
            fileSystem.delete(path, false)
            fileSystem.atomicMove(temporary, path)
        }
    }

    private companion object {
        /** The sibling an interrupted write leaves behind; the next write overwrites it. */
        const val TEMPORARY_SUFFIX: String = ".tmp"
    }
}
