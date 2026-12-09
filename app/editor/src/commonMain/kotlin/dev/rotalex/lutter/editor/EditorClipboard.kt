package dev.rotalex.lutter.editor

import dev.rotalex.lutter.editing.template.NodeTemplate
import dev.rotalex.lutter.model.doc.Node
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The clipboard the editor writes subtrees to: text in, text out, nothing more.
 *
 * ### Why text, and why an interface in the model layer
 *
 * The platform clipboard (Phase 27, S1) is the transport, never the format: a subtree crosses
 * between two editor windows — or two editor *instances*, which is most of the point — as one
 * marked text payload carrying the [NodeTemplate] rows as JSON. Modelling the clipboard as
 * string reads and writes keeps the session's copy/cut/paste provable in a plain unit test
 * against [MemoryEditorClipboard], with the one platform-backed implementation living in the
 * UI layer next to the `LocalClipboardManager` it wraps. No `expect`/`actual` seam is opened for
 * this: §21.3 admits new ones only by ADR, and Compose already ships a common clipboard API on
 * every target this module builds for.
 *
 * [readText] answers `null` for an empty clipboard. The payload's own marker is the paste
 * path's whole validation story: text without it was not written by an editor and pastes as a
 * refusal, never as a guess.
 */
public interface EditorClipboard {

    /** Replaces the clipboard's content with [text]. */
    public fun writeText(text: String): Unit

    /** The clipboard's current text, or null when it holds nothing readable as text. */
    public fun readText(): String?
}

/**
 * The clipboard as a variable: what tests drive, and the fallback a shell without a platform
 * clipboard composes with. One instance shared across sessions is exactly the two-windows case
 * the platform clipboard exists for, at test scale.
 */
public class MemoryEditorClipboard : EditorClipboard {

    private var text: String? = null

    override fun writeText(text: String): Unit {
        this.text = text
    }

    override fun readText(): String? = text
}

/**
 * A captured subtree as clipboard text, and back.
 *
 * The JSON is the rows' own serialization — the same `@Serializable` spelling the document
 * format uses — under a versioned prefix line. The prefix is the whole foreign-content guard:
 * a paste reads it, finds a complete payload under it, and treats anything else (a copied URL,
 * a paragraph from another app) as *not a template*, which [EditorSession.paste] answers as a
 * refusal naming the reason. A payload under the prefix whose rows do not close over
 * themselves (a slot naming a row the payload does not carry) is likewise refused at decode:
 * [dev.rotalex.lutter.editing.template.IdRemapper.remap] deliberately leaves dangling
 * references dangling for same-document copies, and a clipboard payload has no document behind
 * it to be dangling *into*.
 */
public object EditorClipboardPayload {

    /** The marker line every payload opens with. Bump the number on a format change. */
    public const val PREFIX: String = "lutter-node-template-v1\n"

    private val json: Json = Json { ignoreUnknownKeys = true }

    // A wrapper record rather than a bare list serializer: the payload is one object with
    // one field, so the format reads as such and gains a place for future fields without a
    // shape change. (The public list serializer is not on this module's classpath in the
    // serialization version pinned here.)
    @Serializable
    private data class Payload(val nodes: List<Node>)

    /** [template] as clipboard text. An empty template encodes to an empty list. */
    public fun encode(template: NodeTemplate): String =
        PREFIX + json.encodeToString(Payload.serializer(), Payload(template.nodes))

    /**
     * The template [text] carries, or null when it carries none: wrong marker, undecodable
     * rows, an empty list, or rows whose slots name nodes outside the payload.
     */
    public fun decode(text: String?): NodeTemplate? {
        if (text == null || !text.startsWith(PREFIX)) return null
        val nodes: List<Node> = runCatching {
            json.decodeFromString(Payload.serializer(), text.removePrefix(PREFIX)).nodes
        }.getOrNull() ?: return null
        if (nodes.isEmpty()) return null
        val ids: Set<dev.rotalex.lutter.model.ids.NodeId> = nodes.map { it.id }.toSet()
        val closed: Boolean = nodes.all { node ->
            node.slots.values.all { children -> children.all { it in ids } }
        }
        return if (closed) NodeTemplate(nodes) else null
    }
}
