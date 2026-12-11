package dev.rotalex.lutter.runtime

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.interpreter.RuntimeDiagnostic
import dev.rotalex.lutter.interpreter.StateStore
import dev.rotalex.lutter.interpreter.env.HostFunctions
import dev.rotalex.lutter.interpreter.env.Navigator
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.ResourceId

/**
 * Where resources load from. Empty until resource loading has a reader.
 *
 * The readers are the plan's two (§20:1598): a load for the bytes-shaped kinds and
 * `stringFor` for locale-resolved strings. Variant selection is the engine's, not the
 * host's — [ResourceSelector] is the one implementation every host shares, so a JVM
 * host and a Wasm host answer the same document with the same variant.
 */
public interface ResourceProvider {

    /**
     * Loads the resource [id] names, decoded.
     *
     * Not composable and not cached: a renderer decides how to hold the result while
     * composition subscribes it. A load may be slow — a URL fetch, a disk read — and
     * the caller owns the coroutine that awaits it.
     */
    public suspend fun load(id: ResourceId): LoadedResource

    /**
     * The string [id] names, resolved for [locale] (a BCP-47 tag).
     *
     * Locale is `stringFor`'s argument because a document can render the same string
     * resource under two locales in one screen — a language picker does exactly that —
     * so the environment's locale cannot be the only answer.
     */
    public suspend fun stringFor(id: ResourceId, locale: String): String?

    /**
     * The counted form of [id] for [count] in [locale], or null when nothing answers.
     *
     * Defaults to [stringFor] so existing providers keep working untouched; a provider
     * holding plural forms overrides it and selects by the count's CLDR category.
     */
    public suspend fun pluralFor(id: ResourceId, locale: String, count: Int): String? = stringFor(id, locale)

    public companion object {
        /** No resources. Every lookup is the loader's problem, not the renderer's. */
        public val Empty: ResourceProvider = EmptyResources
    }
}

private object EmptyResources : ResourceProvider {
    override suspend fun load(id: ResourceId): LoadedResource = LoadedResource.Missing

    override suspend fun stringFor(id: ResourceId, locale: String): String? = null
}

/**
 * The editor's neutral hook into rendering. The runtime's only editor concept.
 */
public interface RenderHooks {
    /** Wraps one node's output: selection overlays, bounds capture, nothing by default. */
    @Composable
    public fun Decorate(node: ResolvedNode, content: @Composable () -> Unit)

    /** A measured node's bounds. Ignored by default. */
    public fun onNodeMeasured(id: NodeId, bounds: Rect): Unit = Unit

    public companion object {
        /** No hooks. Content renders undecorated. */
        public val None: RenderHooks = NoneHooks
    }
}

private object NoneHooks : RenderHooks {
    @Composable
    override fun Decorate(node: ResolvedNode, content: @Composable () -> Unit): Unit = content()
}

/**
 * Everything rendering needs from the host, in one place.
 *
 * Passed explicitly, never global: previews, tests and editors each build their own.
 *
 * [appState] is §12.1's app scope and is declared as the interpreter's [StateStore] rather than
 * a runtime type of its own: §12.2 puts the interface in `:engine:interpreter` and the Compose
 * implementation here, so the host seeds a `SnapshotStateStore` and keeps it to write through.
 */
public class RuntimeEnvironment(
    /** Where navigation goes; the one member with no default. */
    public val navigator: Navigator,
    /** Host functions the document calls beyond the engine's own. */
    public val host: HostFunctions = HostFunctions.None,
    /** Resource lookups for `Res` references. */
    public val resources: ResourceProvider = ResourceProvider.Empty,
    /** The §12.1 app scope, seeded by the host. */
    public val appState: StateStore = SnapshotStateStore.Empty,
    /** Where runtime failures are reported, shaped for the host. */
    public val diagnostics: (RuntimeDiagnostic) -> Unit = {},
    /** Render decoration/opening hooks; `None` passes content through. */
    public val hooks: RenderHooks = RenderHooks.None,
    /**
     * §12.1's persistent-state hook, or null when this host keeps nothing across restarts.
     *
     * Null is the default because it is what a preview, a test and an editor want: a host that
     * does persist writes its own [PersistentStore] and every page's `Saveable` declarations
     * start from what it holds.
     */
    public val persistent: PersistentStore? = null,
    /**
     * The host's BCP-47 locale, or `en` when it does not say.
     *
     * It is here because a text property that references a `String` resource is resolved at
     * render time and `stringFor` needs a tag. `en` rather than a platform lookup keeps the
     * runtime deterministic across hosts and keeps `commonMain` free of platform calls: a host
     * that knows better passes its own tag. The member stays an argument of [ResourceProvider.stringFor]
     * rather than becoming the only source, because a language picker renders two locales on
     * one screen.
     */
    public val locale: String = "en",
    /**
     * The width in dp the breakpoint rows answer for, or null to answer for the width received.
     *
     * A host that previews at a width other than its own — the editor pinning a window class —
     * forces the row here rather than resizing, so layout keeps the real size while selection
     * and overrides speak for the previewed one.
     */
    public val forcedWidthDp: Int? = null,
    /**
     * Whether the document theme's dark half draws, or null-host default light.
     *
     * The environment's say because the host owns the platform signal: a desktop host reads
     * its system appearance and passes it here, and a preview may pin either scheme (§14.2).
     */
    public val darkTheme: Boolean = false,
    /** The host services this environment may ask for; [PlatformHost.None] until a host answers. */
    public val platform: PlatformHost = PlatformHost.None,
    /**
     * Where action sequences run; tests pass a `TestDispatcher` and advance virtual time.
     *
     * The composition's job still owns cancellation — leaving a page cancels its pending
     * sequences — only the dispatcher is the environment's to choose (D47).
     */
    public val dispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.Default,
)
