package dev.rotalex.lutter.mcp

import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.IdGenerator
import dev.rotalex.lutter.model.ids.SequentialIdGenerator
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import dev.rotalex.lutter.serialization.storage.FileDocumentStorage
import java.io.File

/**
 * The one document this server process has open, and where it lives.
 *
 * An MCP server instance is a session: it opens one document (the `open` tool replaces
 * whatever was open) and every other tool acts on that document or refuses for want of
 * one. Keeping the state behind this small holder — rather than inside tool lambdas — is
 * what lets the same server factory serve a stdio process and an HTTP session, and what
 * lets a scripted test drive the tools over a real transport instead of around them.
 *
 * Writes go through [FileDocumentStorage], so an applied patch lands with the same
 * atomic temp-then-move the editor's autosave uses: a killed server cannot leave the
 * user's file half-written.
 */
internal class McpState(
    /** Where fresh ids for planned inserts come from, in the session's own sequence. */
    val ids: IdGenerator = SequentialIdGenerator(),
) {

    private val storage = FileDocumentStorage()

    /** The open document, or null before the first `open`. */
    var document: UiDocument? = null
        private set

    /** Where [document] lives; null exactly when [document] is. */
    var location: String? = null
        private set

    /** Decodes the document at [path] (migrations included, as everywhere) and opens it. */
    suspend fun open(path: String): UiDocument {
        val decoded: UiDocument = JsonDocumentCodec.decode(File(path).readBytes()).document
        document = decoded
        location = path
        return decoded
    }

    /** Decodes the document at [path] without opening it — `validate`/`generate` on a path. */
    suspend fun load(path: String): UiDocument =
        JsonDocumentCodec.decode(File(path).readBytes()).document

    /** The open document, or an error the calling tool turns into a refusal. */
    fun current(): UiDocument =
        document ?: error("no document is open; call open first")

    /**
     * Writes [next] to the open location and makes it current.
     *
     * Only called after analysis of [next] came back clean (the apply tool's gate), so
     * this never has to refuse a write of its own: the file and the session move together.
     */
    suspend fun replace(next: UiDocument) {
        val target: String = location ?: error("no document is open; call open first")
        storage.write(target, JsonDocumentCodec.encode(next))
        document = next
    }
}
