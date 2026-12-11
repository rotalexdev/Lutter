package dev.rotalex.lutter.analysis.resolved

import dev.rotalex.lutter.model.doc.BreakpointSet
import dev.rotalex.lutter.model.doc.DataModelDecl
import dev.rotalex.lutter.model.doc.EnumTypeDecl
import dev.rotalex.lutter.model.doc.HostFunctionDecl
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.DataModelId
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.schema.component.ComponentSpec

/**
 * One page with its tree built: the unit runtime screens and codegen files consume.
 *
 * [state] is §12.1's page scope. It is a parameter with a default rather than a required one
 * because the three lists a declaration can live in were added to a type every backend already
 * read, and a caller with no state to describe should not have to say so twice.
 */
public data class ResolvedPage(
    /** The page id, stable across a rename. */
    public val id: PageId,
    /** The Kotlin identifier the screen is emitted under. */
    public val name: String,
    /** The navigation route naming this page. */
    public val route: String,
    /** The lowered root node of this page's tree. */
    public val root: ResolvedNode,
    /** This page's resolved state declarations. */
    public val state: List<ResolvedState> = emptyList(),
)

/**
 * The derived typed form both backends read. Ephemeral — never serialized, never stored.
 *
 * [nodes] indexes every tree node by id for callers that address nodes rather than walk.
 * [appState] and [componentState] are §12.1's other two scopes, attached beside the page one
 * rather than gathered into one map because each is reached through a different owner.
 *
 * [hostFunctions] is §11.6's declarations, carried rather than re-read from the document: §4.5's
 * single lowering pipeline leaves codegen no route to `UiDocument`, and a generated `AppHost` is
 * a member per declaration while `host.call` must know whether each one suspends. A default keeps
 * every existing construction of this type compiling.
 *
 * [componentSpecs] is the same argument one step further on. [components] holds a declaration's
 * **body** — a node, which says what it draws and nothing about how it is called — and the spec
 * `SchemaOverlay` synthesized for it is what says which params and slots it has. Codegen needs
 * both: the body to emit the function, the signature to call it. Synthesizing the spec a second
 * time inside the generator would be a second answer to a question the analyzer already settled,
 * and a generator whose call disagreed with the pass that validated the instance would emit a
 * function the document was never checked against. A default for the same reason as above.
 */
public data class ResolvedDocument(
    /** Every page, lowered, by id. */
    public val pages: Map<PageId, ResolvedPage>,
    /** Every document-defined component body, lowered, by declaration id. */
    public val components: Map<ComponentDeclId, ResolvedNode>,
    /** Every tree node by id, for callers that address nodes rather than walk. */
    public val nodes: Map<NodeId, ResolvedNode>,
    /** The selected theme, fully resolved. */
    public val theme: ResolvedTheme,
    /** App-scoped state, resolved. */
    public val appState: List<ResolvedState> = emptyList(),
    /** Per-component-instance state scopes, by declaration id. */
    public val componentState: Map<ComponentDeclId, List<ResolvedState>> = emptyMap(),
    /** The document's host-function declarations, carried for codegen. */
    public val hostFunctions: List<HostFunctionDecl> = emptyList(),
    /** The synthesized specs of document components, by declaration id. */
    public val componentSpecs: Map<ComponentDeclId, ComponentSpec> = emptyMap(),
    /** The document's resource declarations, carried for codegen. */
    public val resources: Map<ResourceId, ResourceDecl> = emptyMap(),

    /**
     * §5.4's document-declared object types, carried rather than re-read: §16.6 emits each one as
     * a data class in `model/Models.kt`, and §4.5's single lowering pipeline leaves codegen no
     * route to the [dev.rotalex.lutter.model.doc.UiDocument] that declares them. Carriage is what
     * makes D27's reserved-name check possible at all — a name nobody can see is a name nobody
     * can refuse.
     *
     * A default for the same reason as [hostFunctions]: every construction of this type that
     * predates models keeps compiling, and a document that declares none says nothing.
     */
    public val dataModels: Map<DataModelId, DataModelDecl> = emptyMap(),

    /**
     * §5.4's document-declared enums, in the same `TypeId` value space as a model's id. They share
     * `model/Models.kt` with [dataModels], so they are carried beside them and checked by the same
     * pass.
     */
    public val enums: Map<TypeId, EnumTypeDecl> = emptyMap(),

    /**
     * The document's breakpoint rows, carried like [resources]: selection happens at
     * render and generation time, so lowering only passes the set through.
     */
    public val breakpoints: BreakpointSet? = null,

    /**
     * The schema context this lowering ran against, §29.1:2048's third cache component.
     * [SchemaRevision.NONE] — the default, for hand-built documents — means the context is
     * unknown, and the carry rule answers that the same way it answers any revision it does
     * not recognize: recompute rather than trust.
     */
    public val schemaRevision: SchemaRevision = SchemaRevision.NONE,
)
