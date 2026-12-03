package dev.rotalex.lutter.editor

import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.index.DocumentIndex
import dev.rotalex.lutter.model.index.NodeOwner
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value

/**
 * The state panel's arithmetic: the rows it draws, the ids it mints, and the page it edits.
 *
 * ### Why this is a file and not four expressions inside the pane
 *
 * The pane can only be tested through a host, and a host test that drove the state panel by
 * clicking would be asserting the same four rules through a 320dp phone with no unit of its
 * own to fail in. Everything here is a pure function of a document and a selection, so
 * `:app:editor`'s `commonTest` can pin it directly — the same split D37 made for geometry.
 *
 * ### The page a declaration belongs to
 *
 * §12.1 puts state at three scopes, and this panel edits the page's. Which page is not a
 * separate selection: it is the page that owns the selected node, because that is the page the
 * author is looking at, and asking them to pick it again would let the panel and the canvas
 * disagree about which screen is being edited. With nothing selected the first page is the
 * answer — a document has at least one, and an empty panel would be a state list nobody can
 * reach.
 */
public object StateEditor {

    /**
     * The types a new declaration may have.
     *
     * Not every [TypeRef]: a declaration the panel creates needs an *opening value* that
     * `PropertyText` can spell, and the arms of `Value` are the bound. `Bool`, `Int32`, `Int64`,
     * `Float64`, `Str`, `Color` and `Dp` all have one and all round-trip through
     * `ExprParser`/`ExprPrinter`; `Float32` is left out because its printed form carries an `f`
     * the parser reads back as the same type — legal, but a spelling nobody types — and the
     * composite arms (`ListOf`, `MapOf`, `Object`, `Nullable`) are declarations the DSL spells
     * rather than a picker. A type outside this list is still editable: the panel renders the
     * one the document holds, it just cannot create one.
     */
    public val types: List<TypeRef> = listOf(
        TypeRef.Bool,
        TypeRef.Int32,
        TypeRef.Int64,
        TypeRef.Float64,
        TypeRef.Str,
        TypeRef.Color,
        TypeRef.Dp,
    )

    /** What one declaration looks like as a row. */
    public data class Row(
        /** The declaration itself, which the panel copies a field out of and writes back. */
        public val decl: StateDecl,
        /** The type's document spelling (`serialTag`), which is the word the DSL uses too. */
        public val typeLabel: String,
        /** The opening value as the field shows it; empty when the declaration has none. */
        public val initialText: String,
    )

    /** [states] as rows, in declaration order — the order the generated properties keep. */
    public fun rows(states: List<StateDecl>): List<Row> = states.map { decl ->
        Row(
            decl = decl,
            typeLabel = decl.type.serialTag,
            initialText = decl.initial?.let { text(it) }.orEmpty(),
        )
    }

    /** The literal [value] prints as, through the same printer every property field uses. */
    public fun text(value: Value): String = PropertyText.of(PropertyValue.Const(value))

    /**
     * The page whose state the panel edits, or `null` for a document with no pages at all.
     *
     * The selection's owner wins; the first page is the fallback, and [ownsSelection] is what
     * lets the panel say which of the two it is showing so a declaration is never edited under
     * a heading that names the wrong screen.
     */
    public fun page(document: UiDocument, selected: NodeId?): Page? {
        val resolved: Page? = selected
            ?.let { DocumentIndex(document).ownerOf(it) }
            ?.let { owner ->
                when (owner) {
                    is NodeOwner.Page -> document.pages[owner.id]
                    is NodeOwner.Component -> null
                }
            }
        return resolved ?: document.pages.values.firstOrNull()
    }

    /** Whether [page] is the selection's own page rather than the fallback. */
    public fun ownsSelection(document: UiDocument, selected: NodeId?, page: Page): Boolean =
        selected
            ?.let { DocumentIndex(document).ownerOf(it) }
            ?.let { it is NodeOwner.Page && it.id == page.id }
            ?: false

    /**
     * An id derived from [name] that no declaration in [taken] holds.
     *
     * The prefix is the document's own: `s_count`, matching what the DSL fixtures spell and
     * what `RefTarget.State` addresses. A derived id is not an identity in §6.2's sense — the
     * editor mints it once, the declaration keeps it across a rename — but it has to be unique
     * because a second `PutState` under an id the page holds would replace the wrong
     * declaration rather than add one, so a collision is suffixed rather than trusted.
     */
    public fun freshId(name: String, taken: Collection<StateId>): StateId {
        val stem: String = "s_" + name.filter { it.isLetterOrDigit() || it == '_' }.ifEmpty { "state" }
        var candidate = stem
        var suffix = 2
        while (taken.any { it.value == candidate }) {
            candidate = stem + "_" + suffix
            suffix += 1
        }
        return StateId(candidate)
    }
}

/**
 * What a commit from a declaration's opening-value field means.
 *
 * Three arms, and the third is why this is not a [PropertyEdit]: blank is legal for a state —
 * a declaration with no opening value is a real one — while it is not for a property, whose
 * clear has its own command. And a *computed* opening value is not an opening value at all: it
 * is a `derived` declaration, which is a different field with different semantics, so the
 * panel refuses it here rather than writing something `PropertyValue.Const` cannot hold.
 */
public sealed interface InitialEdit {

    /** A literal to write into `initial`. */
    public data class Literal(public val value: Value) : InitialEdit

    /** The field is blank: the declaration keeps no opening value. */
    public data object Absent : InitialEdit

    /** The text is not a literal, with the reason to show in the field. */
    public data class Unparseable(public val message: String) : InitialEdit
}

/**
 * [text] as an opening value.
 *
 * The literal path is `PropertyText`'s, so the state panel and the inspector accept exactly the
 * same spelling of `true`, `8` and `"Alpha"` — one parser, not two that agree today.
 */
public fun initialEdit(text: String): InitialEdit {
    if (text.isBlank()) return InitialEdit.Absent
    return when (val parsed = PropertyText.apply(text)) {
        is PropertyEdit.Unparseable -> InitialEdit.Unparseable(parsed.message)
        is PropertyEdit.Value -> when (val value = parsed.value) {
            is PropertyValue.Const -> InitialEdit.Literal(value.value)
            is PropertyValue.Computed -> InitialEdit.Unparseable(
                "an opening value is a literal; a computed value is a derived state",
            )
        }
    }
}
