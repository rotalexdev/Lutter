package dev.rotalex.lutter.codegen

import dev.rotalex.lutter.analysis.diagnostic.DiagnosticCodes
import dev.rotalex.lutter.analysis.resolved.PropOrigin
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.analysis.resolved.ResolvedModifier
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.analysis.resolved.ResolvedPage
import dev.rotalex.lutter.analysis.resolved.ResolvedProp
import dev.rotalex.lutter.analysis.resolved.ResolvedState
import dev.rotalex.lutter.analysis.resolved.ResolvedToken
import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.diagnostic.Diagnostic
import dev.rotalex.lutter.model.diagnostic.DiagnosticCode
import dev.rotalex.lutter.model.diagnostic.DiagnosticLocation
import dev.rotalex.lutter.model.diagnostic.Severity
import dev.rotalex.lutter.model.doc.BreakpointSet
import dev.rotalex.lutter.model.doc.DataModelDecl
import dev.rotalex.lutter.model.doc.EnumTypeDecl
import dev.rotalex.lutter.model.doc.ExternalStateDecl
import dev.rotalex.lutter.model.doc.HostFunctionDecl
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ThemeDecl
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.expr.TypedExpr
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.A11yPropertyKeys
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.type.TokenKind
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.SchemaView
import dev.rotalex.lutter.schema.component.CodegenBinding
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.EmitterId
import dev.rotalex.lutter.schema.component.EmitCase
import dev.rotalex.lutter.schema.component.EventBinding
import dev.rotalex.lutter.schema.component.KotlinSymbol
import dev.rotalex.lutter.schema.component.IterationSpec
import dev.rotalex.lutter.schema.component.LambdaTarget
import dev.rotalex.lutter.schema.component.ParamBinding
import dev.rotalex.lutter.schema.component.Positional
import dev.rotalex.lutter.schema.component.PropertySpec
import dev.rotalex.lutter.schema.component.ScopeId
import dev.rotalex.lutter.schema.component.SlotBinding
import dev.rotalex.lutter.schema.component.ValueEmit
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.overlay.documentDeclIdOf
import dev.rotalex.lutter.schema.types.EnumEntrySpec
import dev.rotalex.lutter.schema.types.EnumTypeSpec

/** Plugin-owned emission, consulted only for `Custom` bindings. */
public fun interface CustomEmitter {
    public fun emit(node: ResolvedNode): KtExpr
}

/** Override table for `Custom` bindings; empty means none are provided. */
public class CodegenExtensions(public val emitters: Map<EmitterId, CustomEmitter>) {
    public companion object {
        /** No overrides: every `Custom` binding fails as `codegen.no_binding`. */
        public val None: CodegenExtensions = CodegenExtensions(emptyMap())
    }
}

/**
 * Resolved documents to Kotlin, driven by `CodegenBinding` data, never per-type code.
 *
 * Refuses error-carrying input and unemittable documents with diagnostics, not exceptions;
 * a thrown [CodegenBug] always means the generator or a spec is wrong, never the document.
 *
 * The function registry is [FunctionSpec] rather than a type parameter: `schema.functions` is
 * how an expression call resolves, so a generator bound to anything else could not emit one.
 */
private const val ESCAPED_OPEN: String = "\uE050"
private const val ESCAPED_CLOSE: String = "\uE051"

public class KotlinGenerator<A : Any, T : Any>(
    private val schema: SchemaView<ComponentSpec, ModifierSpec, A, FunctionSpec, T>,
    private val options: CodegenOptions,
    private val extensions: CodegenExtensions = CodegenExtensions.None,
) {
    private val composable: KotlinSymbol = KotlinSymbol("androidx.compose.runtime", "Composable")
    private val modifierType: KotlinSymbol = KotlinSymbol("androidx.compose.ui", "Modifier")
    private val printer: KtPrinter = KtPrinter(ImportPolicy(), options.formatting)
    // Per-run scratch, cleared on entry: the recursion below shares one collector.
    private val diagnostics: MutableList<Diagnostic> = mutableListOf()
    // §12.2's seam: one emitter per document, built on entry and rebuilt per run so a second
    // `generate` over another document cannot read the first one's declarations.
    private var state: StateEmitter? = null
    // The screen-site [StateRead], built per run beside [state]. A state class member builds its
    // own reader over its siblings, because `state.count` inside one compiles and reads nothing.
    private var expressions: ExprEmitter? = null
    // Per-run beside the two above. Reads the generator's own diagnostics list, so a refused step
    // is the finding and not a second one beside it.
    private var actions: ActionEmitter? = null
    // The document's selected theme, per run beside the three above. Carried rather than reached
    // for from a [ResolvedToken], because provenance says *whose* a token is and not what it is
    // worth: a document-owned token is a name until someone reads the value out of the theme that
    // declared it, and this is the only thing in the generator holding one. One generator serves
    // many documents, so a theme left over from the previous run would be another document's
    // brand map.
    private var theme: ThemeDecl? = null
    // §8.4's specs, carried on the resolved document rather than read from this generator's own
    // schema: a `doc.*` type is per-document by construction, so the static registry never holds
    // one. Set per run beside the three above, for the same reason — one generator serves many
    // documents and a component of the previous one is not a component of this one.
    private var componentSpecs: Map<ComponentDeclId, ComponentSpec> = emptyMap()
    // What each emitted component function asks of its caller, filled in as the component files
    // are written and read at every instantiation site. A call has to know the callee's signature
    // before it is written, which is why `generate` orders component files ahead of their callers.
    private val componentReceivers: MutableMap<ComponentDeclId, List<ActionReceiver>> = mutableMapOf()
    // The document's resource declarations, per run beside the others above: a resource reference
    // resolves to the declaration its id names, and one generator serves many documents, so a
    // leftover map would emit the previous document's names.
    private var resources: Map<ResourceId, ResourceDecl> = emptyMap()
    // The document's breakpoint rows, per run beside [resources]: selection and overrides
    // are spelled from the set, and a leftover would branch the next document's screens.
    private var breakpoints: BreakpointSet? = null

    private val rememberSymbol: KotlinSymbol = KotlinSymbol("androidx.compose.runtime", "remember")
    private val DisposableEffectSymbol: KotlinSymbol =
        KotlinSymbol("androidx.compose.runtime", "DisposableEffect")
    private val CoroutineScopeSymbol: KotlinSymbol = KotlinSymbol("kotlinx.coroutines", "CoroutineScope")
    private val SupervisorJobSymbol: KotlinSymbol = KotlinSymbol("kotlinx.coroutines", "SupervisorJob")
    private val CancelSymbol: KotlinSymbol = KotlinSymbol("kotlinx.coroutines", "cancel")
    private val DispatchersSymbol: KotlinSymbol = KotlinSymbol("kotlinx.coroutines", "Dispatchers")

    private val LazyItems: KotlinSymbol =
        KotlinSymbol("androidx.compose.foundation.lazy", "items")

    private val BoxWithConstraints: KotlinSymbol =
        KotlinSymbol("androidx.compose.foundation.layout", "BoxWithConstraints")

    private val SemanticsSymbol: KotlinSymbol =
        KotlinSymbol("androidx.compose.ui.semantics", "semantics")
    private val RoleSymbol: KotlinSymbol = KotlinSymbol("androidx.compose.ui.semantics", "Role")
    private val SemanticsPropertyKeySymbol: KotlinSymbol =
        KotlinSymbol("androidx.compose.ui.semantics", "SemanticsPropertyKey")
    private val ContentDescriptionSymbol: KotlinSymbol =
        KotlinSymbol("androidx.compose.ui.semantics", "contentDescription")
    private val RolePropertySymbol: KotlinSymbol =
        KotlinSymbol("androidx.compose.ui.semantics", "role")
    private val HideFromAccessibilitySymbol: KotlinSymbol =
        KotlinSymbol("androidx.compose.ui.semantics", "hideFromAccessibility")

    // Fail fast on missing bindings, like UiRuntime does on missing renderers.
    init {
        CodegenCoverage.check(schema, extensions)
    }

    /** Generates [document]; empty files plus errors is the refusal, never partial output. */
    public fun generate(document: ResolvedDocument, incoming: List<Diagnostic> = emptyList()): CodegenResult =
        emit(document, incoming).first

    /**
     * [generate] plus where each file puts each node (D43).
     *
     * Same generation, not a second one: the files are the same objects the ordinary path returns,
     * and the spans were discovered while printing rather than searched for afterwards. A caller
     * that only wants source calls [generate] and never pays for the markers.
     */
    public fun generateTraced(
        document: ResolvedDocument,
        incoming: List<Diagnostic> = emptyList(),
    ): TracedCodegen {
        val (result, traced) = emit(document, incoming)
        return TracedCodegen(result, traced)
    }

    private fun emit(
        document: ResolvedDocument,
        incoming: List<Diagnostic>,
    ): Pair<CodegenResult, List<TracedFile>> {
        if (incoming.any { it.severity == Severity.Error }) {
            return CodegenResult(GeneratedFiles(emptyList()), incoming) to emptyList()
        }
        diagnostics.clear()
        screenReceivers.clear()
        componentReceivers.clear()
        appStateHoist = null
        componentSpecs = document.componentSpecs
        theme = document.theme.theme
        resources = document.resources
        breakpoints = document.breakpoints
        // Before the plan and before any emitter: §16.7 asks for a located finding rather than a
        // red compile harness, and the reserved set is the one thing a document cannot know.
        diagnostics += ReservedCodegenNames.findings(document, options)
        // A container that cannot build this state strategy's holder is a refusal about the pair of
        // options, not about anything the document declares: there is no node to point at, and the
        // fix is a different selection rather than an edit.
        val refused: String? = options.injection.refusal(options.state, options.targetPlatforms)
        if (refused != null) {
            diagnostics += Diagnostic(
                Severity.Error,
                DiagnosticCodes.CodegenStrategyUnsupported,
                DiagnosticLocation(),
                refused,
            )
        }
        state = StateEmitter(document, options, schema.functions)
        val reader: ExprEmitter = ExprEmitter(schema.functions, StateRead { id -> state?.readInScreen(id) })
        expressions = reader
        // An argument's reads go through their own reader, because every statement [ActionEmitter]
        // emits lands inside a lambda — the event lambda the caller builds, or its `launched(…)`
        // wrapper — and only an app-scope read spells differently there. [reader]'s spelling is
        // right for the composable positions the same document's properties are emitted into, so
        // the two readers differ in their [StateRead] alone.
        actions = ActionEmitter(
            schema.actions,
            ExprEmitter(schema.functions, StateRead { id -> lambdaBoundStateRead(id) }),
            document.pages,
            HostDecl { name -> document.hostFunctions.firstOrNull { it.name == name } },
            options,
            diagnostics,
            declaredModels(document),
        )
        val plan: GenPlan = planDocument(document, options.basePackage, options.injection)
        refuseCollisions(plan)
        val files: MutableList<GeneratedFile> = mutableListOf()
        // Filled beside `files`, and read after the block that fills it: the traces answer for the
        // same emission the files do, so they outlive the `if` for the same reason the files do.
        val traced: MutableMap<String, TracedFile> = LinkedHashMap()
        if (diagnostics.none { it.severity == Severity.Error }) {
            // Three passes over one plan, because emission order is a dependency order and not a
            // presentation order. Components go first: an instantiation site has to know the
            // component function's declared params and the environment receivers its handlers
            // reached for, and neither is known until that function has been written.
            // [componentOrder] puts a component after every component it instantiates, so a
            // component calling a component resolves the same way. `App.kt` is planned first but
            // calls every screen, so it is emitted last, for the same reason one level up.
            // The output order stays the plan's, so nothing downstream sees a different file list.
            val order: List<ComponentDeclId>? = componentOrder(document)
            val written: MutableMap<String, GeneratedFile> = LinkedHashMap()
            val components: List<PlannedFile> = order.orEmpty()
                .mapNotNull { id -> plan.files.firstOrNull { it.componentId == id } }
            // Components first, in the order [componentOrder] gives: `componentReceivers` is
            // filled when a component is written and read when an instantiation site is written,
            // so a screen emitted before its callee reads an empty map and silently emits a call
            // that passes nothing for a receiver the callee declares. The comment above this
            // block said "components go first" while the loops said the other way round, and the
            // symptom is a screen missing a parameter rather than a refusal.
            for (planned in components) {
                emitPlanned(planned, document)?.let {
                    written[it.file.path] = it.file
                    traced[it.file.path] = it.traced
                }
            }
            for (planned in plan.files) {
                if (planned.kind == PlannedFileKind.App || planned in components) continue
                emitPlanned(planned, document)?.let {
                    written[it.file.path] = it.file
                    traced[it.file.path] = it.traced
                }
            }
            for (planned in plan.files) {
                if (planned.kind != PlannedFileKind.App) continue
                emitPlanned(planned, document)?.let {
                    written[it.file.path] = it.file
                    traced[it.file.path] = it.traced
                }
            }
            for (planned in plan.files) written[planned.path]?.let { files += it }
        }
        if (diagnostics.any { it.severity == Severity.Error }) {
            return CodegenResult(GeneratedFiles(emptyList()), incoming + diagnostics) to emptyList()
        }
        // The plan's order, which is the order `files` came out in: a trace list in a different
        // order would make the code pane's answer depend on emission order.
        val ordered: List<TracedFile> = plan.files.mapNotNull { traced[it.path] }
        return CodegenResult(GeneratedFiles(files), incoming + diagnostics) to ordered
    }

    // One function name per file: two pages called Home would emit the same screen twice.
    private fun refuseCollisions(plan: GenPlan): Unit {
        val names: List<String> = plan.files.map { it.path }
        if (names.size != names.toSet().size) {
            diagnostics += Diagnostic(
                Severity.Error,
                DiagnosticCodes.CodegenNameCollision,
                DiagnosticLocation(),
                "Generated file paths collide: " + names.sorted().toString(),
            )
        }
    }

    // The kind decides which emitter owns the file, because the id fields alone cannot:
    // `App.kt`, `Navigation.kt`, `AppHost.kt` and `state/AppState.kt` all carry no id.
    private fun emitPlanned(planned: PlannedFile, document: ResolvedDocument): Emitted? {
        if (planned.kind == PlannedFileKind.TokensJson) {
            val decl: dev.rotalex.lutter.model.doc.ThemeDecl = document.theme.theme ?: return null
            val text: String = ThemeEmitter.tokensJson(decl)
            return Emitted(GeneratedFile(planned.path, text), TracedFile(planned.path, text, emptyList()))
        }
        val file: KtFile? = when (planned.kind) {
            PlannedFileKind.App -> options.navigation.emitAppRoot(document, fileContext())
            PlannedFileKind.Navigation -> emitNavigation(planned, document)
            PlannedFileKind.AppHost -> emitAppHost(planned, document)
            PlannedFileKind.AppState -> emitAppState(planned, document)
            PlannedFileKind.Store -> emitStore(planned)
            PlannedFileKind.Injection -> emitInjection(planned, document)
            PlannedFileKind.Model -> emitModels(planned, document)
            PlannedFileKind.Theme -> emitTheme(planned, document)
            PlannedFileKind.TokensJson -> null
            PlannedFileKind.AppTokens -> emitAppTokens(planned, document)
            PlannedFileKind.Screen -> {
                val pageId = checkNotNull(planned.pageId) { "Plan marked '${planned.path}' with no page" }
                val page: ResolvedPage = checkNotNull(document.pages[pageId]) {
                    "Plan reached page '$pageId' outside the document"
                }
                emitScreen(page, planned)
            }

            PlannedFileKind.Component -> {
                val componentId = checkNotNull(planned.componentId) {
                    "Plan marked '${planned.path}' with no component declaration"
                }
                val root: ResolvedNode = checkNotNull(document.components[componentId]) {
                    "Plan reached component '$componentId' outside the document"
                }
                emitComponent(componentId, root, planned, document)
            }
        }
        if (file == null) return null
        val (text, spans) = printer.printTraced(file)
        return Emitted(GeneratedFile(planned.path, text), TracedFile(planned.path, text, spans))
    }

    /** One planned file, and where it puts the nodes it emits. */
    private data class Emitted(val file: GeneratedFile, val traced: TracedFile)

    /**
     * The context one emitted file is written into.
     *
     * Every file that has one sits in the base package, which is what `pkg` can be a constant;
     * `receivers` is read by `AppRoot` alone and is empty for the rest. The app-state wrapper is
     * offered to all of them because §12.1's provider belongs to whichever file declares it, and a
     * document with no app state makes the wrapper the identity.
     */
    private fun fileContext(): FileContext {
        val store: KtExpr? = if (stateEmitter()?.savesAnything() == true) KtExpr.Name("store") else null
        return FileContext(
            pkg = options.basePackage,
            header = headerText(),
            receivers = screenReceivers.mapValues { (_, held) -> held.sortedBy(ActionReceiver::member) },
            appState = { content -> stateEmitter()?.appProvider(content, store) ?: listOf(content) },
            injected = { body -> options.injection.appRoot(body, injectionPackage(options.basePackage)) },
            receiverType = ::receiverType,
            storeParameter = store?.let { storeParameter() },
        )
    }

    /**
     * `store: PersistentStore? = null`: what `AppRoot` is handed when the document saves
     * anything, and the one place a host application wires its own file or database in.
     */
    private fun storeParameter(): KtParam = KtParam(
        "store",
        KtExpr.Nullable(
            KtExpr.Ref(KtSymbolRef(KotlinSymbol(options.basePackage + ".state", StateEmitter.PersistentStoreName))),
        ),
        KtExpr.Literal("null"),
    )

    /**
     * `di/Injection.kt`: the container's bindings, one per page holder this document generated.
     *
     * The holders are read off the state strategy's own parameter rather than named here, so a
     * container never spells a class the state strategy owns: what it declares is exactly what a
     * screen asks for.
     */
    private fun emitInjection(planned: PlannedFile, document: ResolvedDocument): KtFile? {
        val emitter: StateEmitter = stateEmitter() ?: return null
        // Only pages the run actually declared a holder for: a stateless page names no holder,
        // and registering one would reference a class no screen file contains.
        val holders: List<KotlinSymbol> = document.pages.entries
            .sortedBy { it.key.value }
            .mapNotNull { (_, page) ->
                if (emitter.hasHolder(page)) holderSymbol(emitter.pageParameter(page).type) else null
            }
        val declarations: List<KtDeclaration> = options.injection.module(holders)
        if (declarations.isEmpty()) return null
        return KtFile(planned.packageName, headerText(), declarations)
    }

    /**
     * The symbol a holder's type names, or null when the strategy spelled it as something other
     * than a generated class — a strategy whose parameter is not a class has no holder to declare.
     */
    private fun holderSymbol(type: KtExpr): KotlinSymbol? {
        val ref: KtSymbolRef = (type as? KtExpr.Ref)?.symbol ?: return null
        return ref.symbol
    }

    /** §16.5's `state/PersistentStore.kt`: the hook and the local the state classes read. */
    private fun emitStore(planned: PlannedFile): KtFile? {
        val emitter: StateEmitter = stateEmitter() ?: return null
        return KtFile(planned.packageName, headerText(), emitter.persistentStore())
    }

    /**
     * §16.5's `Navigation.kt`, the strategy's own declarations.
     *
     * Refused for a document with no page: the navigator's stack is seeded with a route, and a
     * document that declares none has nothing to seed it with.
     */
    private fun emitNavigation(planned: PlannedFile, document: ResolvedDocument): KtFile? {
        val pages: List<ResolvedPage> = document.pages.entries.sortedBy { it.key.value }.map { it.value }
        if (pages.isEmpty()) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                DiagnosticLocation(),
                "A document with no page has no route for its navigator to start on",
            )
            return null
        }
        return KtFile(planned.packageName, headerText(), options.navigation.emitRoutes(pages, fileContext()))
    }

    /**
     * §16.5's `AppHost.kt`: the interfaces the embedding app implements.
     *
     * `SnackbarHost` sits here rather than in `Navigation.kt` because it is not strategy-owned: a
     * different navigation strategy would have to re-declare a presentation host it has no stake
     * in. §16.5 lists no file for it, which is a gap in the plan rather than a decision.
     */
    /**
     * §16.5's `model/Models.kt`: every declared enum and data model, enums first, each in id order.
     *
     * §16.6 spells a model as `data class User(val name: String, val age: Int)`, with `Nullable`
     * and `ListOf` already carried by [KotlinTypes]. A field typed by another declaration is
     * spelled by the name that declaration is emitted under, which is the fact carriage added:
     * before it, the mapper could only refuse and say the name was nowhere.
     *
     * A model with no fields is a plain class, not a data class: Kotlin refuses a data class
     * without a constructor parameter, and a declaration with no state has nothing to compare.
     */
    private fun emitTheme(planned: PlannedFile, document: ResolvedDocument): KtFile? {
        val decl: dev.rotalex.lutter.model.doc.ThemeDecl = document.theme.theme ?: return null
        return ThemeEmitter.themeFile(planned, decl, headerText())
    }

    private fun emitAppTokens(planned: PlannedFile, document: ResolvedDocument): KtFile? {
        val decl: dev.rotalex.lutter.model.doc.ThemeDecl = document.theme.theme ?: return null
        return ThemeEmitter.tokensFile(planned, decl, headerText())
    }

    private fun emitModels(planned: PlannedFile, document: ResolvedDocument): KtFile? {
        val names: Map<TypeId, KotlinSymbol> = declaredTypeSymbols(document, planned.packageName)
        val declarations: MutableList<KtDeclaration> = mutableListOf()
        for (id in document.enums.keys.sortedBy { it.value }) {
            val declaration: EnumTypeDecl = checkNotNull(document.enums[id]) {
                "Plan reached enum '$id' outside the document"
            }
            declarations += KtDeclaration.Enum(
                declaration.name,
                emptyList(),
                declaration.entries.map { it.name },
            )
        }
        for (id in document.dataModels.keys.sortedBy { it.value }) {
            val declaration: DataModelDecl = checkNotNull(document.dataModels[id]) {
                "Plan reached model '$id' outside the document"
            }
            val properties: MutableList<KtDeclaration.Property> = mutableListOf()
            for (field in declaration.fields) {
                // Read out before the branch, not inside its subject: §35's scanner reads a
                // `when` whose subject spells `.type` as a dispatch on a component type, and a
                // model field's type is not one.
                val spelling: TypeSpelling = KotlinTypes.spellingFor(field.type, names)
                val type: KtExpr = when (spelling) {
                    is TypeSpelling.Spelled -> spelling.expr
                    is TypeSpelling.Unspelled -> {
                        refuse(
                            DiagnosticCodes.CodegenNoTypeSpelling,
                            DiagnosticLocation(
                                path = listOf("dataModels", declaration.name, field.name.value),
                            ),
                            "Field '" + declaration.name + "." + field.name.value + "' is typed '" +
                                field.type.serialTag + "', which has no Kotlin spelling: " +
                                spelling.reason,
                        )
                        return null
                    }
                }
                properties += KtDeclaration.Property(
                    name = field.name.value,
                    annotations = emptyList(),
                    type = type,
                    mutable = false,
                    initializer = null,
                    delegate = null,
                    getter = null,
                )
            }
            declarations += KtDeclaration.Class(
                name = declaration.name,
                annotations = emptyList(),
                members = emptyList(),
                constructorProperties = properties,
                data = properties.isNotEmpty(),
            )
        }
        return KtFile(planned.packageName, headerText(), declarations)
    }

    private fun emitAppHost(planned: PlannedFile, document: ResolvedDocument): KtFile? {
        val declarations: List<HostFunctionDecl> = document.hostFunctions
        val repeated: String? = declarations.groupBy { it.name }
            .filterValues { it.size > 1 }.keys.firstOrNull()
        if (repeated != null) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                DiagnosticLocation(),
                "Host function '" + repeated + "' is declared twice, and one member cannot hold both",
            )
            return null
        }
        val members: MutableList<KtDeclaration.Function> = mutableListOf()
        for (declaration in declarations) {
            members += hostMember(declaration) ?: return null
        }
        for (adapter in externalAdapters(document)) {
            members += adapter ?: return null
        }
        return KtFile(
            planned.packageName,
            headerText(),
            listOf(
                KtDeclaration.Interface(ReservedCodegenNames.AppHostName, emptyList(), false, members),
                KtDeclaration.Interface(
                    ReservedCodegenNames.SnackbarHostName,
                    emptyList(),
                    false,
                    listOf(snackbarShow()),
                ),
                KtDeclaration.Interface(
                    ReservedCodegenNames.DialogHostName,
                    emptyList(),
                    false,
                    listOf(dialogShow(), dialogShowSheet()),
                ),
            ),
        )
    }

    /**
     * One `HostFunctionDecl` as the member `host.call` calls.
     *
     * The return type is written only when the declaration names one, and a type nothing can
     * spell is a finding rather than a guess: a member declared `Unit` that the hand-written
     * implementation returns something from does not compile, which is loud but late.
     */
    private fun hostMember(declaration: HostFunctionDecl): KtDeclaration.Function? {
        val parameters: MutableList<KtParam> = mutableListOf()
        for (param in declaration.params) {
            val label: String = "Host function '" + declaration.name + "' parameter '" + param.name.value + "'"
            val spelled: KtExpr = spelledType(label, param.type) ?: return null
            parameters += KtParam(param.name.value, spelled, null)
        }
        val returned: KtExpr? = declaration.returns?.let {
            spelledType("Host function '" + declaration.name + "' return", it) ?: return null
        }
        return KtDeclaration.Function(
            name = declaration.name,
            annotations = emptyList(),
            type = returned,
            params = parameters,
            body = emptyList(),
            suspending = declaration.suspend,
        )
    }

    /**
     * One `fun <adapter>(): Flow<T>` per external declaration, on the interface the app implements.
     *
     * The adapter is the whole of what §12.1's external row asks of a host: not a call the
     * generated code makes, but a stream it is handed. Declared here rather than beside the
     * functions because the position is the same one and the reader should find both kinds of
     * "what the application must supply" in one place.
     *
     * A repeated name is a finding and not two members with one name: `AppHost` is one interface,
     * and two declarations asking for one adapter would leave the second screen reading the
     * first's stream with no way to say so.
     */
    private fun externalAdapters(document: ResolvedDocument): List<KtDeclaration.Function?> {
        val seen: MutableMap<String, String> = mutableMapOf()
        val members: MutableList<KtDeclaration.Function?> = mutableListOf()
        for (page in document.pages.entries.sortedBy { it.key.value }.map { it.value }) {
            for (state in page.state) {
                val external: ExternalStateDecl = state.decl.external ?: continue
                val owner: String? = seen.put(external.adapter, state.decl.name)
                if (owner != null) {
                    refuse(
                        DiagnosticCodes.CodegenStrategyUnsupported,
                        DiagnosticLocation(),
                        "Host adapter '" + external.adapter + "' is asked for by '" +
                            state.decl.name + "' and by '" + owner + "', and one member cannot hold both",
                    )
                    members += null
                    continue
                }
                val element: KtExpr = spelledType(
                    "Host adapter '" + external.adapter + "'",
                    state.decl.type,
                ) ?: return members + null
                members += KtDeclaration.Function(
                    name = external.adapter,
                    annotations = emptyList(),
                    type = KtExpr.TypeApplication(KtExpr.Ref(KtSymbolRef(flowSymbol)), listOf(element)),
                    params = emptyList(),
                    body = emptyList(),
                )
            }
        }
        return members
    }

    /** `kotlinx.coroutines.flow.Flow`: what an external declaration's adapter returns. */
    private val flowSymbol: KotlinSymbol = KotlinSymbol("kotlinx.coroutines.flow", "Flow")

    /** The interpreter's own one operation, so the two sides of a snackbar are the same call. */
    private fun snackbarShow(): KtDeclaration.Function = KtDeclaration.Function(
        name = "show",
        annotations = emptyList(),
        type = null,
        params = listOf(KtParam("message", KtExpr.Name("String"), null)),
        body = emptyList(),
    )

    /**
     * The two members the two dialog actions reach, spelled the same way `snackbarShow` is:
     * one operation per action family, and a title-plus-message payload the v1 contract fixed.
     */
    private fun dialogShow(): KtDeclaration.Function = KtDeclaration.Function(
        name = "show",
        annotations = emptyList(),
        type = null,
        params = listOf(
            KtParam("title", KtExpr.Name("String"), null),
            KtParam("message", KtExpr.Name("String"), null),
        ),
        body = emptyList(),
    )

    private fun dialogShowSheet(): KtDeclaration.Function = KtDeclaration.Function(
        name = "showSheet",
        annotations = emptyList(),
        type = null,
        params = listOf(
            KtParam("title", KtExpr.Name("String"), null),
            KtParam("message", KtExpr.Name("String"), null),
        ),
        body = emptyList(),
    )

    /**
     * A `TypeRef` as a declared parameter type, or null once a finding is recorded.
     *
     * Shared by the three places a document names a type the generator has to spell out — a host
     * function's parameters and return, and a document component's declared params — because they
     * ask one question and three copies of the refusal would be three wordings of one finding.
     * [label] is what the message names, so the caller says which declaration it is about.
     */
    private fun spelledType(label: String, typeRef: TypeRef): KtExpr? =
        when (val spelling = KotlinTypes.spellingFor(typeRef)) {
            is TypeSpelling.Spelled -> spelling.expr
            is TypeSpelling.Unspelled -> {
                refuse(
                    DiagnosticCodes.CodegenNoTypeSpelling,
                    DiagnosticLocation(),
                    label + " is typed '" + typeRef.serialTag +
                        "', which has no Kotlin spelling: " + spelling.reason,
                )
                null
            }
        }

    /** §16.5's `state/AppState.kt`: the holder and the composition local, in their own package. */
    private fun emitAppState(planned: PlannedFile, document: ResolvedDocument): KtFile? {
        val emitter: StateEmitter = stateEmitter() ?: return null
        if (refuseState(document.appState, DiagnosticLocation())) return null
        val declarations: List<KtDeclaration> = emitter.appState() ?: return null
        return KtFile(planned.packageName, headerText(), declarations)
    }

    // §12.1's page row: the state class, the remember function and the screen's parameter.
    private fun emitScreen(page: ResolvedPage, planned: PlannedFile): KtFile? {
        val at: DiagnosticLocation = DiagnosticLocation(pageId = page.id)
        if (refuseState(page.state, at)) return null
        val emitter: StateEmitter = stateEmitter() ?: return null
        // Per this function, before the tree is emitted: the hoist is read once the root is built,
        // so a leftover from a previous file cannot claim this one.
        appStateHoist = null
        fileOptIns.clear()
        val emitted: KtExpr = emitNode(page.root, true, emptyList()) ?: return null
        val root: KtExpr = wrapTheme(wrapBreakpoints(emitted))
        // An external declaration makes the screen's default read `host`, which is a receiver the
        // actions never mentioned: the demand is the declaration's, so it is recorded here rather
        // than discovered from a call site that does not exist.
        val reads: Set<ActionReceiver> = drainReads() +
            if (page.state.any { it.decl.external != null }) setOf(ActionReceiver.Host) else emptySet()
        recordDemand(page.id, reads)
        val declarations: MutableList<KtDeclaration> = mutableListOf()
        val params: MutableList<KtParam> = mutableListOf()
        params += environmentParams(reads)
        params += modifierParam()
        val held: List<KtDeclaration>? = emitter.pageState(page)
        if (held != null) {
            declarations += held
            params += emitter.pageParameter(page)
        }
        declarations += KtDeclaration.Function(
            page.name + ReservedCodegenNames.ScreenSuffix,
            listOf(composable.toAnnotation()),
            null,
            params,
            // First: reading the accessor is composable work, and the composable must own it
            // before any lambda it hands to a component runs — including `scope`'s launches.
            hoistAppState() + actionLocals(reads) + listOf(KtStmt.Expr(root)),
            optIns = fileOptIns.sortedWith(compareBy({ it.packageName }, { it.name })),
        )
        return KtFile(planned.packageName, headerText(), declarations)
    }

    // Component functions take no page chrome: same node emission, their own file.
    private fun emitComponent(
        componentId: ComponentDeclId,
        root: ResolvedNode,
        planned: PlannedFile,
        document: ResolvedDocument,
    ): KtFile? {
        val emitter: StateEmitter = stateEmitter() ?: return null
        val at: DiagnosticLocation = DiagnosticLocation(componentDeclId = componentId)
        val held: List<ResolvedState> = document.componentState[componentId].orEmpty()
        if (refuseState(held, at)) return null
        // Per this function, for the same reason [emitScreen] clears before its tree is emitted.
        appStateHoist = null
        fileOptIns.clear()
        val emitted: KtExpr = emitNode(root, true, emptyList()) ?: return null
        val body: KtExpr = wrapBreakpoints(emitted)
        // Recorded rather than drained away: a component function now has a caller — §5.5 makes an
        // instance a call, and every instantiation site has to pass the receivers this body closed
        // over. The set is written before the caller is emitted, which is what `generate`'s file
        // order exists for.
        val reads: Set<ActionReceiver> = drainReads()
        componentReceivers[componentId] = withDispatcher(reads)
            .filter { receiverType(it) != null }.sortedBy { it.member }
        val declared: List<KtParam> = componentParams(componentId, document) ?: return null
        val statements: List<KtStmt> = hoistAppState() +
            emitter.componentLocals(held).orEmpty() +
            actionLocals(reads) + listOf(KtStmt.Expr(body))
        val function: KtDeclaration.Function = KtDeclaration.Function(
            componentId.value,
            listOf(composable.toAnnotation()),
            null,
            declared + environmentParams(reads) + modifierParam() + slotParams(document, componentId),
            statements,
            optIns = fileOptIns.sortedWith(compareBy({ it.packageName }, { it.name })),
        )
        return KtFile(planned.packageName, headerText(), listOf(function))
    }

    /**
     * §5.5's declared params, as the function's own parameters, or null once a finding is recorded.
     *
     * Declaration order rather than the sorted order pass 7 stores props in, because the order a
     * document wrote is the order a reader expects and the instantiation sites read the same spec —
     * so the two agree by construction rather than by two sorts happening to match.
     *
     * A declared parameter gets **no Kotlin default**, which is a decision and not an omission.
     * `ParamDecl` carries no default value, so there is nothing to write one from, and the
     * alternative — making an omitted parameter nullable — would change what the body's expression
     * against it typechecks as. An instance that omits one is refused at its own call site
     * ([emitInstance]) rather than producing a file that does not compile.
     */
    private fun componentParams(
        componentId: ComponentDeclId,
        document: ResolvedDocument,
    ): List<KtParam>? {
        val spec: ComponentSpec = document.componentSpecs[componentId] ?: return emptyList()
        val params: MutableList<KtParam> = mutableListOf()
        for (declared in spec.properties) {
            val label: String = "Component '${componentId.value}' parameter '${declared.key.value}'"
            val spelled: KtExpr = spelledType(label, declared.type) ?: return null
            params += KtParam(declared.key.value, spelled, null)
        }
        return params
    }

    /**
     * One `@Composable () -> Unit` per declared slot, each defaulting to an empty one.
     *
     * The default is what makes an unfilled slot and an empty one the same drawing on both
     * backends: the runtime renders nothing for a slot no instance filled, and `{}` renders
     * nothing. Last in the signature so the first declared slot can be passed as a trailing
     * lambda, which is what every other slot binding in this generator does.
     */
    private fun slotParams(document: ResolvedDocument, componentId: ComponentDeclId): List<KtParam> {
        val spec: ComponentSpec = document.componentSpecs[componentId] ?: return emptyList()
        return spec.slots.map { slot ->
            KtParam(slot.name.value, slotContentType(), KtExpr.Lambda(emptyList(), emptyList()))
        }
    }

    /**
     * `@Composable () -> Unit`, as a type expression.
     *
     * A literal rather than a `Ref` because it is a type, not a symbol: `KtRef` would name one
     * identifier and record one import, and the annotation is what has to travel beside it. The
     * import rides on the literal's symbol list, which is how `KtPrinter` finds every symbol an
     * emitted file needs — including inside a parameter type.
     */
    private fun slotContentType(): KtExpr = KtExpr.Literal("@Composable () -> Unit", listOf(composable))

    /** The receivers the handlers in the file just written closed over, emptied by reading. */
    private fun drainReads(): Set<ActionReceiver> = actionEmitter()?.drainReads() ?: emptySet()

    /**
     * Component declarations in the order their files may be written, or null once a finding is
     * recorded.
     *
     * An instantiation site writes the callee's signature into the call, so the callee has to be
     * emitted first — and "the callee" is not `planDocument`'s alphabetical order when one
     * component instantiates another. Depth-first over the `doc.*` edges, which is a total order
     * for an acyclic declaration graph and the same one two runs over one document take.
     *
     * A cycle is the case the runtime reports at render time (a declaration's body is not a node
     * of the tree that instantiates it, so pass 1's cycle check never sees it) and the generator
     * reports here for the same reason: there is no order to write them in, and an order that
     * silently picked one would emit a component passing a receiver it never declared.
     */
    private fun componentOrder(document: ResolvedDocument): List<ComponentDeclId>? {
        val ids: List<ComponentDeclId> = document.components.keys.sortedBy { it.value }
        val out: MutableList<ComponentDeclId> = mutableListOf()
        val done: MutableSet<ComponentDeclId> = mutableSetOf()
        val onStack: MutableSet<ComponentDeclId> = mutableSetOf()
        fun visit(id: ComponentDeclId) {
            if (id in done) return
            if (!onStack.add(id)) {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    DiagnosticLocation(componentDeclId = id),
                    "Component '${id.value}' is part of an instantiation cycle, and no file order " +
                        "writes it",
                )
                return
            }
            for (next in instantiatedIn(document, id)) visit(next)
            onStack.remove(id)
            done += id
            out += id
        }
        for (id in ids) {
            // One finding is the refusal: a result carrying an error is empty files, so a second
            // would change nothing about what the caller does with it.
            if (diagnostics.any { it.severity == Severity.Error }) break
            visit(id)
        }
        return if (diagnostics.any { it.severity == Severity.Error }) null else out
    }

    /**
     * The components one declaration's own body instantiates, in id order.
     *
     * Walked over the body rather than the whole node table: two declarations sharing a subtree is
     * not a thing a document can express (§5.6 gives every node exactly one parent), and reading
     * the table would make one component's demand another's.
     */
    private fun instantiatedIn(
        document: ResolvedDocument,
        id: ComponentDeclId,
    ): List<ComponentDeclId> {
        val root: ResolvedNode = document.components[id] ?: return emptyList()
        val found: MutableSet<ComponentDeclId> = linkedSetOf()
        val seen: MutableSet<NodeId> = mutableSetOf()
        fun walk(node: ResolvedNode) {
            if (!seen.add(node.id)) return
            documentDeclIdOf(node.type.value)?.let { found += it }
            for (children in node.slots.values) children.forEach(::walk)
        }
        walk(root)
        return found.filter { it in document.components }.sortedBy { it.value }
    }

    /**
     * What every screen written so far needs its caller to supply, per page.
     *
     * Recorded per page rather than as one set because `AppRoot` calls every screen: a receiver
     * only one page's handlers reached for is not a parameter of another page's screen, so it
     * cannot be handed to one. Emitted last and handed to the strategy, which declares each
     * receiver as a parameter and passes it down under the same name — §11.6 already routes the
     * generated `AppHost` that way. Cleared per run beside [diagnostics], because one generator
     * serves many documents and a receiver the previous document's handlers used is not one this
     * one's screens declare.
     */
    private fun recordDemand(page: PageId, reads: Set<ActionReceiver>): Unit {
        screenReceivers.getOrPut(page) { mutableSetOf() } += withDispatcher(reads)
    }

    private val screenReceivers: MutableMap<PageId, MutableSet<ActionReceiver>> = mutableMapOf()

    // The hoist a handler's lambda made necessary, for the file being assembled. Set on the
    // first app-scope argument [ActionEmitter] reads, consumed once by the screen or component
    // function when its statements are put together, and cleared at the top of both — so the
    // `val` is exactly one per function that needs it, and a file that needs none emits none.
    private var appStateHoist: KtStmt.LocalProperty? = null

    // The opt-in markers the file being emitted composes behind, collected as calls are built
    // and spelled on the function the tree lands in — the screen or component function, the
    // same function that already carries `@Composable` — and cleared at the top of both, the
    // same one-file lifetime the hoist has. A `@RequiresOptIn` callee refuses under
    // warnings-as-errors without it, and applying the marker itself is the opt-in, so the bare
    // annotation is all the generated function needs.
    private val fileOptIns: MutableSet<KotlinSymbol> = mutableSetOf()

    private fun actionEmitter(): ActionEmitter? = actions

    /**
     * The declared type of [receiver]'s parameter, or null when the composition owns it.
     *
     * The one place the mapping lives: a screen's signature, a component's signature, and the
     * navigation strategy's `AppRoot` all ask this, so none of them can name a receiver's class
     * the others do not. The navigator's is the strategy's answer; the rest are declarations this
     * generator emits into [CodegenOptions.basePackage]; §11.5's scope is a composition local.
     */
    private fun receiverType(receiver: ActionReceiver): KotlinSymbol? = when (receiver) {
        ActionReceiver.Navigator -> options.navigation.navigatorType
        ActionReceiver.Scope -> null
        ActionReceiver.Snackbars -> KotlinSymbol(options.basePackage, ReservedCodegenNames.SnackbarHostName)
        ActionReceiver.Dialogs -> KotlinSymbol(options.basePackage, ReservedCodegenNames.DialogHostName)
        ActionReceiver.Host -> KotlinSymbol(options.basePackage, ReservedCodegenNames.AppHostName)
        ActionReceiver.Dispatcher -> KotlinSymbol("kotlinx.coroutines", "CoroutineDispatcher")
    }

    /**
     * One parameter per environment receiver the file's handlers used, sorted by name.
     *
     * Demand-driven because these parameters have no default: a document with no event would
     * otherwise be handed three it never passes, and a required parameter nothing supplies is a
     * screen its own `AppRoot` cannot call. Sorted so two runs over one document agree.
     */
    private fun environmentParams(reads: Set<ActionReceiver>): List<KtParam> {
        val effective: Set<ActionReceiver> = withDispatcher(reads)
        return effective.sortedBy { it.member }
            .mapNotNull { receiver ->
                receiverType(receiver)?.let { type ->
                    val default: KtExpr? = if (receiver == ActionReceiver.Dispatcher) {
                        KtExpr.Snippet("Dispatchers.Main", listOf(DispatchersSymbol))
                    } else {
                        null
                    }
                    KtParam(receiver.member, KtExpr.Ref(KtSymbolRef(type)), default)
                }
            }
    }

    /** A launched sequence also reads the dispatcher its scope runs on (D47). */
    private fun withDispatcher(reads: Set<ActionReceiver>): Set<ActionReceiver> =
        if (ActionReceiver.Scope in reads) reads + ActionReceiver.Dispatcher else reads

    /**
     * `val scope = rememberCoroutineScope()` when a handler launched a coroutine.
     *
     * The one receiver that is a local rather than a parameter: §11.5's scope is owned by the
     * composition, so a screen reads it out of itself the way it reads its own state.
     */
    private fun actionLocals(reads: Set<ActionReceiver>): List<KtStmt> {
        if (ActionReceiver.Scope !in reads) return emptyList()
        // The scope runs on the dispatcher's parameter (D47) and dies with the composition,
        // the same lifetime rememberCoroutineScope gave it — leaving the page cancels what
        // the page launched, which is the cancellation wiring on navigation.
        return listOf(
            KtStmt.LocalProperty(
                name = ActionReceiver.Scope.member,
                type = null,
                mutable = false,
                initializer = KtExpr.Call(
                    KtExpr.Ref(KtSymbolRef(rememberSymbol)),
                    listOf(KtArg(null, KtExpr.Name(ActionReceiver.Dispatcher.member))),
                    KtExpr.Lambda(
                        emptyList(),
                        listOf(
                            KtStmt.Expr(
                                KtExpr.Snippet(
                                    "CoroutineScope(dispatcher + SupervisorJob())",
                                    listOf(CoroutineScopeSymbol, SupervisorJobSymbol),
                                ),
                            ),
                        ),
                    ),
                ),
                delegate = null,
            ),
            KtStmt.Expr(
                KtExpr.Call(
                    KtExpr.Ref(KtSymbolRef(DisposableEffectSymbol)),
                    listOf(KtArg(null, KtExpr.Name(ActionReceiver.Scope.member))),
                    KtExpr.Lambda(
                        emptyList(),
                        listOf(
                            KtStmt.Expr(
                                KtExpr.Call(
                                    KtExpr.Name("onDispose"),
                                    emptyList(),
                                    KtExpr.Lambda(
                                        emptyList(),
                                        listOf(
                                            KtStmt.Expr(
                                                KtExpr.Snippet(
                                                    "scope.cancel()",
                                                    listOf(CancelSymbol),
                                                ),
                                            ),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
    }

    /**
     * [id]'s read, spelled the way a handler's lambda needs it.
     *
     * Every statement [ActionEmitter] emits lands inside a lambda — the event lambda the caller
     * builds, or its own `launched(…)` wrapper — and a lambda is not a composable, so the app
     * scope's `LocalAppState.current` cannot be invoked where the statement runs. That is only a
     * spelling question at the argument boundary, which is why this sits at the [StateRead]
     * [ActionEmitter] is handed: [StateEmitter.readInScreen] still spells every read, and this
     * rewrites the accessor the app scope's receiver carries into
     * [ReservedCodegenNames.HoistedAppStateName], recording [appStateHoist] on the first hit so
     * the enclosing composable declares it. A page or component scope keeps its spelling —
     * `state` and a bare name bind to the lambda as lexically as they bind to the composable,
     * and rewriting either would leave a parameter nothing reads. The read answers with the
     * member [StateEmitter.readInScreen] spells, and the member a document re-spells over the
     * same reference meets it only at the argument's own boundary — where
     * [collapseAppStateRead] answers it, so one field is what reaches the file.
     */
    private fun lambdaBoundStateRead(id: StateId): KtExpr? {
        val bound: KtExpr = state?.readInScreen(id) ?: return null
        return hoistedAppStateRead(bound)
    }

    /**
     * [expr] with every app-scope accessor spelled out of it.
     *
     * The descent covers the shapes [ExprEmitter] hands an argument — a member chain over the
     * accessors, a binary or unary over one of them, an `if`, a template, the calls an argument
     * can resolve to. A `snippet` filled by a header's pattern is text and never reaches here;
     * the remaining node kinds are screen assembly this reader is not given, so they are carried
     * over unchanged rather than recursed into.
     */
    private fun hoistedAppStateRead(expr: KtExpr): KtExpr {
        if (isAppStateAccessor(expr)) {
            if (appStateHoist == null) {
                appStateHoist = KtStmt.LocalProperty(
                    name = ReservedCodegenNames.HoistedAppStateName,
                    type = null,
                    mutable = false,
                    // The accessor as [StateEmitter.readInScreen] spelled it, verbatim: the hoist
                    // and the reads that demanded it name their `LocalAppState` through one
                    // expression, and the import rides only on the statement that needs it.
                    initializer = expr,
                    delegate = null,
                )
            }
            return KtExpr.Name(ReservedCodegenNames.HoistedAppStateName)
        }
        return when (expr) {
            is KtExpr.Member -> KtExpr.Member(hoistedAppStateRead(expr.receiver), expr.name, expr.safe)
            is KtExpr.Binary -> KtExpr.Binary(
                expr.op,
                hoistedAppStateRead(expr.left),
                hoistedAppStateRead(expr.right),
            )
            is KtExpr.Unary -> KtExpr.Unary(expr.op, hoistedAppStateRead(expr.operand))
            is KtExpr.IfElse -> KtExpr.IfElse(
                hoistedAppStateRead(expr.cond),
                hoistedAppStateRead(expr.then),
                hoistedAppStateRead(expr.otherwise),
            )
            is KtExpr.Call -> KtExpr.Call(
                hoistedAppStateRead(expr.callee),
                expr.args.map { arg -> KtArg(arg.name, hoistedAppStateRead(arg.value)) },
                expr.trailing?.let { lambda -> KtExpr.Lambda(lambda.params, lambda.body) },
            )
            is KtExpr.PatternCall -> KtExpr.PatternCall(
                expr.pattern,
                expr.args.map { arg -> hoistedAppStateRead(arg) },
                expr.imports,
                expr.precedence,
            )
            is KtExpr.StringTemplate -> KtExpr.StringTemplate(
                expr.parts.map { part ->
                    if (part is KtTemplatePart.Interpolation) {
                        KtTemplatePart.Interpolation(hoistedAppStateRead(part.expr))
                    } else {
                        part
                    }
                },
            )
            else -> expr
        }
    }

    /**
     * A body with a re-spelled field dropped, statement for statement.
     *
     * The arguments a handler runs carry both member layers the read is spelled in —
     * [collapseAppStateRead] walks them wherever they nest.
     */
    private fun collapseAppStateRead(statements: List<KtStmt>): List<KtStmt> =
        statements.map { collapseAppStateRead(it) }

    /**
     * [statement] with [collapseAppStateRead] applied to every expression it holds.
     *
     * Statements are the runs a handler becomes: the calls and assignments a step emits, the
     * conditionals whose arms are statements again, the `scope.launch` wrapper whose trailing
     * lambda carries more of them. Nothing here builds a member of its own — the walk is pure
     * descent, so a body with nothing to collapse is rebuilt equal to itself.
     */
    private fun collapseAppStateRead(statement: KtStmt): KtStmt = when (statement) {
        is KtStmt.Expr -> KtStmt.Expr(collapseAppStateRead(statement.expr))
        is KtStmt.LocalProperty -> KtStmt.LocalProperty(
            name = statement.name,
            type = statement.type?.let { collapseAppStateRead(it) },
            mutable = statement.mutable,
            initializer = statement.initializer?.let { collapseAppStateRead(it) },
            delegate = statement.delegate?.let { collapseAppStateRead(it) },
        )
        is KtStmt.Assign -> KtStmt.Assign(
            collapseAppStateRead(statement.target),
            collapseAppStateRead(statement.value),
        )
        is KtStmt.Return -> KtStmt.Return(statement.value?.let { collapseAppStateRead(it) })
        is KtStmt.When -> KtStmt.When(
            subject = collapseAppStateRead(statement.subject),
            branches = statement.branches.map { branch ->
                KtStmt.When.Branch(
                    collapseAppStateRead(branch.value),
                    collapseAppStateRead(branch.body),
                )
            },
            otherwise = statement.otherwise?.let { collapseAppStateRead(it) },
        )
        is KtStmt.If -> KtStmt.If(
            cond = collapseAppStateRead(statement.cond),
            then = statement.then.map { collapseAppStateRead(it) },
        )
        is KtStmt.Try -> KtStmt.Try(
            body = statement.body.map { collapseAppStateRead(it) },
            catches = statement.catches.map { arm ->
                KtStmt.Try.Catch(
                    arm.name,
                    collapseAppStateRead(arm.type),
                    arm.body.map { collapseAppStateRead(it) },
                )
            },
        )
    }

    /**
     * A re-spelled field dropped, and every other shape carried over.
     *
     * A read the argument-bound reader answered carries the member [StateEmitter.readInScreen]
     * spells (`lutterAppState.greeting`), and the document that binds the same reference through
     * its own `Expr.Member` can spell that member again once [ExprEmitter] wraps it — one field
     * named twice over one value, `lutterAppState.greeting.greeting`, which compiles against
     * nothing. A bare reference carries no wrapper, so the member the read carries is what
     * supplies the field there; the wrapper is what duplicates it. The read cannot see a wrapper
     * that follows and [ExprEmitter] cannot know the read carried the member, so the answer is
     * answered where both layers stand: a member whose name equals the one its receiver spells,
     * over the hoisted name, is the same field bound a second time, and the wrapper yields.
     * The descent recurses only into a structurally smaller subtree and answers every leaf as
     * itself, so it terminates on any input.
     */
    private fun collapseAppStateRead(expr: KtExpr): KtExpr = when (expr) {
        is KtExpr.Member -> {
            val receiver: KtExpr = collapseAppStateRead(expr.receiver)
            val doubled: KtExpr.Member? = (receiver as? KtExpr.Member)
                ?.takeIf { it.name == expr.name && isHoistedAppStateRead(it.receiver) }
            doubled ?: KtExpr.Member(receiver, expr.name, expr.safe)
        }
        is KtExpr.Binary -> KtExpr.Binary(
            expr.op,
            collapseAppStateRead(expr.left),
            collapseAppStateRead(expr.right),
        )
        is KtExpr.Unary -> KtExpr.Unary(expr.op, collapseAppStateRead(expr.operand))
        is KtExpr.IfElse -> KtExpr.IfElse(
            collapseAppStateRead(expr.cond),
            collapseAppStateRead(expr.then),
            collapseAppStateRead(expr.otherwise),
        )
        is KtExpr.Call -> KtExpr.Call(
            collapseAppStateRead(expr.callee),
            expr.args.map { arg -> KtArg(arg.name, collapseAppStateRead(arg.value)) },
            expr.trailing?.let { lambda -> KtExpr.Lambda(lambda.params, collapseAppStateRead(lambda.body)) },
        )
        is KtExpr.Lambda -> KtExpr.Lambda(expr.params, collapseAppStateRead(expr.body))
        is KtExpr.PatternCall -> KtExpr.PatternCall(
            expr.pattern,
            expr.args.map { arg -> collapseAppStateRead(arg) },
            expr.imports,
            expr.precedence,
        )
        is KtExpr.StringTemplate -> KtExpr.StringTemplate(
            expr.parts.map { part ->
                if (part is KtTemplatePart.Interpolation) {
                    KtTemplatePart.Interpolation(collapseAppStateRead(part.expr))
                } else {
                    part
                }
            },
        )
        else -> expr
    }

    /**
     * True when [expr] is the hoisted app read itself: the accessor renamed, spelled bare.
     * [ReservedCodegenNames.HoistedAppStateName] is what the rewrite spells and this match
     * names, so a rename there moves the two together.
     */
    private fun isHoistedAppStateRead(expr: KtExpr): Boolean =
        expr is KtExpr.Name && expr.name == ReservedCodegenNames.HoistedAppStateName

    /**
     * True when [expr] is the accessor [StateStrategy.receiver] spells for the app scope: a
     * member read named `current` over the reference the strategy renders `LocalAppState` as.
     * [StateEmitter]'s own constant is what the comparison names, so a rename of the generated
     * local in `state/AppState.kt` moves this check and the spelling it answers together.
     */
    private fun isAppStateAccessor(expr: KtExpr): Boolean {
        if (expr !is KtExpr.Member || expr.name != "current") return false
        val receiver: KtExpr.Ref = expr.receiver as? KtExpr.Ref ?: return false
        return receiver.symbol.symbol.name == StateEmitter.LocalAppStateName
    }

    /** The hoist the function already needed, or nothing in front of it. */
    private fun hoistAppState(): List<KtStmt> = appStateHoist?.let { listOf(it) } ?: emptyList()

    /**
     * Records the first declaration in [declarations] the strategy cannot emit; true when it did.
     *
     * One finding and a null file, the same shape every other refusal here takes: the result is
     * empty files once any error is recorded, so a second finding would change nothing.
     */
    private fun refuseState(declarations: List<ResolvedState>, at: DiagnosticLocation): Boolean {
        val emitter: StateEmitter = stateEmitter() ?: return true
        for (declaration in declarations) {
            val finding: Diagnostic = emitter.refusal(declaration, at) ?: continue
            diagnostics += finding
            return true
        }
        return false
    }

    private fun stateEmitter(): StateEmitter? = state

    private fun modifierParam(): KtParam =
        KtParam(
            "modifier",
            KtExpr.Ref(KtSymbolRef(modifierType)),
            KtExpr.Ref(KtSymbolRef(modifierType)),
        )

    private fun headerText(): String? =
        if (options.header == HeaderPolicy.Minimal) "// Generated by Lutter. Do not edit." else null

    // The whole emitter: a registry lookup plus the binding's params, slots and events.
    // `scopes` are the receivers the ancestors opened, innermost first: what the node's own
    // modifiers resolve against, and read from this walk rather than from `ResolvedNode.scopes`
    // because a set has no innermost.
    private fun emitNode(node: ResolvedNode, isRoot: Boolean, scopes: List<ScopeId>): KtExpr? =
        emitNodeCall(node, isRoot, scopes)?.also { expr ->
            // Provenance is attached where the node is known and read where the call is printed,
            // so the range is a fact of emission. A node emitted as something other than a call —
            // a slot outlet, which draws no box of its own — carries none, and the coverage test
            // states that rather than inventing a range for it.
            if (expr is KtExpr.Call) expr.trace = EmitTrace(node.id)
        }

    private fun emitNodeCall(node: ResolvedNode, isRoot: Boolean, scopes: List<ScopeId>): KtExpr? {
        val declared: ComponentDeclId? = documentDeclIdOf(node.type.value)
        if (declared != null) return emitInstance(node, declared, isRoot, scopes)
        val spec: ComponentSpec? = schema.components[node.type]
        if (spec == null) {
            refuse(DiagnosticCodes.CodegenNoBinding, node, "No spec for '${node.type}'")
            return null
        }
        val binding: CodegenBinding = spec.codegen
        if (binding is CodegenBinding.Custom) {
            val emitter: CustomEmitter? = extensions.emitters[binding.emitterId]
            if (emitter == null) {
                refuse(DiagnosticCodes.CodegenNoBinding, node, "No emitter for '${binding.emitterId}'")
                return null
            }
            return emitter.emit(node)
        }
        if (binding is CodegenBinding.Intrinsic) return emitIntrinsic(node, spec)
        // The third variant is the only one left, and the sealed interface has three: a binding
        // that is neither a custom emitter nor an intrinsic is a Compose call. This has to be
        // *written* as a narrowing check and not left to the two returns above: Kotlin cannot
        // smart-cast to "whatever is left over", so dropping this line leaves `binding` typed as
        // the sealed interface and every `binding.events` / `.slots` / `.function` below it is an
        // error. It is unreachable for a three-variant sealed hierarchy, which is why it refuses
        // rather than throws — the same answer the old check gave for a fourth variant that does
        // not exist.
        if (binding !is CodegenBinding.ComposeCall) {
            refuse(DiagnosticCodes.CodegenNoBinding, node, "No compose call for '${node.type}'")
            return null
        }
        binding.requiresOptIn?.let { fileOptIns += it }
        val args: MutableList<KtArg> = mutableListOf()
        val kept: List<KeptParam> = keptParams(binding, node)
        for (keptParam in kept) {
            val value: KtExpr = paramValue(keptParam, spec, node) ?: return null
            val positional: Boolean = keptParam.binding.positional == Positional.WhenSole &&
                kept.size == 1 && keptParam.present.size == 1
            args += KtArg(if (positional) null else keptParam.binding.param, value)
        }
        // A handler argument is always named and a positional value argument has to precede every
        // named one, so the handlers land between the values and `modifier`: the component's own
        // argument comes first, and `modifier` stays where the rest of the file expects it.
        //
        // A node event no binding here receives is left out of the call, and that is parity and
        // not a dropped feature: the interpreter runs such a handler nowhere. `TextFieldRenderer`
        // passes an inert `onValueChange = {}`, and nothing dispatches a sequence the binding
        // cannot receive (`Dispatch` is reached only by renderers that bind the parameter), so
        // the document's handler is a no-op on the runtime side and the generated call leaving it
        // out is what the two backends do alike. This used to refuse as `codegen.no_binding`.
        for (event in binding.events) {
            args += KtArg(event.param, eventLambda(event, node) ?: return null)
        }
        // `modifier` is always named and Compose declares it after the value arguments, so a
        // positional one has to precede it: `Text("Left", modifier = …)`, never the reverse.
        modifierArg(binding.modifierParam, node, isRoot, scopes, required = binding.modifierRequired)
            ?.let { args += it }
        var trailing: KtExpr.Lambda? = null
        for (slot in binding.slots) {
            val lambda: KtExpr.Lambda = slotLambda(slot, node, spec, scopes) ?: return null
            val target = slot.target
            if (target is LambdaTarget.Trailing && trailing == null) {
                trailing = lambda
            } else if (target is LambdaTarget.NamedParam) {
                args += KtArg(target.name, lambda)
            } else {
                refuse(DiagnosticCodes.CodegenStrategyUnsupported, node, "Two trailing slots")
                return null
            }
        }
        return KtExpr.Call(KtExpr.Ref(KtSymbolRef(binding.function)), args, trailing)
    }

    /**
     * A `doc.*` node as the call §5.5 says it is: the component function, its declared params, the
     * receivers its body closed over, and its filled slots.
     *
     * The whole of the difference from a `ComposeCall` is where the answer comes from. A library
     * component's signature is `CodegenBinding.ComposeCall` data in this generator's own schema; a
     * document component's is §8.4's synthesized spec, which only exists on the resolved document —
     * so the callee is named from the declaration id and the arguments are read off that spec.
     *
     * Arguments are **named**, not positional. A component call always mixes value arguments, a
     * `modifier` argument and slot lambdas, and a positional argument is only unambiguous while it
     * is the first of them; naming each one is what lets the list grow without a call site moving.
     */
    private fun emitInstance(
        node: ResolvedNode,
        componentId: ComponentDeclId,
        isRoot: Boolean,
        scopes: List<ScopeId>,
    ): KtExpr? {
        val spec: ComponentSpec = componentSpecs[componentId] ?: run {
            refuse(
                DiagnosticCodes.CodegenNoBinding,
                node,
                "No synthesized spec for component '${componentId.value}'",
            )
            return null
        }
        val args: MutableList<KtArg> = mutableListOf()
        for (declared in spec.properties) {
            val prop: ResolvedProp? = node.props[declared.key]
            if (prop == null) {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    node,
                    "Component '${node.type}' omits parameter '${declared.key.value}', which its " +
                        "declaration gives no default to omit it with",
                )
                return null
            }
            args += KtArg(declared.key.value, valueOf(prop, spec.properties, node) ?: return null)
        }
        // What the callee's own handlers reached for. Recorded on this file as well, because the
        // argument is a name that resolves to *this* function's parameter — one it has to declare
        // now that it is a caller rather than only a declaration.
        for (receiver in componentReceivers[componentId].orEmpty()) {
            args += KtArg(receiver.member, KtExpr.Name(receiver.member))
            actionEmitter()?.require(receiver)
        }
        // Always spelled. A document instance's callee declares its modifier parameter without
        // looking at the call site, so an omitted argument here is the "No value passed for
        // parameter 'modifier'" the fuzz batch's leaf calls compile into — while an intrinsic
        // callee reads the argument through its own renderer's `scope.modifierFor(node)`, which
        // falls through to the untouched `Modifier` when the node carries no entries. The
        // fallback is the same `Modifier` base a leaf with an update chain builds its call on.
        args += modifierArg("modifier", node, isRoot, scopes)
            ?: KtArg("modifier", KtExpr.Ref(KtSymbolRef(modifierType)))
        var trailing: KtExpr.Lambda? = null
        val lastSlot: String? = spec.slots.lastOrNull()?.name?.value
        for (slot in spec.slots) {
            val lambda: KtExpr.Lambda =
                slotLambda(SlotBinding(slot.name, LambdaTarget.Trailing), node, spec, scopes)
                    ?: return null
            // Kotlin binds a trailing lambda to the signature's last parameter, so only the
            // last slot may go trailing: a first-slot trailing under a named last one is the
            // call-stray "Too many arguments" the fuzz batch's slot-heavy components trip.
            if (slot.name.value == lastSlot && trailing == null) {
                trailing = lambda
            } else {
                args += KtArg(slot.name.value, lambda)
            }
        }
        return KtExpr.Call(KtExpr.Ref(KtSymbolRef(componentSymbol(componentId))), args, trailing)
    }

    /**
     * Where a document component's function is written, which is the plan's own path.
     *
     * `GenPlan` decides the file, and the file's package is the only thing that can say where its
     * declaration lives — so the two are read from one place rather than the package being spelled
     * a second time here.
     */
    private fun componentSymbol(componentId: ComponentDeclId): KotlinSymbol =
        KotlinSymbol(options.basePackage + ".components", componentId.value)

    /**
     * An engine-owned intrinsic: the one the generator knows how to write.
     *
     * `core.SlotOutlet` draws a slot the *instance* filled, and in generated code that slot is the
     * component function's own parameter — so the outlet is the call `content()`. It is a bare call
     * rather than an inlined copy of the children because the children were written in a different
     * tree, in the caller's scope; the runtime draws them by asking the open instance, and this is
     * the same question asked of a function parameter.
     *
     * Anything else declaring intrinsic emission is a gap on this side of the line, and §16.7 says
     * a gap throws rather than refusing the document — which is what [CodegenCoverage] already
     * does at construction for everything in the static schema. The two arms are the two cases
     * there are: a table hit and a miss, so a new `IntrinsicNode` fails to compile here rather
     * than falling into the throw.
     */
    private fun emitIntrinsic(node: ResolvedNode, spec: ComponentSpec): KtExpr? =
        when (IntrinsicNodes.kindOf(spec)) {
            IntrinsicNode.SlotOutlet -> emitSlotOutlet(node)
            null -> throw CodegenBug(
                "Component '${spec.type}' declares intrinsic emission and has no emitter",
            )
        }

    /**
     * `content()` — the named slot's parameter, invoked.
     *
     * The slot name is a `PropertyKey`, so it is the node's own property rather than a name chosen
     * here: the document decides which of the declaration's slots an outlet draws, exactly as it
     * decides on the runtime side. Read as a name and not as a property because the value is the
     * function's parameter name, and the two are the same string only because `SlotName` and
     * `PropertyKey` are both simple ids — which is what `InstanceScope` relies on too.
     */
    private fun emitSlotOutlet(node: ResolvedNode): KtExpr? {
        val written: ResolvedProp = node.props[IntrinsicNodes.slotName] ?: run {
            refuse(DiagnosticCodes.CodegenStrategyUnsupported, node, "A slot outlet names no slot")
            return null
        }
        val constant: Value? = (written.value as? PropertyValue.Const)?.value
        if (constant == null) {
            // The runtime evaluates the name at render time, so a computed one works there. The
            // generated parameter has to be named in the source, and §16.2 has no way to spell a
            // name that is only known at run time — so this is the one row where the two backends
            // do not agree, and it is a refusal rather than a silently frozen name.
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "A slot outlet names a computed slot, and a generated parameter has to be named in the source",
            )
            return null
        }
        val named: Value.Str = constant as? Value.Str ?: run {
            refuse(DiagnosticCodes.CodegenStrategyUnsupported, node, "A slot outlet's slot is not a string")
            return null
        }
        val name = try {
            SlotName(named.v)
        } catch (_: IllegalArgumentException) {
            refuse(DiagnosticCodes.CodegenStrategyUnsupported, node, "'${named.v}' is not a slot name")
            return null
        }
        return KtExpr.Call(KtExpr.Name(name.value), emptyList())
    }

    // Present, valueful and not defaulted away; absent reads as omitted, never as null.
    //
    // Valueful is the word the addendum to that sentence needs: the fuzz batch mints
    // `Value.Null` on nullable Dp properties about a quarter of the time, and the renderers
    // answer a null the way they answer an absence (`ArrangementMaps` falls through, the
    // padding applier reads its `?: 0f` fallbacks). A null-valued arrival left `present`
    // would carry the key into a case whose pattern splices it, and the generated call would
    // name a `Dp` it holds no value for — the compiler's `Null cannot be a value of a
    // non-null type 'Dp'`. Reading the null as absent keeps the call the shape the renderer
    // draws: the parameter left off when nothing the node carries has a value.
    private fun keptParams(
        binding: CodegenBinding.ComposeCall,
        node: ResolvedNode,
    ): List<KeptParam> {
        val kept: MutableList<KeptParam> = mutableListOf()
        for (param in binding.params) {
            val present: List<PropertyKey> = param.from.filter { key -> valueful(node, key) }
            if (present.isEmpty()) {
                // A literal has nothing to be valueful about: it exists to name a required
                // argument the spec declares no property for, so absence of sources is its
                // normal shape and the parameter stays. A cases emission with a catch-all
                // case (no preconditions) is the same shape from the other side: the absent
                // sources are what the catch-all spells, as `m3.Image`'s null description.
                val catchAll: Boolean = (param.emit as? ValueEmit.Cases)
                    ?.cases?.any { it.whenPresent.isEmpty() } == true
                if (param.emit is ValueEmit.Literal || catchAll) kept += KeptParam(param, present)
                continue
            }
            if (param.omitWhenDefault && present.all { isDefault(node, it) }) continue
            kept += KeptParam(param, present)
        }
        return kept
    }

    /** True when [key]'s arrival exists and is not a `Value.Null` the renderers fall through. */
    private fun valueful(node: ResolvedNode, key: PropertyKey): Boolean =
        node.props[key]?.let { carriesValue(it) } == true

    private fun isDefault(node: ResolvedNode, key: PropertyKey): Boolean {
        val prop: ResolvedProp? = node.props[key]
        if (prop == null) return false
        return prop.origin == PropOrigin.Default
    }

    // One parameter's value: the single property the node carries, or the case they select.
    private fun paramValue(
        kept: KeptParam,
        spec: ComponentSpec,
        node: ResolvedNode,
    ): KtExpr? {
        val binding: ParamBinding = kept.binding
        val emit = binding.emit
        if (emit is ValueEmit.Direct) {
            // `from` is a preference list, not an order to fill from: only a property the node
            // carries can supply the value, and two of them say nothing about which one meant.
            if (kept.present.size > 1) {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    node,
                    "Param '" + binding.param + "' has several present sources",
                )
                return null
            }
            val key: PropertyKey = kept.present.singleOrNull()
                ?: throw CodegenBug("Param '${binding.param}' binds no present property")
            val prop: ResolvedProp = checkNotNull(node.props[key]) {
                "Present property '${key.value}' left the node"
            }
            // A property the schema declares a `resourceKind` for may hold a reference instead of
            // a literal — §20's text path is the one that does — and analysis accepts exactly that
            // swap (`SchemaPass.checkValue`), so the generator spells what the document wrote
            // rather than handing the reference to a value kind that has no spelling for it.
            val resourceKind: ResourceKind? = spec.properties
                .firstOrNull { it.key == key }
                ?.resourceKind
            val ref: Value.Ref? = ((prop.value as? PropertyValue.Const)?.value as? Value.Ref)
                ?.takeIf { it.kind == RefKind.Resource && resourceKind != null }
            val base: KtExpr = if (ref != null) {
                resourceValue(binding, node, ref) ?: return null
            } else {
                valueOf(prop, spec.properties, node) ?: return null
            }
            return withOverrides(binding, spec, node, key, base)
        }
        if (emit is ValueEmit.Cases) {
            // The same presence the parameter was kept by: the from-list keys that carry a
            // value. A key the node still holds as a `Value.Null` arrival does not select a
            // case, so no pattern ever looks up a fill the renderers fall through.
            val match = emit.cases.firstOrNull { kase ->
                kase.whenPresent.all { key -> key in kept.present }
            }
            if (match == null) {
                refuse(DiagnosticCodes.CodegenStrategyUnsupported, node, "No emission case matches")
                return null
            }
            val filled = fillPattern(match.pattern, node.props, spec.properties, node) ?: return null
            return KtExpr.Snippet(filled.first, match.imports + filled.second)
        }
        if (emit is ValueEmit.Icon) {
            // §10:796's row: the pair resolves through the set, and the case transformation
            // lives in the registry rather than in a text pattern — "home" is nobody's literal.
            val symbol: KotlinSymbol? = iconSymbol(emit, node)
            if (symbol == null) return null
            // Material's icon families expose each glyph as an extension property on a receiver
            // the package tail names: `...icons.filled` hangs `Home` off `Icons.Filled`. A bare
            // extension name does not resolve, so the call reads the receiver chain and imports
            // both the receiver and the extension. That convention belongs to the icon registry
            // the symbol comes from; MaterialIconSet is the only family registered.
            val family = symbol.packageName.substringAfterLast('.').replaceFirstChar { it.uppercaseChar() }
            val receiver = KotlinSymbol(
                symbol.packageName.substringBeforeLast('.', missingDelimiterValue = symbol.packageName),
                "Icons",
            )
            return KtExpr.Literal("Icons." + family + "." + symbol.name, listOf(receiver, symbol))
        }
        if (emit is ValueEmit.Literal) {
            return KtExpr.Snippet(emit.text, emptyList())
        }
        if (emit is ValueEmit.Resource) {
            // §20:1598's row: a param that can only ever hold a reference. The text path reaches
            // the same spelling through `ValueEmit.Direct`, because there a literal and a
            // reference are both legal and the document says which one it wrote.
            if (kept.present.size > 1) {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    node,
                    "Param '" + binding.param + "' has several present sources",
                )
                return null
            }
            val key: PropertyKey = kept.present.singleOrNull()
                ?: throw CodegenBug("Param '${binding.param}' binds no present property")
            val prop: ResolvedProp = checkNotNull(node.props[key]) {
                "Present property '${key.value}' left the node"
            }
            val ref = ((prop.value as? PropertyValue.Const)?.value as? Value.Ref)
            if (ref == null || ref.kind != RefKind.Resource) {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    node,
                    "Param '" + binding.param + "' emits a resource reference and the property " +
                        "holds something else",
                )
                return null
            }
            return resourceValue(binding, node, ref)
        }
        throw CodegenBug("Unknown ValueEmit: " + emit)
    }

    /**
     * A resource reference as the compose-resources call its kind names (§20:1598).
     *
     * Two emissions reach this: a param bound with [ValueEmit.Resource], where a reference is the
     * only value it can hold, and a param bound with [ValueEmit.Direct] on a property the schema
     * declares a `resourceKind` for. Sharing the body is the point — the package check, the
     * unknown-id refusal, the identifier check and the ambiguity check cannot drift between the
     * two arms that spell the same call.
     */
    private fun resourceValue(binding: ParamBinding, node: ResolvedNode, ref: Value.Ref): KtExpr? {
        // The Res package is the scaffold's (§33), carried by the strategy; without one the
        // generator refuses rather than spell against nothing.
        val resPackage = options.resources.resPackage
        if (resPackage == null) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Param '" + binding.param + "' emits a resource reference and no resources " +
                    "package is configured",
            )
            return null
        }
        val decl = resources[ResourceId(ref.id)]
        if (decl == null) {
            // `ReferencePass` reports the unknown id; a resolve here would be a second
            // answer to the same fact, so the generator refuses quietly instead.
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Param '" + binding.param + "' references resource '" + ref.id + "', which the " +
                    "document does not declare",
            )
            return null
        }
        val name = decl.name
        if (!name.matches(Regex("[A-Za-z][A-Za-z0-9_]*"))) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Resource '" + ref.id + "' has a name that is not a Kotlin identifier: '" + name + "'",
            )
            return null
        }
        // Two imports are load-bearing: the plugin's accessors are TOP-LEVEL extensions
        // on the empty Res.drawable / Res.string objects, and an extension resolves only
        // through a package import of its own name — `import …Res` alone leaves
        // `Res.drawable.<name>` unresolved. The printer forbids the wildcard that would
        // cover every accessor at once, so each spelling imports the one name it uses.
        if (resources.values.count { it.name == name } > 1) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Resource name '" + name + "' is declared by more than one resource, so the " +
                    "accessor import would be ambiguous",
            )
            return null
        }
        val res = KotlinSymbol(resPackage, "Res")
        val accessor = KotlinSymbol(resPackage, name)
        return when (decl.kind) {
            ResourceKind.Image -> KtExpr.Snippet(
                "painterResource(Res.drawable." + name + ")",
                listOf(res, accessor, KotlinSymbol("org.jetbrains.compose.resources", "painterResource")),
            )
            ResourceKind.String -> KtExpr.Snippet(
                "stringResource(Res.string." + name + ")",
                // The compose-resources one, not `androidx.compose.ui.res.stringResource`: the
                // latter takes an Android `R.string` int and does not exist in `commonMain`,
                // which is where the generated screens live. Only the CMP symbol accepts a
                // `StringResource`, so this import is the one the call resolves through.
                listOf(res, accessor, KotlinSymbol("org.jetbrains.compose.resources", "stringResource")),
            )
            ResourceKind.Font -> KtExpr.Snippet(
                "FontFamily(Font(Res.font." + name + "))",
                listOf(
                    res,
                    accessor,
                    KotlinSymbol("androidx.compose.ui.text.font", "FontFamily"),
                    KotlinSymbol("org.jetbrains.compose.resources", "Font"),
                ),
            )
            else -> {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    node,
                    "Resource '" + ref.id + "' is a " + decl.kind.name + " resource, which has no " +
                        "property-position spelling",
                )
                null
            }
        }
    }

    // The icon emission's resolver: the (set, name) the node carries becomes the symbol the
    // schema's icon registry holds. A computed name would need a runtime read the printer
    // cannot splice, the same reason a pattern refuses one; a resource reference resolves
    // through its alias text instead.
    private fun iconSymbol(emit: ValueEmit.Icon, node: ResolvedNode): KotlinSymbol? {
        val setValue: String? = (node.props[emit.setKey]?.value as? PropertyValue.Const)?.let { it.value as? Value.Str }?.v
        val nameConst: Value? = (node.props[emit.nameKey]?.value as? PropertyValue.Const)?.value
        val ref = nameConst as? Value.Ref
        if (ref != null && ref.kind == RefKind.Resource) {
            return iconSymbolForAlias(ref, node)
        }
        val nameValue: String? = (nameConst as? Value.Str)?.v
        if (setValue == null || nameValue == null) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Icon emission needs constant 'set' and 'name' strings",
            )
            return null
        }
        val symbol: KotlinSymbol? = schema.icons[setValue]?.get(nameValue)
        if (symbol == null) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Icon '" + setValue + "/" + nameValue + "' is not in a registered set",
            )
            return null
        }
        return symbol
    }

    /** The symbol an icon resource's `set/name` alias text resolves to, or a refusal. */
    private fun iconSymbolForAlias(ref: Value.Ref, node: ResolvedNode): KotlinSymbol? {
        val decl = resources[ResourceId(ref.id)]
        if (decl == null) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Param 'imageVector' references resource '" + ref.id + "', which the document does not declare",
            )
            return null
        }
        if (decl.kind != ResourceKind.Icon) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Resource '" + ref.id + "' is a " + decl.kind.name + " resource, not an icon resource",
            )
            return null
        }
        val alias: String? = decl.variants.firstOrNull { it.qualifiers.isEmpty() }
            ?.let { it.source as? ResourceSource.Text }?.value
        val parts: List<String> = alias?.split('/', limit = 2).orEmpty()
        val setName: String? = parts.getOrNull(0)?.takeIf { it.isNotBlank() }
        val iconName: String? = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
        if (setName == null || iconName == null) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Icon resource '" + ref.id + "' alias '" + (alias ?: "") + "' is not a set/name pair",
            )
            return null
        }
        val symbol: KotlinSymbol? = schema.icons[setName]?.get(iconName)
        if (symbol == null) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Icon '" + setName + "/" + iconName + "' is not in a registered set",
            )
            return null
        }
        return symbol
    }

    // Every `{key}` becomes the property's literal, spliced into text: an unknown key and a
    // computed one both refuse here, the second because a pattern has no place to put a read.
    // Returns the text plus the literals' imports: a `dp` inside `Arrangement.spacedBy({spacing})`
    // still needs its own symbols recorded.
    private fun fillPattern(
        pattern: String,
        values: Map<PropertyKey, ResolvedProp>,
        declared: List<PropertySpec<*>>,
        node: ResolvedNode,
        entries: Map<String, KotlinSymbol> = emptyMap(),
    ): Pair<String, List<KotlinSymbol>>? {
        // Doubling is the pattern's one spelling of a literal brace: a lambda's own pair is not
        // a `{key}` placeholder. The sentinels stand in for the braces here, so the walk below
        // runs exactly as it always ran for every pattern without them — no placeholder body
        // ever sees a doubled pair, and the collapse-back is fill time's last step.
        val spelled: String = pattern.replace("{{", ESCAPED_OPEN).replace("}}", ESCAPED_CLOSE)
        val filled: StringBuilder = StringBuilder()
        val symbols: MutableList<KotlinSymbol> = mutableListOf()
        var index: Int = 0
        while (index < spelled.length) {
            val open: Int = spelled.indexOf('{', index)
            if (open < 0) {
                filled.append(spelled.substring(index))
                break
            }
            val close: Int = spelled.indexOf('}', open)
            if (close < 0) {
                filled.append(spelled.substring(index))
                break
            }
            filled.append(spelled.substring(index, open))
            val raw: String = spelled.substring(open + 1, close)
            val key: PropertyKey = try {
                PropertyKey(raw)
            } catch (_: IllegalArgumentException) {
                refuse(DiagnosticCodes.CodegenStrategyUnsupported, node, "Bad pattern key '{$raw}'")
                return null
            }
            val prop: ResolvedProp? = values[key]
            if (prop == null) {
                refuse(DiagnosticCodes.CodegenStrategyUnsupported, node, "Pattern key '{$raw}' is absent")
                return null
            }
            val value: KtExpr? = valueOf(prop, declared, node, entries)
            if (value == null) return null
            // A pattern is text and the value is spliced into it, so only a literal fills one: a
            // computed read has no spelling here, and §16.2's symbols are references, not text.
            if (value !is KtExpr.Literal) {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    node,
                    "Pattern key '{$raw}' holds a computed value, and a pattern is text",
                )
                return null
            }
            filled.append(value.text)
            symbols.addAll(value.imports)
            index = close + 1
        }
        return filled.toString().replace(ESCAPED_OPEN, "{").replace(ESCAPED_CLOSE, "}") to symbols
    }

    /**
     * A property's value as a Kotlin expression, or a refusal.
     *
     * A computed value is §10.5's codegen column: the checked expression, spelled by [ExprEmitter]
     * against the [StateRead] for the site the read appears in. A constant emits exactly as it
     * did before either arm existed, which is what keeps a document with no computed property
     * byte-identical.
     *
     * A constant token is the one place [LiteralPrinter] is handed anything but the value, and
     * it is handed it from [ResolvedProp.token]: pass 7 resolved that token against the selected
     * theme and attached what it decided, so this generator never re-derives it — it only has to
     * carry it one call deeper, plus the theme to read a document-owned value out of.
     */
    private fun valueOf(
        prop: ResolvedProp,
        declared: List<PropertySpec<*>>,
        node: ResolvedNode,
        entries: Map<String, KotlinSymbol> = emptyMap(),
    ): KtExpr? {
        val constant: Value = when (val stored = prop.value) {
            is PropertyValue.Computed -> return computedOf(prop)
            is PropertyValue.Const -> stored.value
        }
        if (constant is Value.Enum) return enumLiteral(constant.entry, declared, prop.key, node, entries)
        if (constant is Value.Plural) return pluralValue(constant, node)
        // An empty list literal has no element to infer from, and what surrounds it may give
        // it no type either (`items(listOf())` in a lazy slot is the fuzz batch's shape): the
        // declared property type is the only spelling of the element, so an empty list spells
        // `listOf<Element>()` whenever the property declares one.
        if (constant is Value.ListOf && constant.items.isEmpty()) {
            val declaredElement: TypeRef? = (declared.firstOrNull { it.key == prop.key }?.type as? TypeRef.ListOf)?.element
            if (declaredElement != null) {
                return when (val spelling = KotlinTypes.spellingFor(declaredElement)) {
                    is TypeSpelling.Spelled -> KtExpr.Call(
                        callee = KtExpr.TypeApplication(
                            KtExpr.Ref(KtSymbolRef(KotlinSymbol("kotlin.collections", "listOf"))),
                            listOf(spelling.expr),
                        ),
                        args = emptyList(),
                    )
                    is TypeSpelling.Unspelled -> {
                        refuse(
                            DiagnosticCodes.CodegenNoTypeSpelling,
                            node,
                            "An empty list of '" + declaredElement.serialTag + "' has no spelling: " + spelling.reason,
                        )
                        null
                    }
                }
            }
        }
        // Null for everything that is not a token, and refused for a token whose provenance is
        // gone: pass 7 attaches one to every constant token, so a null here is a lost record
        // rather than a document fault, and the printer answers a token with no provenance by
        // emitting nothing rather than by assuming it is Material's.
        val provenance: ResolvedToken? = prop.token
        if (constant is Value.Token && provenance == null) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Token '" + constant.name + "' carries no resolved provenance, and pass 7 " +
                    "attaches one to every token a document uses",
            )
            return null
        }
        val literal = LiteralPrinter.emit(
            constant,
            provenance,
            theme,
            themePackage = themePackage(options.basePackage),
        )
        if (literal == null) {
            // A colour or shape token reaches here only when the selected theme declares no
            // role by its name, so the emitted theme has nothing to read for it. The kinds
            // without a literal keep the flat class wording.
            val message: String = when (constant) {
                is Value.Token -> when (constant.kind) {
                    TokenKind.Color ->
                        "Token '" + constant.name + "' has no spelling: the selected theme " +
                            "declares no colour role by that name for the emitted theme to read"
                    TokenKind.Shape ->
                        "Token '" + constant.name + "' has no spelling: the selected theme " +
                            "declares no shape role by that name for the emitted theme to read"
                    else -> "Value kind emits nothing yet"
                }
                else -> "Value kind emits nothing yet"
            }
            refuse(DiagnosticCodes.CodegenStrategyUnsupported, node, message)
            return null
        }
        return KtExpr.Literal(literal.text, literal.symbols)
    }

    /**
     * A counted plural as `pluralStringResource(Res.plural.<name>, count, count)`.
     *
     * The count travels twice because compose-resources substitutes `%d` placeholders from
     * the format arguments after the quantity: once to choose the form, once to print it.
     */
    private fun pluralValue(plural: Value.Plural, node: ResolvedNode): KtExpr? {
        val resPackage: String = options.resources.resPackage ?: run {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Plural '" + plural.id + "' emits a resource reference and no resources " +
                    "package is configured",
            )
            return null
        }
        val decl: dev.rotalex.lutter.model.doc.ResourceDecl = resources[ResourceId(plural.id)] ?: run {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Plural '" + plural.id + "' references a resource the document does not declare",
            )
            return null
        }
        if (decl.kind != dev.rotalex.lutter.model.doc.ResourceKind.Plural) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Plural '" + plural.id + "' is a " + decl.kind.name + " resource, not a plural",
            )
            return null
        }
        val name: String = decl.name
        if (!name.matches(Regex("[A-Za-z][A-Za-z0-9_]*"))) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Resource '" + plural.id + "' has a name that is not a Kotlin identifier: '" + name + "'",
            )
            return null
        }
        return KtExpr.Snippet(
            "pluralStringResource(Res.plurals." + name + ", " + plural.count + ", " + plural.count + ")",
            listOf(
                KotlinSymbol(resPackage, "Res"),
                KotlinSymbol(resPackage, name),
                KotlinSymbol("org.jetbrains.compose.resources", "pluralStringResource"),
            ),
        )
    }

    /**
     * A computed value as its checked expression, read the way a screen reads state.
     *
     * Both nulls are breaches rather than findings, and §16.7 is why: pass 5 typechecks every
     * computed value, pass 7 attaches what it produced, and pass 7 runs only over a document no
     * pass has errored on. A `Computed` reaching here without one is a lost record.
     */
    private fun computedOf(prop: ResolvedProp): KtExpr {
        // `checkNotNull` would answer a plain IllegalStateException, and §16.7 reserves this
        // throw for CodegenBug so a caller can tell a breach from a domain refusal.
        val key: String = prop.key.value
        val typed: TypedExpr = prop.typed ?: throw CodegenBug(
            "Computed property '" + key + "' carries no checked expression; " +
                "pass 5 refused an unchecked one",
        )
        val emitter: ExprEmitter = expressions ?: throw CodegenBug(
            "Computed property '" + key + "' reached emission with no reader",
        )
        return emitter.emit(typed)
    }

    // PLAN §16.6: an enum entry emits `EnumEntrySpec.kotlin`, which is the only place the symbol
    // is known. Text rather than a reference, because a filled pattern is text as well. An
    // enclosing scope that narrows the axis declares its own symbol for the entry and wins.
    private fun enumLiteral(
        entry: String,
        declared: List<PropertySpec<*>>,
        key: PropertyKey,
        node: ResolvedNode,
        entries: Map<String, KotlinSymbol>,
    ): KtExpr.Literal? {
        val id: TypeId? = enumIdOf(declared.firstOrNull { it.key == key }?.type)
        val symbol: KotlinSymbol? = entries[entry] ?: id?.let { typeId ->
            enumEntries(typeId).firstOrNull { it.name == entry }?.kotlin
        }
        if (symbol == null) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Enum entry '" + entry + "' has no registered symbol",
            )
            return null
        }
        // A member-qualified name splits in two: the owner is what the import names.
        val owner: KotlinSymbol = KotlinSymbol(symbol.packageName, symbol.name.substringBeforeLast('.'))
        return KtExpr.Literal(symbol.name, listOf(owner))
    }

    // A `Value.Enum` carries no type id: the property's declared type is where it lives, through
    // a nullable wrapper when the property is one.
    private fun enumIdOf(declared: TypeRef?): TypeId? {
        val inner: TypeRef? = (declared as? TypeRef.Nullable)?.inner ?: declared
        return (inner as? TypeRef.Enum)?.id
    }

    // The enum spec behind a type id. The types registry is generic over the assembly's own type
    // slot, so this reads it as a downcast: an assembly binding a stub there gets no entries and
    // the entry refuses rather than emitting an unqualified name.
    @Suppress("UNCHECKED_CAST")
    private fun enumEntries(id: TypeId): List<EnumEntrySpec> =
        (schema.types[id] as? EnumTypeSpec)?.entries ?: emptyList()

    /**
     * One `EventBinding` as the lambda its Compose parameter receives.
     *
     * The three fields are three different facts and the sequence is the join: `event` selects it
     * out of [ResolvedNode.events], `lambdaParams` names the lambda's own parameters, and `param`
     * names the parameter it is written as.
     *
     * A binding whose event the node carries no sequence for emits an empty lambda rather than
     * refusing. That is what the runtime draws for the same absence: the renderer binds the
     * parameter unconditionally — `ButtonRenderer` passes
     * `onClick = { scope.Dispatch(node, ON_CLICK) }` whether the document wrote a handler or not —
     * and `Dispatch` answers a node holding nothing for the event by running nothing, so a
     * missing handler is a *running* no-op. `{}` is that no-op spelled, and a handler parameter
     * has no default to omit it with: a call without it would not compile.
     */
    private fun eventLambda(binding: EventBinding, node: ResolvedNode): KtExpr.Lambda? {
        val emitter: ActionEmitter = actionEmitter() ?: return null
        val sequence: ActionSequence = node.events[binding.event]
            ?: return KtExpr.Lambda(binding.lambdaParams, emptyList())
        val at: DiagnosticLocation = DiagnosticLocation(nodeId = node.id, event = binding.event)
        // A refused step recorded the finding itself, so the null here adds nothing of its own.
        // Here is where the two member layers one app-scope read arrives in meet: the read the
        // argument-bound [StateRead] answered and the document's own member over the same
        // reference. What the document re-spelled once and the read spelled once is one field,
        // so [collapseAppStateRead] drops the second layer before the lambda is built, and a
        // body with no doubled shape is rebuilt equal to itself.
        val body: List<KtStmt> = emitter.emit(sequence, at) ?: return null
        return KtExpr.Lambda(binding.lambdaParams, collapseAppStateRead(body))
    }

    /**
     * One `SlotBinding` as the lambda its Compose parameter receives.
     *
     * The slot's own scopes go in front: a row inside a box is aligned by the row. Children
     * emit in document order, one statement each, and a refusal anywhere in the list keeps the
     * whole slot null.
     *
     * An iterating slot wraps that body once: the source property emits as the `items(...)`
     * argument and the children become the content lambda's body, whose parameter is the slot's
     * [dev.rotalex.lutter.schema.component.IterationSpec.itemName] — the name [ExprEmitter]
     * spells for an item read. The source emits through [valueOf], so a computed list binds
     * exactly like any other computed property and a constant list spells as the literal its
     * elements answer. A source the node never wrote refuses rather than emitting an empty
     * frame, because the renderer would draw no children and codegen must not turn a silent
     * document into silent output.
     */
    private fun slotLambda(
        binding: SlotBinding,
        node: ResolvedNode,
        spec: ComponentSpec,
        scopes: List<ScopeId>,
    ): KtExpr.Lambda? {
        if (binding.receiver != null) {
            refuse(DiagnosticCodes.CodegenStrategyUnsupported, node, "Scoped slots emit nothing yet")
            return null
        }
        val slot = spec.slots.firstOrNull { it.name == binding.slot }
        val children: List<ResolvedNode> = node.slots[binding.slot] ?: emptyList()
        // The slot's own scopes go in front: a row inside a box is aligned by the row.
        val provided: Set<ScopeId> = slot?.provides ?: emptySet()
        val inner: List<ScopeId> = provided.toList() + scopes
        val body: MutableList<KtStmt> = mutableListOf()
        for (child in children) {
            val call: KtExpr = emitNode(child, false, inner) ?: return null
            body += guardedStatement(child, call) ?: KtStmt.Expr(call)
        }
        val iteration: IterationSpec? = slot?.iteration
        val core: List<KtStmt> = if (iteration == null) {
            body
        } else {
            val written: ResolvedProp = node.props[iteration.source] ?: run {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    node,
                    "Slot '" + binding.slot.value + "' iterates '" + iteration.source.value +
                        "', which the node never wrote",
                )
                return null
            }
            val source: KtExpr = valueOf(written, spec.properties, node) ?: return null
            // `items(list)` is an extension, not the `items(count)` member, so the callee is a
            // library reference: the import is what makes the extension the applicable candidate.
            val frame: KtExpr.Call = KtExpr.Call(
                callee = KtExpr.Ref(KtSymbolRef(LazyItems)),
                args = listOf(KtArg(null, source)),
                trailing = KtExpr.Lambda(listOf(iteration.itemName), body),
            )
            listOf(KtStmt.Expr(frame))
        }
        return KtExpr.Lambda(emptyList(), wrapSlotSelection(core, node, binding.slot))
    }

    /**
     * [root] under the document theme wrapper when the theme earns the theme files.
     *
     * At the screen root rather than AppRoot: the screens are the units hosts and tests
     * compose, and a wrapper they bypass would be a theme only the full app ever saw.
     */
    private fun wrapTheme(root: KtExpr): KtExpr =
        if (!emitsTheme(theme)) {
            root
        } else {
            KtExpr.Call(
                KtExpr.Ref(
                    KtSymbolRef(KotlinSymbol(themePackage(options.basePackage), "AppTheme")),
                ),
                emptyList(),
                KtExpr.Lambda(emptyList(), listOf(KtStmt.Expr(root))),
            )
        }

    /** [root] under a width branch when the document declares breakpoints, else [root] itself. */
    private fun wrapBreakpoints(root: KtExpr): KtExpr =
        if (breakpoints == null) {
            root
        } else {
            KtExpr.Call(
                callee = KtExpr.Ref(KtSymbolRef(BoxWithConstraints)),
                args = emptyList(),
                trailing = KtExpr.Lambda(emptyList(), listOf(KtStmt.Expr(root))),
            )
        }

    /**
     * The received width inside `[loDp], [hiDp])`, the condition one width range reads.
     *
     * The receiver is explicit because the conditions land inside slot lambdas nested under
     * other scopes (a `ColumnScope`, a `Scaffold` slot), where an implicit `maxWidth` no
     * longer resolves to the `BoxWithConstraints` that answered the width.
     */
    private fun widthRange(loDp: Int, hiDp: Int?): KtExpr {
        val text: String = when {
            loDp == 0 && hiDp != null -> "this@BoxWithConstraints.maxWidth < $hiDp.dp"
            hiDp == null -> "this@BoxWithConstraints.maxWidth >= $loDp.dp"
            else -> "this@BoxWithConstraints.maxWidth >= $loDp.dp && this@BoxWithConstraints.maxWidth < $hiDp.dp"
        }
        return KtExpr.Snippet(text, listOf(KotlinSymbol("androidx.compose.ui.unit", "dp")))
    }

    /**
     * [core] guarded by the width ranges where [slot] of [node] renders, or [core] itself when
     * no row selects slots for this node (the byte-identical path for breakpoint-free trees).
     */
    private fun wrapSlotSelection(core: List<KtStmt>, node: ResolvedNode, slot: SlotName): List<KtStmt> {
        val set: BreakpointSet = breakpoints ?: return core
        if (set.rows.none { node.id in it.slotSelections }) return core
        val bounds: List<Int> = (listOf(0) + set.rows.map { it.minWidthDp }).distinct().sorted()
        val ranges = mutableListOf<Pair<Int, Int?>>()
        for (index in bounds.indices) {
            val lo: Int = bounds[index]
            val selection: Set<SlotName>? = set.slotSelection(node.id, lo)
            if (selection != null && slot !in selection) continue
            val hi: Int? = bounds.getOrNull(index + 1)
            val last: Pair<Int, Int?>? = ranges.lastOrNull()
            if (last != null && last.second == lo) {
                ranges[ranges.lastIndex] = last.first to hi
            } else {
                ranges += lo to hi
            }
        }
        if (ranges.size == 1 && ranges[0].first == 0 && ranges[0].second == null) return core
        return ranges.map { (lo, hi) -> KtStmt.If(widthRange(lo, hi), core) }
    }

    /**
     * [base] under the breakpoint overrides for [key] of [node], outermost row first,
     * or [base] itself when no row overrides it. Only the Direct arm reaches here.
     */
    private fun withOverrides(
        binding: ParamBinding,
        spec: ComponentSpec,
        node: ResolvedNode,
        key: PropertyKey,
        base: KtExpr,
    ): KtExpr? {
        val set: BreakpointSet = breakpoints ?: return base
        var expr: KtExpr = base
        for (row in set.rows.sortedBy { it.minWidthDp }) {
            val override: PropertyValue = row.propertyOverrides[node.id]?.get(key) ?: continue
            val value: Value = (override as? PropertyValue.Const)?.value ?: run {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    node,
                    "Param '" + binding.param + "' override from breakpoint row " + row.breakpointClass.name +
                        " is not a constant",
                )
                return null
            }
            val overrideExpr: KtExpr = if (value is Value.Ref && value.kind == RefKind.Resource) {
                resourceValue(binding, node, value) ?: return null
            } else if (value is Value.Token) {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    node,
                    "Param '" + binding.param + "' override from breakpoint row " + row.breakpointClass.name +
                        " is a token, which generated code cannot spell yet",
                )
                return null
            } else {
                valueOf(ResolvedProp(key, override, PropOrigin.Specified, null), spec.properties, node) ?: return null
            }
            expr = KtExpr.IfElse(widthRange(row.minWidthDp, null), overrideExpr, expr)
        }
        return expr
    }

    /**
     * A guarded call becomes an `if` statement, not a parameter: Compose's windows (`Dialog`,
     * `ModalBottomSheet`) render by conditional composition, so the emitted screen composes the
     * call only while the guard's read holds. The guard names a property, not a call source:
     * the valueful rule applies first — a `Value.Null` arrival renders nothing, the same
     * reading the kept parameters make — and the condition is the value itself, whatever kind
     * it is. A node whose spec binds no guard answers `null`, and so does everything else the
     * wrap does not apply to: the caller falls through to the plain statement.
     */
    private fun guardedStatement(node: ResolvedNode, call: KtExpr): KtStmt? {
        val spec: ComponentSpec = schema.components[node.type] ?: return null
        val binding: CodegenBinding.ComposeCall = spec.codegen as? CodegenBinding.ComposeCall ?: return null
        val guard: PropertyKey = binding.guard ?: return null
        if (!valueful(node, guard)) return null
        val prop: ResolvedProp = checkNotNull(node.props[guard]) {
            "Valueful guard '${guard.value}' left the node"
        }
        val cond: KtExpr = valueOf(prop, spec.properties, node) ?: return null
        return KtStmt.If(cond, listOf(KtStmt.Expr(call)))
    }

    // Roots thread the caller's modifier; leaves start from `Modifier`. A chain that answers
    // empty (root) stays the caller's `modifier` parameter; an empty chain anywhere else omits
    // the argument, the defaulted parameter reading as the untouched `Modifier`. A callee whose
    // modifier parameter takes no default ([required]) still spells the untouched `Modifier`
    // base for an empty or all-dropped chain — the same fallback the document-instance path
    // spells — while a refusal above it keeps the `null`.
    private fun modifierArg(
        param: String?,
        node: ResolvedNode,
        isRoot: Boolean,
        scopes: List<ScopeId>,
        required: Boolean = false,
    ): KtArg? {
        val calls: MutableList<KtExpr> = mutableListOf()
        for (entry in node.modifiers) {
            when (val frag: ModifierFrag = emitModifier(entry, node, scopes) ?: return null) {
                is ModifierFrag.Written -> calls += frag.expr
                ModifierFrag.Dropped -> {}
            }
        }
        semanticsSegment(node)?.let { calls += it }
        if (param == null) {
            if (calls.isEmpty()) return null
            refuse(DiagnosticCodes.CodegenStrategyUnsupported, node, "Modifiers without a parameter")
            return null
        }
        if (isRoot && calls.isEmpty()) return KtArg(param, KtExpr.Name("modifier"))
        if (calls.isEmpty()) {
            return if (required) KtArg(param, KtExpr.Ref(KtSymbolRef(modifierType))) else null
        }
        val root: KtExpr = if (isRoot) KtExpr.Name("modifier") else KtExpr.Ref(KtSymbolRef(modifierType))
        return KtArg(param, KtExpr.Chain(root, calls))
    }

    /**
     * One modifier entry's per-shape answer: the chained call it writes, or a drop.
     *
     * [Dropped] is the answer the appliers give a modifier nothing applies: an argument the
     * renderers read as absent (`Value.Null`, which the fuzz batch mints on nullable Dp
     * properties) leaves the whole entry out of the chain rather than carrying `null` into a
     * `Dp` parameter, the same fall-through `PaddingApplier` and the size family spell with
     * `?: return modifier`. A case list whose every shape fails the null-aware walk drops the
     * entry for the same reason — an unmatched case once refused the document, which turned a
     * generated file into a refusal for what the runtime treats as an untouched modifier.
     */
    private sealed class ModifierFrag {
        class Written(val expr: KtExpr) : ModifierFrag()

        object Dropped : ModifierFrag()
    }

    private fun emitModifier(entry: ResolvedModifier, node: ResolvedNode, scopes: List<ScopeId>): ModifierFrag? {
        val spec: ModifierSpec? = schema.modifiers[entry.type]
        if (spec == null) {
            refuse(DiagnosticCodes.CodegenNoBinding, node, "No spec for '${entry.type}'")
            return null
        }
        val emit = spec.emit
        // The nearest open scope narrows an enum argument, and a modifier that needs one refuses
        // outside every scope it declares: there is no receiver to emit the call against.
        val scope: ScopeId? = scopes.firstOrNull { it in emit.scopeEntries }
        if (emit.scopeEntries.isNotEmpty() && scope == null) {
            refuse(
                DiagnosticCodes.CodegenStrategyUnsupported,
                node,
                "Modifier '" + entry.type + "' has no enclosing scope to read through",
            )
            return null
        }
        val entries: Map<String, KotlinSymbol> = scope?.let { emit.scopeEntries.getValue(it) } ?: emptyMap()
        if (emit.cases.isEmpty()) {
            // A modifier with no cases reads its arguments bare, and any argument that is a
            // `Value.Null` the renderer would fall through makes the applier leave the entry
            // out — `?: return modifier` over the whole apply. Spell the drop before the value
            // walk, so no argument ever splices a null into a typed parameter.
            if (entry.args.values.any { !carriesValue(it) }) return ModifierFrag.Dropped
            val args: MutableList<KtArg> = mutableListOf()
            for (key in entry.args.keys.sortedBy { it.value }) {
                val prop: ResolvedProp = checkNotNull(entry.args[key]) {
                    "Present modifier arg '${key.value}' left the entry"
                }
                args += KtArg(key.value, valueOf(prop, spec.params, node, entries) ?: return null)
            }
            // A scope member's name resolves through the receiver, so it is not an import.
            return ModifierFrag.Written(KtCall(emit.function, args, imported = !emit.scopeMember))
        }
        // First declared case whose keys the entry carries with values, so the order a spec
        // writes is the precedence it means: `padding`'s `all` wins when a document also names
        // an axis. A null-valued key does not count as carried, which walks an entry with a
        // null axis onto the per-axis shape the applier's `?: 0f` fallback reads.
        val match: EmitCase? = emit.cases.firstOrNull { cased ->
            cased.whenPresent.all { key -> entry.args[key]?.let { carriesValue(it) } == true }
        }
        if (match == null) return ModifierFrag.Dropped
        val filled = fillPattern(match.pattern, entry.args, spec.params, node, entries) ?: return null
        // The pattern spells the whole call, so the chained function is an import of its own
        // unless it is a scope member, whose name the parent content lambda already resolves.
        val imported: List<KotlinSymbol> = if (emit.scopeMember) emptyList() else listOf(emit.function)
        return ModifierFrag.Written(KtExpr.Snippet(filled.first, imported + match.imports + filled.second))
    }

    /**
     * The one semantics segment for the accessibility props [node] authors, or null.
     *
     * Only Specified-origin props count, so a default-filled role never grows a segment the
     * author did not ask for — and a breakpoint override, synthesized as Specified, does.
     * Focus order has no numeric semantics API (traversal is FocusRequester-based), so it
     * travels as a custom property instead of pretending to steer focus.
     */
    private fun semanticsSegment(node: ResolvedNode): KtExpr? {
        fun authored(key: PropertyKey): ResolvedProp? =
            node.props[key]?.takeIf { it.origin == PropOrigin.Specified }

        val label: ResolvedProp? = authored(A11yPropertyKeys.Label)
        val role: ResolvedProp? = authored(A11yPropertyKeys.Role)
        val hidden: ResolvedProp? = authored(A11yPropertyKeys.Hidden)
        val focusOrder: ResolvedProp? = authored(A11yPropertyKeys.FocusOrder)
        if (label == null && role == null && hidden == null && focusOrder == null) return null
        val spec: ComponentSpec = schema.components[node.type] ?: return null
        val stmts: MutableList<KtStmt> = mutableListOf()
        if (label != null) {
            val expr: KtExpr = valueOf(label, spec.properties, node) ?: return null
            stmts += KtStmt.Assign(
                KtExpr.Snippet("contentDescription", listOf(ContentDescriptionSymbol)),
                expr,
            )
        }
        if (role != null) {
            val name: String = ((role.value as? PropertyValue.Const)?.value as? Value.Str)?.v ?: run {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    node,
                    "Accessibility role must be a constant name",
                )
                return null
            }
            if (name !in RoleNames) {
                refuse(
                    DiagnosticCodes.CodegenStrategyUnsupported,
                    node,
                    "Accessibility role '" + name + "' is not a Compose Role",
                )
                return null
            }
            stmts += KtStmt.Assign(
                KtExpr.Snippet("role", listOf(RolePropertySymbol)),
                KtExpr.Snippet("Role." + name, listOf(RoleSymbol)),
            )
        }
        if (hidden != null) {
            when (val held: Value? = (hidden.value as? PropertyValue.Const)?.value) {
                is Value.Bool -> if (held.v) {
                    stmts += KtStmt.Expr(
                        KtExpr.Call(
                            KtExpr.Snippet(
                                "hideFromAccessibility",
                                listOf(HideFromAccessibilitySymbol),
                            ),
                            emptyList(),
                        ),
                    )
                }
                else -> {
                    refuse(
                        DiagnosticCodes.CodegenStrategyUnsupported,
                        node,
                        "Accessibility hidden must be a constant",
                    )
                    return null
                }
            }
        }
        if (focusOrder != null) {
            val expr: KtExpr = valueOf(focusOrder, spec.properties, node) ?: return null
            stmts += KtStmt.Expr(
                KtExpr.Call(
                    KtExpr.Name("set"),
                    listOf(
                        KtArg(
                            null,
                            KtExpr.Call(
                                KtExpr.Ref(KtSymbolRef(SemanticsPropertyKeySymbol)),
                                listOf(KtArg(null, KtExpr.Literal("\"lutterFocusOrder\""))),
                            ),
                        ),
                        KtArg(null, expr),
                    ),
                ),
            )
        }
        if (stmts.isEmpty()) return null
        return KtExpr.Call(
            KtExpr.Ref(KtSymbolRef(SemanticsSymbol)),
            emptyList(),
            KtExpr.Lambda(emptyList(), stmts),
        )
    }

    /** True when [prop]'s value would emit as something, never as the `null` the printer spells. */
    private fun carriesValue(prop: ResolvedProp): Boolean = when (val stored = prop.value) {
        is PropertyValue.Computed -> true
        is PropertyValue.Const -> stored.value != Value.Null
    }

    private fun refuse(code: DiagnosticCode, node: ResolvedNode, message: String): Unit {
        diagnostics += Diagnostic(
            Severity.Error,
            code,
            DiagnosticLocation(nodeId = node.id),
            message + " at '" + node.id + "'",
        )
    }

    /**
     * The same refusal for a fault about the document rather than about one node.
     *
     * A file with no node of its own — `App.kt`, `Navigation.kt` — has nowhere to point, so the
     * location is the caller's and the message stands on its own without a node to name.
     */
    private fun refuse(code: DiagnosticCode, at: DiagnosticLocation, message: String): Unit {
        diagnostics += Diagnostic(Severity.Error, code, at, message)
    }

    private class KeptParam(val binding: ParamBinding, val present: List<PropertyKey>)
}

/** The `androidx.compose.ui.semantics.Role` members an authored role name may spell. */
private val RoleNames: Set<String> = setOf(
    "Button",
    "Checkbox",
    "DropdownList",
    "Image",
    "RadioButton",
    "Switch",
    "Tab",
)

