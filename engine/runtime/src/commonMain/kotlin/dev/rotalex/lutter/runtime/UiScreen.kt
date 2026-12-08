package dev.rotalex.lutter.runtime

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.analysis.resolved.ResolvedProp
import dev.rotalex.lutter.analysis.resolved.ResolvedPage
import dev.rotalex.lutter.analysis.resolved.PropOrigin
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.analysis.resolved.ResolvedTheme
import dev.rotalex.lutter.analysis.resolved.materialRoleOf
import dev.rotalex.lutter.interpreter.EvalScope
import dev.rotalex.lutter.interpreter.ItemScope
import dev.rotalex.lutter.interpreter.RuntimeDiagnostic
import dev.rotalex.lutter.interpreter.action.ActionEnv
import dev.rotalex.lutter.interpreter.constantOrNull
import dev.rotalex.lutter.interpreter.env.Destination
import dev.rotalex.lutter.interpreter.eval.Evaluator
import dev.rotalex.lutter.model.doc.TextStyleSpec
import dev.rotalex.lutter.model.doc.BreakpointClass
import dev.rotalex.lutter.model.doc.BreakpointSet
import dev.rotalex.lutter.model.doc.BreakpointRow
import dev.rotalex.lutter.model.doc.ThemeDecl
import dev.rotalex.lutter.model.doc.TokenName
import dev.rotalex.lutter.model.expr.TypedExpr
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.A11yPropertyKeys
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.ParamName
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.schema.component.PropertySpec
import dev.rotalex.lutter.schema.kind.ValueKinds
import dev.rotalex.lutter.schema.overlay.documentDeclIdOf
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * The application root: the page [environment]'s navigator is on, with the arguments it was
 * opened with.
 *
 * [UiScreen] renders the page the caller names, which is what a preview or a single page wants
 * and what an application cannot use: a caller that names one page never reads the navigator,
 * so nothing subscribes it and the composition stays on a page the document already left.
 * Reading [Destination.page] here is what re-renders the destination instead, and it is the
 * whole of what this adds — a host that renders one fixed page still calls [UiScreen].
 */
@Composable
public fun UiApp(
    runtime: UiRuntime,
    document: ResolvedDocument,
    environment: RuntimeEnvironment,
    modifier: Modifier = Modifier,
): Unit {
    val destination: Destination = environment.navigator.current
    val breakpoints: BreakpointSet? = document.breakpoints
    if (breakpoints == null) {
        UiScreen(runtime, document, destination.page, environment, destination.args, modifier)
    } else {
        AdaptiveChrome(runtime, document, environment, destination, breakpoints, modifier)
    }
}

/**
 * The destination under its width chrome: a rail beside the content from the expanded row up,
 * a bar below it — the runtime twin of the generated app root's chrome, gated on the same
 * declared set so a document without breakpoints renders with no chrome at all.
 */
@Composable
private fun AdaptiveChrome(
    runtime: UiRuntime,
    document: ResolvedDocument,
    environment: RuntimeEnvironment,
    destination: Destination,
    breakpoints: BreakpointSet,
    modifier: Modifier,
): Unit {
    val pages: List<ResolvedPage> =
        document.pages.entries.sortedBy { it.key.value }.map { it.value }
    val threshold: Int = breakpoints.rows
        .firstOrNull { it.breakpointClass == BreakpointClass.Expanded }
        ?.minWidthDp ?: BreakpointClass.Expanded.defaultMinWidthDp
    BoxWithConstraints(modifier) {
        val content: @Composable () -> Unit = {
            UiScreen(runtime, document, destination.page, environment, destination.args)
        }
        val forcedWidth: Int? = environment.forcedWidthDp
        val wide: Boolean = if (forcedWidth != null) {
            forcedWidth >= threshold
        } else {
            maxWidth >= threshold.dp
        }
        if (wide) {
            Row {
                NavigationRail(Modifier.testTag("nav-rail")) {
                    for (page in pages) {
                        NavigationRailItem(
                            selected = destination.page == page.id,
                            onClick = { environment.navigator.navigate(page.id, emptyMap()) },
                            icon = {},
                            label = { Text(page.name) },
                        )
                    }
                }
                Box(Modifier.weight(1f)) { content() }
            }
        } else {
            Column {
                Box(Modifier.weight(1f)) { content() }
                NavigationBar(Modifier.testTag("nav-bar")) {
                    for (page in pages) {
                        NavigationBarItem(
                            selected = destination.page == page.id,
                            onClick = { environment.navigator.navigate(page.id, emptyMap()) },
                            icon = {},
                            label = { Text(page.name) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The screen: resolves [page], then renders its root through the registry.
 *
 * Unknown pages report a diagnostic and render nothing. [args] binds the page's params, which
 * §12.1 makes a scope apart from the page's own state: a `RefTarget.Param` resolves here and a
 * `RefTarget.State` does not, so the two never shadow one another.
 *
 * The page's store and the read scope are built outside the `Box` so every renderer in the tree
 * shares them, and so `remember` is keyed on the page rather than on the root node's `key`.
 */
@Composable
public fun UiScreen(
    runtime: UiRuntime,
    document: ResolvedDocument,
    page: PageId,
    environment: RuntimeEnvironment,
    args: Map<ParamName, Value> = emptyMap(),
    modifier: Modifier = Modifier,
): Unit {
    val resolved = document.pages[page]
    if (resolved == null) {
        environment.diagnostics(RuntimeDiagnostic("Unknown page '$page'", null))
        return
    }
    val pageState = rememberPageStateStore(resolved, environment.persistent)
    // App state first and the page's last: the owner-last order pass 5 resolves a `Ref` in.
    val screen = ScreenEvalScope(
        document.appState + resolved.state,
        pageState,
        environment.appState,
        args,
        runtime.evaluator,
    )
    val expressions = ExpressionSource(runtime.evaluator, screen)
    Box(modifier = modifier) {
        val scope = DefaultRenderScope(
            environment = environment,
            theme = DefaultThemeHandle(document.theme),
            runtime = runtime,
            // The page's own scope owns no handle; the ones renderers open are nested inside it.
            handle = null,
            expressions = expressions,
            // Material's press is a plain lambda, so dispatch cannot be composable and needs a
            // scope held here rather than remembered per call.
            coroutines = run {
                // Keyed on the page as well as the dispatcher: navigating reuses this call
                // site with a new page, and the old page's pending sequences must die with it.
                val scope = remember(environment.dispatcher, resolved.id) {
                    CoroutineScope(environment.dispatcher + SupervisorJob())
                }
                DisposableEffect(scope) { onDispose { scope.cancel() } }
                scope
            },
            // §8.4's declarations, lowered by pass 7: an instance renders one of these rather
            // than anything the renderer registry carries.
            declarations = document.components,
            // Named, not a trailing lambda. `DefaultRenderScope` grew `declarations`, `open`,
            // `opened`, `instanceRoot` and `instanceModifier` after `actionEnv`, so a trailing
            // lambda binds to the *last* parameter and this stopped being the argument it reads
            // like. The compiler said "no value passed for 'actionEnv'" and "expected Modifier",
            // which is the same mistake stated twice.
            actionEnv = { eventArgs -> ScreenActionEnv(screen, pageState, environment, eventArgs) },
        )
        key(resolved.root.id) {
            environment.hooks.Decorate(resolved.root) {
                CompositionLocalProvider(
                    LocalLayoutDirection provides layoutDirectionFor(environment.locale),
                ) {
                DocumentTheme(document.theme.theme, environment.darkTheme) {
                    val breakpoints = document.breakpoints
                    if (breakpoints == null) {
                        RenderNode(runtime, resolved.root, scope)
                    } else {
                        BoxWithConstraints {
                            val forced: Int? = environment.forcedWidthDp
                            val row = if (forced != null) {
                                breakpoints.rowFor(forced)
                            } else {
                                breakpoints.rowFor(maxWidth.value.toInt())
                            }
                            RenderNode(runtime, resolved.root, scope.withBreakpointRow(row))
                        }
                    }
                }
                }
            }
        }
    }
}

/**
 * One node through the registry. A miss is a `doc.*` instance (§5.7), not a blank: a document
 * component has no renderer of its own because an instance draws its declaration's body.
 *
 * A type that is neither is a schema type without coverage, which construction already refused;
 * [RenderScope.RenderInstance] reports that rather than hiding it behind an empty column.
 *
 * No recovery around the call itself: Compose forbids try/catch around composable
 * invocations, and a renderer that throws on resolved input is a contract violation
 * analysis already had the chance to catch — not a data condition to report.
 */
@Composable
public fun RenderNode(runtime: UiRuntime, node: ResolvedNode, scope: RenderScope): Unit {
    val renderer = runtime.renderers[node.type]
    if (renderer != null) {
        renderer.Render(node, scope)
        return
    }
    scope.RenderInstance(node)
}

/**
 * §15.3's property evaluation: the evaluator and the scope its reads resolve through.
 *
 * One type rather than two constructor arguments because the two only ever travel together, and
 * one call site — a modifier entry read off a node — has neither. [eval] is the one line that
 * keeps §15.3's spelling in one place.
 */
internal class ExpressionSource(
    private val evaluator: Evaluator,
    private val scope: EvalScope,
) {
    fun eval(typed: TypedExpr): Value = evaluator.eval(typed, scope)

    /**
     * §15.3's row for one effective property: its constant when it has one, the evaluator when
     * it does not. Both the renderers' reads and a component instance's params come through
     * here, because a param is the same question asked of the node that binds it.
     */
    fun valueOf(prop: ResolvedProp): Value {
        val const = prop.value.constantOrNull()
        if (const != null) return const
        val typed = prop.typed ?: throw IllegalStateException(
            "Property '${prop.key}' carries no checked expression; §17.1's pass 5 attaches one " +
                "and a document without it was refused",
        )
        return eval(typed)
    }

    /** The same evaluator with [params] bound on top — one component instance's inputs. */
    fun withParams(params: Map<ParamName, Value>): ExpressionSource =
        ExpressionSource(evaluator, InstanceScope(scope, params))

    /**
     * The same evaluator inside one item frame — an iterating slot's children for one element.
     *
     * The frame is the wrap, not a rebuild: state, params and event arguments are the screen's
     * own answer and only the frame's variable is bound here, which is why [ItemScope] wraps
     * rather than carrying one more map. A render per element costs one wrap, so a list of
     * strings reuses the same [Evaluator] and the reads it already answers.
     */
    fun withItem(name: String, item: Value): ExpressionSource =
        ExpressionSource(evaluator, ItemScope(scope, name, item))
}

/**
 * Reads one node's or one modifier entry's effective props through the shared kind table.
 *
 * A constant is answered before [expressions] is consulted, so a document that resolves today
 * resolves byte for byte as it did. Only a computed value reaches the evaluator — which is the
 * whole of §15.3's property row.
 *
 * [expressions] is null on the modifier path, where §15.3 folds arguments through the appliers
 * and no scope reaches one. A computed argument there is refused by name rather than guessed at.
 */
internal class MapPropertyReader(
    private val props: Map<PropertyKey, ResolvedProp>,
    private val expressions: ExpressionSource?,
    private val overrides: Map<PropertyKey, PropertyValue> = emptyMap(),
) : PropertyReader {
    @Suppress("UNCHECKED_CAST")
    override fun <T> get(spec: PropertySpec<T>): T? {
        val prop: ResolvedProp = overrides[spec.key]
            ?.let { ResolvedProp(spec.key, it, PropOrigin.Specified, null) }
            ?: props[spec.key] ?: return null
        val const = prop.value.constantOrNull()
        val value = if (const != null) {
            const
        } else {
            val source = expressions ?: throw IllegalStateException(
                "Property '${spec.key}' is a modifier argument, and §15.3 gives a modifier applier " +
                    "no scope to evaluate it in",
            )
            source.valueOf(prop)
        }
        val decoded = ValueKinds.kindFor(spec.type).decode(value)
        if (decoded is Value.Token) return TokenName(decoded.name) as T
        return decoded as T
    }
}

/**
 * §14.2's runtime row: a name the document's own theme declares reads that theme, and a `md.*`
 * name reads Material 3.
 *
 * The theme is the document's rather than an ambient one, because §14.2 resolves a token against
 * the *selected* theme and §14.1's runtime column maps `md.*` through `MaterialTheme.*` — the two
 * are one lookup from opposite ends, and this is the end the interpreter has. A document that
 * selects no theme resolves `md.*` to Material's defaults, which is what the second arm answers:
 * `MaterialTheme.typography` falls back to the Material 3 baseline when no `MaterialTheme` sits
 * above it in the composition, so both backends read the same thing with no provider present.
 *
 * [theme] is read for the first time. It was a constructor parameter nothing looked at, so every
 * token drew as `TextStyle.Default` whatever the document declared — which is the half of the
 * disagreement codegen cannot have: analysis had already decided, for each token, whose it was.
 */
internal class DefaultThemeHandle(theme: ResolvedTheme) : ThemeHandle {

    private val selected: ThemeDecl? = theme.theme

    @Composable
    override fun textStyle(name: TokenName): TextStyle {
        val declared: TextStyleSpec? = typographyRole(selected, name)
        if (declared != null) return textStyleOf(declared) ?: TextStyle.Default
        // The *bare* role, not the whole token name: codegen strips the `md.<kind>.` prefix
        // before it writes `MaterialTheme.<group>.<role>`, and handing this table the whole
        // name matched nothing and fell through to `TextStyle.Default` — the two backends
        // drew the same screen at different sizes. Both read `materialRoleOf`, which lives
        // in `:engine:analysis` because both of them may see it and not each other.
        val role: String = materialRoleOf(name.value, "typography") ?: return TextStyle.Default
        return materialTextStyle(role) ?: TextStyle.Default
    }
}

/**
 * The typography role [name] addresses in [theme], or null.
 *
 * The role map is where a typography token is read from, and the brand map cannot answer one:
 * `ThemeDecl.custom` holds a `Value` and no `Value` spells a `TextStyle`. So a name this theme
 * does not declare is Material's by elimination, which is the same question `resolveToken` asks
 * in the other direction and gets the same way — a role the document wrote down is the
 * document's, and the only two answers are those.
 */
internal fun typographyRole(theme: ThemeDecl?, name: TokenName): TextStyleSpec? =
    theme?.typography?.entries?.firstOrNull { it.key.value == name.value }?.value

/**
 * §14.1's typography role as a Compose `TextStyle`, or null when the role declares something this
 * engine does not spell.
 *
 * Four keys, and they are the four a `TextStyle` argument list takes of a document's own: size,
 * line height, letter spacing and colour. The list is closed rather than open because the mirror
 * of it in `LiteralPrinter` is — a key this side silently ignores and that side writes out is two
 * backends disagreeing about a font, and §14.1 says in so many words that no section enumerates
 * the properties, so the vocabulary is the schema's and this is the schema saying which ones.
 *
 * An absent key is the `TextStyle.Default` answer and a key of the wrong kind refuses: they are
 * different facts, and only one of them is the document asking for something unspellable.
 */
internal fun textStyleOf(spec: TextStyleSpec): TextStyle? {
    if (spec.keys.any { it !in textStyleKeys }) return null
    val size: TextUnit = spOf(spec, fontSizeKey) ?: return null
    val lineHeight: TextUnit = spOf(spec, lineHeightKey) ?: return null
    val letterSpacing: TextUnit = spOf(spec, letterSpacingKey) ?: return null
    val color: Color = colorOf(spec) ?: return null
    return TextStyle(
        fontSize = size,
        lineHeight = lineHeight,
        letterSpacing = letterSpacing,
        color = color,
    )
}

// `TextUnit.Unspecified` for an absent key, null for one whose value is not an `sp`.
private fun spOf(spec: TextStyleSpec, key: PropertyKey): TextUnit? {
    val value: Value = spec[key] ?: return TextUnit.Unspecified
    return if (value is Value.Sp) value.v.sp else null
}

// `Color.Unspecified` for an absent key, null for one whose value is not a colour.
private fun colorOf(spec: TextStyleSpec): Color? {
    val value: Value = spec[colorKey] ?: return Color.Unspecified
    return if (value is Value.Color) value.argb.toCompose() else null
}

/**
 * `MaterialTheme.typography.<role>`, or null when Material publishes no role by that name.
 *
 * A `when` over Material 3's fifteen roles because Kotlin has no member-by-name lookup on an
 * object, and the name a document wrote is the only thing available: the token arrives as a
 * `TokenName` because `ThemeHandle` answers names, which is also why this is the one place a
 * token is read rather than resolved into a value the caller carries.
 *
 * `LiteralPrinter.MaterialTextRoles` is the other copy of this vocabulary, checked at generation
 * so a role neither side knows is a located finding rather than a red build in the consumer's
 * tree. They are a pair and the conformance fixture is what holds them together.
 */
@Composable
private fun materialTextStyle(role: String): TextStyle? {
    val typography: Typography = MaterialTheme.typography
    return when (role) {
        "displayLarge" -> typography.displayLarge
        "displayMedium" -> typography.displayMedium
        "displaySmall" -> typography.displaySmall
        "headlineLarge" -> typography.headlineLarge
        "headlineMedium" -> typography.headlineMedium
        "headlineSmall" -> typography.headlineSmall
        "titleLarge" -> typography.titleLarge
        "titleMedium" -> typography.titleMedium
        "titleSmall" -> typography.titleSmall
        "bodyLarge" -> typography.bodyLarge
        "bodyMedium" -> typography.bodyMedium
        "bodySmall" -> typography.bodySmall
        "labelLarge" -> typography.labelLarge
        "labelMedium" -> typography.labelMedium
        "labelSmall" -> typography.labelSmall
        else -> null
    }
}

// `textStyleOf`'s four keys, named because the same four strings are the ones
// `LiteralPrinter` writes as Kotlin parameter names and a fifth key belongs to neither.
private val fontSizeKey: PropertyKey = PropertyKey("fontSize")
private val lineHeightKey: PropertyKey = PropertyKey("lineHeight")
private val letterSpacingKey: PropertyKey = PropertyKey("letterSpacing")
private val colorKey: PropertyKey = PropertyKey("color")
private val textStyleKeys: Set<PropertyKey> = setOf(fontSizeKey, lineHeightKey, letterSpacingKey, colorKey)

/**
 * The scope renderers actually get: reads, fold, keyed slots, handle threading.
 *
 * The fields past [actionEnv] are what §5.7's instantiation needs and nothing else does:
 * [declarations] are the resolved bodies the overlay synthesized specs for, [open] is the
 * instance currently being expanded, and [opened] is the chain of them, which is where an
 * instantiation cycle is caught — pass 1's cycle check walks the node graph, and a `doc.*` body
 * is not a node of the tree that instantiates it.
 */
internal class DefaultRenderScope(
    override val environment: RuntimeEnvironment,
    override val theme: ThemeHandle,
    private val runtime: UiRuntime,
    override val handle: ScopeHandle?,
    private val expressions: ExpressionSource,
    private val coroutines: CoroutineScope,
    private val actionEnv: (Map<String, Value>) -> ActionEnv,
    private val declarations: Map<ComponentDeclId, ResolvedNode> = emptyMap(),
    private val open: OpenInstance? = null,
    private val opened: List<ComponentDeclId> = emptyList(),
    private val instanceRoot: NodeId? = null,
    private val instanceModifier: Modifier = Modifier,
    override val breakpointRow: BreakpointRow? = null,
) : RenderScope {

    /**
     * The handler behind [node]'s [event], run against the page's own scope and store.
     *
     * A node declaring no such event runs nothing. That is the honest answer for a renderer
     * binding a component whose spec declares the event: whether *this* document wrote a handler
     * is the document's business, not a lookup failure.
     */
    override fun Dispatch(node: ResolvedNode, event: EventKey, args: Map<String, Value>) {
        val sequence = node.events[event] ?: return
        coroutines.launch { runtime.runActions(sequence, actionEnv(args), environment) }
    }
    override fun props(node: ResolvedNode): PropertyReader =
        MapPropertyReader(node.props, expressions, breakpointRow?.propertyOverrides?.get(node.id).orEmpty())

    override val instance: ResolvedNode? get() = open?.node

    /**
     * The declaration root's own modifiers, with the instance's in front of them.
     *
     * §5.5 makes composition the whole of a document component, so an instance carries a
     * modifier where a wrapping call would take one and it lands on the body's root rather than
     * on a node the document wrote. The root's own modifiers follow, which is the order the
     * modifier list would have had if the two bodies were one node.
     */
    /**
     * This chain plus the one semantics segment for the accessibility props [node] authors.
     *
     * Specified-origin only, mirroring the generated chain: a default-filled role grows no
     * segment the author did not ask for, and a breakpoint override (synthesized Specified)
     * does. Focus order rides a custom property because Compose has no numeric one.
     */
    private fun Modifier.withA11ySemantics(node: ResolvedNode): Modifier {
        fun authored(key: PropertyKey): Value? =
            (node.props[key]?.takeIf { it.origin == PropOrigin.Specified }?.value as? PropertyValue.Const)?.value

        val label: String? = (authored(A11yPropertyKeys.Label) as? Value.Str)?.v
        val role: Role? = (authored(A11yPropertyKeys.Role) as? Value.Str)?.v?.let { roleNamed(it) }
        val hidden: Boolean = (authored(A11yPropertyKeys.Hidden) as? Value.Bool)?.v == true
        val focusOrder: Int? = (authored(A11yPropertyKeys.FocusOrder) as? Value.Int32)?.v
        if (label == null && role == null && !hidden && focusOrder == null) return this
        return semantics {
            if (label != null) contentDescription = label
            if (role != null) this.role = role
            if (hidden) hideFromAccessibility()
            if (focusOrder != null) set(FocusOrderProperty, focusOrder)
        }
    }

    override fun modifierFor(node: ResolvedNode): Modifier {
        var current: Modifier = if (node.id == instanceRoot) instanceModifier else Modifier
        for (entry in node.modifiers) {
            val applier = runtime.modifiers[entry.type] ?: continue
            current = applier.apply(current, entry.args, ScopeBag(node.scopes, handle))
        }
        current = current.withA11ySemantics(node)
        // The editor's one measurement hook, and the reason it is appended here rather than by
        // wrapping the renderer's output: `Modifier.weight` on a slot child is parent data a `Row`
        // reads from its own child, so an extra `Box` between the two would silently drop it and
        // move the preview's layout. Appending to the node's own chain measures the node's own box
        // and leaves the tree alone.
        //
        // Guarded by identity: `RenderHooks.None` is a no-op, and a host that supplies no hooks
        // must get back the exact `Modifier` it would have got before — `RenderScopeTest` asserts
        // that identity, and it is the contract that keeps the preview byte-identical when a hook
        // is absent.
        val hooks = environment.hooks
        if (hooks !== RenderHooks.None) {
            current = current.onGloballyPositioned { coordinates ->
                hooks.onNodeMeasured(node.id, coordinates.boundsInRoot())
            }
        }
        return current
    }

    @Composable
    override fun RenderSlot(node: ResolvedNode, slot: SlotName): Unit {
        val selection: Set<SlotName>? = breakpointRow?.slotSelections?.get(node.id)
        if (selection != null && slot !in selection) return
        val children = node.slots[slot] ?: return
        for (child in children) {
            key(child.id) {
                environment.hooks.Decorate(child) {
                    RenderNode(runtime, child, copy(handle = handle))
                }
            }
        }
    }

    @Composable
    override fun withScope(handle: ScopeHandle, content: @Composable RenderScope.() -> Unit): Unit =
        content(copy(handle = handle))

    @Composable
    override fun withItem(itemName: String, item: Value, content: @Composable RenderScope.() -> Unit): Unit =
        content(copy(expressions = expressions.withItem(itemName, item)))

    @Composable
    override fun RenderInstance(node: ResolvedNode): Unit {
        val expanded = expand(node) ?: return
        key(node.id) {
            environment.hooks.Decorate(expanded.root) {
                RenderNode(runtime, expanded.root, expanded.scope)
            }
        }
    }

    /**
     * The declaration [node] instantiates and the scope its body reads through, or null with the
     * reason already reported.
     *
     * Split out of [RenderInstance] because everything it decides is a question about the
     * document rather than about Compose: which declaration, whether it exists, whether it is
     * already being drawn, and what its params bind to. Only the last step is composable.
     */
    internal fun expand(node: ResolvedNode): Expanded? {
        val decl = documentDeclIdOf(node.type.value)
        if (decl == null) {
            environment.diagnostics(
                RuntimeDiagnostic("No renderer for '${node.type}' and it names no document component", node.id),
            )
            return null
        }
        val root = declarations[decl]
        if (root == null) {
            environment.diagnostics(RuntimeDiagnostic("Document declares no component '$decl'", node.id))
            return null
        }
        if (decl in opened) {
            // Pass 1's cycle check walks nodes, and a declaration's body is not a node of the
            // tree that instantiates it, so `doc.a` containing an instance of `doc.a` is a tree
            // with no cycle in it and an expansion that never ends.
            environment.diagnostics(
                RuntimeDiagnostic(
                    "Component '${node.type}' instantiates itself: $decl is already open",
                    node.id,
                ),
            )
            return null
        }
        return Expanded(
            root = root,
            scope = copy(
                expressions = expressions.withParams(paramsOf(node)),
                open = OpenInstance(node, decl),
                opened = opened + decl,
                instanceRoot = root.id,
                instanceModifier = modifierFor(node),
            ),
        )
    }

    /** §5.5's params read off the instance's own properties, evaluated where it was written. */
    private fun paramsOf(node: ResolvedNode): Map<ParamName, Value> {
        val params = LinkedHashMap<ParamName, Value>()
        for ((key, prop) in node.props) params[ParamName(key.value)] = expressions.valueOf(prop)
        return params
    }

    private fun copy(
        handle: ScopeHandle? = this.handle,
        expressions: ExpressionSource = this.expressions,
        open: OpenInstance? = this.open,
        opened: List<ComponentDeclId> = this.opened,
        instanceRoot: NodeId? = this.instanceRoot,
        instanceModifier: Modifier = this.instanceModifier,
        breakpointRow: BreakpointRow? = this.breakpointRow,
    ): DefaultRenderScope = DefaultRenderScope(
        environment,
        theme,
        runtime,
        handle,
        expressions,
        coroutines,
        actionEnv,
        declarations,
        open,
        opened,
        instanceRoot,
        instanceModifier,
        breakpointRow,
    )

    /** This scope under [row], for the subtree a width branch renders. */
    internal fun withBreakpointRow(row: BreakpointRow?): DefaultRenderScope = copy(breakpointRow = row)
}

/**
 * One `doc.*` instance being expanded: the node it was written as and the declaration it names.
 *
 * The node rather than its resolved children, because that is what a `core.SlotOutlet` in the
 * body has to reach: §5.5 fills a slot at the call site and draws it in the declaration, so the
 * content lives on the instance and the outlet only knows which slot to ask for.
 */
internal class OpenInstance(
    val node: ResolvedNode,
    val decl: ComponentDeclId,
)

/** What [DefaultRenderScope.expand] resolved: a declaration root and the scope to draw it in. */
internal class Expanded(
    val root: ResolvedNode,
    val scope: DefaultRenderScope,
)

/**
 * Model colour to compose colour. Same packed layout, so a reinterpretation.
 */
public fun ColorArgb.toCompose(): Color = Color(argb)

/**
 * The layout direction [locale] reads in: right-to-left for its RTL languages, else LTR.
 *
 * Decided here, once, from the environment's locale rather than per component: a row
 * mirrors because the language does, and every renderer inherits the one answer.
 */
private fun layoutDirectionFor(locale: String): LayoutDirection {
    val language: String = locale.replace('_', '-').substringBefore('-').lowercase()
    return if (language in RtlLanguages) LayoutDirection.Rtl else LayoutDirection.Ltr
}

private val RtlLanguages: Set<String> = setOf(
    "ar", "fa", "he", "ur", "ps", "sd", "ug", "dv", "yi", "ckb", "nqo", "syr",
)

/**
 * The document's own theme over the host's, §14.2's runtime row.
 *
 * Installed only when the selected theme declares colours, shapes or typography: a
 * theme-less document keeps the host's ambient theme untouched, exactly as it rendered
 * before this wrap existed.
 */
@Composable
private fun DocumentTheme(decl: ThemeDecl?, dark: Boolean, content: @Composable () -> Unit): Unit {
    if (decl == null || (decl.colors.isEmpty() && decl.shapes.isEmpty() && decl.custom.isEmpty())) {
        content()
        return
    }
    val ambientShapes: Shapes = MaterialTheme.shapes
    MaterialTheme(
        colorScheme = colorSchemeOf(decl, dark),
        typography = typographyOf(decl),
        shapes = shapesOf(decl, ambientShapes),
    ) {
        content()
    }
}

/** The scheme [decl] declares over Material's baseline, in the half [dark] selects. */
private fun colorSchemeOf(decl: ThemeDecl, dark: Boolean): ColorScheme {
    val base: ColorScheme = if (dark) darkColorScheme() else lightColorScheme()
    fun picked(role: String, fallback: Color): Color =
        decl.colors.entries.firstOrNull { it.key.value == role }
            ?.let { (if (dark) it.value.dark ?: it.value.light else it.value.light).toCompose() }
            ?: fallback
    return base.copy(
        primary = picked("primary", base.primary),
        onPrimary = picked("onPrimary", base.onPrimary),
        primaryContainer = picked("primaryContainer", base.primaryContainer),
        onPrimaryContainer = picked("onPrimaryContainer", base.onPrimaryContainer),
        inversePrimary = picked("inversePrimary", base.inversePrimary),
        secondary = picked("secondary", base.secondary),
        onSecondary = picked("onSecondary", base.onSecondary),
        secondaryContainer = picked("secondaryContainer", base.secondaryContainer),
        onSecondaryContainer = picked("onSecondaryContainer", base.onSecondaryContainer),
        tertiary = picked("tertiary", base.tertiary),
        onTertiary = picked("onTertiary", base.onTertiary),
        tertiaryContainer = picked("tertiaryContainer", base.tertiaryContainer),
        onTertiaryContainer = picked("onTertiaryContainer", base.onTertiaryContainer),
        background = picked("background", base.background),
        onBackground = picked("onBackground", base.onBackground),
        surface = picked("surface", base.surface),
        onSurface = picked("onSurface", base.onSurface),
        surfaceVariant = picked("surfaceVariant", base.surfaceVariant),
        onSurfaceVariant = picked("onSurfaceVariant", base.onSurfaceVariant),
        surfaceTint = picked("surfaceTint", base.surfaceTint),
        inverseSurface = picked("inverseSurface", base.inverseSurface),
        inverseOnSurface = picked("inverseOnSurface", base.inverseOnSurface),
        error = picked("error", base.error),
        onError = picked("onError", base.onError),
        errorContainer = picked("errorContainer", base.errorContainer),
        onErrorContainer = picked("onErrorContainer", base.onErrorContainer),
        outline = picked("outline", base.outline),
        outlineVariant = picked("outlineVariant", base.outlineVariant),
        scrim = picked("scrim", base.scrim),
        surfaceBright = picked("surfaceBright", base.surfaceBright),
        surfaceContainer = picked("surfaceContainer", base.surfaceContainer),
        surfaceContainerHigh = picked("surfaceContainerHigh", base.surfaceContainerHigh),
        surfaceContainerHighest = picked("surfaceContainerHighest", base.surfaceContainerHighest),
        surfaceContainerLow = picked("surfaceContainerLow", base.surfaceContainerLow),
        surfaceContainerLowest = picked("surfaceContainerLowest", base.surfaceContainerLowest),
        surfaceDim = picked("surfaceDim", base.surfaceDim),
    )
}

/** [decl]'s typography over the ambient one: a declared role wins, the rest stand. */
@Composable
private fun typographyOf(decl: ThemeDecl): Typography {
    val ambient: Typography = MaterialTheme.typography
    fun style(role: String, fallback: TextStyle): TextStyle {
        val spec = decl.typography.entries.firstOrNull { it.key.value == role }?.value ?: return fallback
        return textStyleOf(spec) ?: fallback
    }
    return Typography(
        displayLarge = style("displayLarge", ambient.displayLarge),
        displayMedium = style("displayMedium", ambient.displayMedium),
        displaySmall = style("displaySmall", ambient.displaySmall),
        headlineLarge = style("headlineLarge", ambient.headlineLarge),
        headlineMedium = style("headlineMedium", ambient.headlineMedium),
        headlineSmall = style("headlineSmall", ambient.headlineSmall),
        titleLarge = style("titleLarge", ambient.titleLarge),
        titleMedium = style("titleMedium", ambient.titleMedium),
        titleSmall = style("titleSmall", ambient.titleSmall),
        bodyLarge = style("bodyLarge", ambient.bodyLarge),
        bodyMedium = style("bodyMedium", ambient.bodyMedium),
        bodySmall = style("bodySmall", ambient.bodySmall),
        labelLarge = style("labelLarge", ambient.labelLarge),
        labelMedium = style("labelMedium", ambient.labelMedium),
        labelSmall = style("labelSmall", ambient.labelSmall),
    )
}

/** [decl]'s shape roles over [ambient], each read from its `cornerRadius` dimension. */
private fun shapesOf(decl: ThemeDecl, ambient: Shapes): Shapes {
    fun radius(role: String): RoundedCornerShape? {
        val spec = decl.shapes.entries.firstOrNull { it.key.value == role }?.value ?: return null
        val value: Value.Dp = spec[CornerRadiusKey] as? Value.Dp ?: return null
        return RoundedCornerShape(value.v.dp)
    }
    return Shapes(
        extraSmall = radius("extraSmall") ?: ambient.extraSmall,
        small = radius("small") ?: ambient.small,
        medium = radius("medium") ?: ambient.medium,
        large = radius("large") ?: ambient.large,
        extraLarge = radius("extraLarge") ?: ambient.extraLarge,
    )
}

private val CornerRadiusKey: PropertyKey = PropertyKey("cornerRadius")

/** The custom semantics key the declared focus position travels under, on both backends. */
private val FocusOrderProperty: SemanticsPropertyKey<Int> = SemanticsPropertyKey("lutterFocusOrder")

/** The Compose role [name] spells, or null when it names none of them. */
private fun roleNamed(name: String): Role? = when (name) {
    "Button" -> Role.Button
    "Checkbox" -> Role.Checkbox
    "DropdownList" -> Role.DropdownList
    "Image" -> Role.Image
    "RadioButton" -> Role.RadioButton
    "Switch" -> Role.Switch
    "Tab" -> Role.Tab
    else -> null
}

