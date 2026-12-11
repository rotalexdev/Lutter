package dev.rotalex.lutter.codegen

import dev.rotalex.lutter.model.diagnostic.Diagnostic

/** One emitted file: its path under the generated root, and its full text or raw bytes. */
public data class GeneratedFile(
    /** Path under the generated root. */
    public val path: String,
    /** The file's text; empty when [bytes] carries raw content instead. */
    public val content: String,
    /** Raw bytes for non-text files; null for text. */
    public val bytes: ByteArray? = null,
) {
    public constructor(path: String, bytes: ByteArray) : this(path, "", bytes)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GeneratedFile) return false
        if (path != other.path || content != other.content) return false
        return when {
            bytes == null && other.bytes == null -> true
            bytes != null && other.bytes != null -> bytes.contentEquals(other.bytes)
            else -> false
        }
    }

    override fun hashCode(): Int {
        var result: Int = path.hashCode()
        result = 31 * result + content.hashCode()
        result = 31 * result + (bytes?.contentHashCode() ?: 0)
        return result
    }
}

/**
 * The emission result: files sorted by path, so two runs over one document agree byte
 * for byte and reviews diff cleanly.
 */
public class GeneratedFiles(files: List<GeneratedFile>) {
    /** Every file, ordered by path. The constructor sorts; callers pass document order. */
    public val files: List<GeneratedFile> = files.sortedBy { it.path }

    override fun equals(other: Any?): Boolean =
        other is GeneratedFiles && other.files == files

    override fun hashCode(): Int = files.hashCode()

    override fun toString(): String = "GeneratedFiles(" + files.map { it.path }.toString() + ")"
}

/**
 * What generation produced: files when clean, diagnostics always.
 *
 * Empty files with errors is the refusal: the generator never emits half a screen.
 */
public data class CodegenResult(
    /** The emitted files; empty when [diagnostics] carries an error. */
    public val files: GeneratedFiles,
    /** Every finding; non-empty without files is the refusal. */
    public val diagnostics: List<Diagnostic>,
)

/** An internal invariant breach: a bug, never a document fault. Domain errors stay values. */
public class CodegenBug(message: String) : IllegalStateException(message)
