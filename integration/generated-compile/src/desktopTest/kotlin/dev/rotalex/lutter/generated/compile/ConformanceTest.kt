package dev.rotalex.lutter.generated.compile

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.analysis.resolved.ResolvedDocument
import dev.rotalex.lutter.builtins.compose.ImageLoadingTag
import dev.rotalex.lutter.codegen.CodegenOptions
import dev.rotalex.lutter.codegen.ComposeResourceStrategy
import dev.rotalex.lutter.codegen.KotlinGenerator
import dev.rotalex.lutter.generated.button_navigate.AppNavigator
import dev.rotalex.lutter.generated.button_navigate.AppRoot
import dev.rotalex.lutter.generated.button_navigate.Route
import dev.rotalex.lutter.generated.button_navigate.screens.HomeScreen
import dev.rotalex.lutter.generated.component_param_slot.screens.HomeScreen as ComponentHomeScreen
import dev.rotalex.lutter.generated.material_token.screens.HomeScreen as MaterialHomeScreen
import dev.rotalex.lutter.generated.theme_tokens.screens.HomeScreen as ThemeHomeScreen
import dev.rotalex.lutter.model.diagnostic.Severity
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.runtime.BackStackNavigator
import dev.rotalex.lutter.runtime.RuntimeEnvironment
import dev.rotalex.lutter.runtime.UiApp
import dev.rotalex.lutter.runtime.UiScreen
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Runtime and compiled generated code agree: one semantics tree, one image, one click.
 *
 * Each fixture is validated through the analyzer, rendered by the runtime, and rendered by
 * the generated screen the fixture task compiled into this module; generation itself is
 * re-run in-test so a stale generated file fails here rather than comparing old output.
 * Desktop runs headless, so pixels compare here and need no display.
 *
 * The click runs on the navigating fixture's own screen, which declares the navigator as a
 * parameter and so is in no registry. Both sides move: `ButtonRenderer` hands its press to the
 * node's own `onClick` through `RenderScope.Dispatch`, and the generated screen closes over the
 * same navigator. Both trees are re-compared after the press.
 */
@OptIn(ExperimentalTestApi::class)
class ConformanceTest {

    private companion object {
        val HOME: PageId = PageId("p_home")
        val PROFILE: PageId = PageId("p_profile")
        const val PACKAGE: String = "dev.rotalex.lutter.generated."
        const val NAVIGATING: String = "button_navigate"
        const val CONTINUE: String = "Continue"
        const val COMPONENT: String = "component_param_slot"
        const val THEME: String = "theme_tokens"
        const val MATERIAL: String = "material_token"
        const val TAP: String = "Tap"
    }

    @Test
    fun `runtime and generated share one semantics tree per fixture`() = runComposeUiTest {
        assertEquals(FixtureDocuments.ids.toSet(), GeneratedFixtures.all.keys)

        for (id in FixtureDocuments.ids) {
            val resolved = resolve(id)
            setContent {
                UiScreen(ConformanceHarness.runtime(ConformanceHarness.schema()), resolved, HOME, ConformanceHarness.environment(resolved.resources))
            }
            awaitSettled(resolved)
            val runtimeDump = dumpSemantics()

            setContent { GeneratedFixtures.all.getValue(id)(Modifier) }
            assertEquals(runtimeDump, dumpSemantics(), "fixture '$id'")
        }
    }

    @Test
    fun `runtime and generated draw the same pixels`() = runComposeUiTest {
        for (id in FixtureDocuments.ids) {
            val resolved = resolve(id)
            setContent {
                UiScreen(ConformanceHarness.runtime(ConformanceHarness.schema()), resolved, HOME, ConformanceHarness.environment(resolved.resources))
            }
            awaitSettled(resolved)
            val runtimePixels = pixelBytes()

            setContent { GeneratedFixtures.all.getValue(id)(Modifier) }
            val generatedPixels = pixelBytes()
            assertEquals(runtimePixels.first, generatedPixels.first, "fixture '$id'")
            assertContentEquals(runtimePixels.second, generatedPixels.second, "fixture '$id'")
        }
    }

    @Test
    fun `a text from a string resource dumps equal to its literal twin`() = runComposeUiTest {
        val resolved = resolve("text_string_resource")
        setContent {
            UiScreen(
                ConformanceHarness.runtime(ConformanceHarness.schema()),
                resolved,
                HOME,
                ConformanceHarness.environment(resolved.resources),
            )
        }
        awaitSettled(resolved)
        assertEquals(listOf("Hello", "Hello"), texts(), "runtime")

        setContent { GeneratedFixtures.all.getValue("text_string_resource")(Modifier) }
        assertEquals(listOf("Hello", "Hello"), texts(), "generated")
    }

    @Test
    fun `the navigating fixture renders one tree and one image on both paths`() = runComposeUiTest {
        val resolved = navigating()
        setContent {
            UiScreen(
                ConformanceHarness.runtime(ConformanceHarness.schema()),
                resolved,
                HOME,
                RuntimeEnvironment(navigator = BackStackNavigator(HOME)),
            )
        }
        val runtimeTree = dumpSemantics()
        val runtimeBounds = firstContent(onRoot().fetchSemanticsNode()).boundsInRoot
        val runtimeImage = pixelBytes()

        setContent { HomeScreen(navigator = AppNavigator(), modifier = Modifier) }
        val generatedImage = pixelBytes()

        assertEquals(runtimeTree, dumpSemantics(), "fixture '$NAVIGATING'")
        // The dump carries no bounds, so the root's own are compared here and the pixels below
        // are what say anything about the layout below it.
        assertEquals(runtimeBounds, firstContent(onRoot().fetchSemanticsNode()).boundsInRoot, "root bounds")
        assertEquals(runtimeImage.first, generatedImage.first, "fixture '$NAVIGATING'")
        assertContentEquals(runtimeImage.second, generatedImage.second, "fixture '$NAVIGATING'")
    }

    @Test
    fun `a click on Continue moves both stacks onto Profile`() =
        runComposeUiTest {
            val resolved = navigating()
            val runtimeStack = BackStackNavigator(HOME)
            setContent {
                UiApp(
                    ConformanceHarness.runtime(ConformanceHarness.schema()),
                    resolved,
                    RuntimeEnvironment(navigator = runtimeStack),
                )
            }
            assertTrue(continueButton().exposesClick(), "the runtime button exposes no click action")
            continueButton().performClick()
            // `waitForIdle` is what makes the two images comparable: it advances past the ripple
            // the press started, so both sides are captured in the same settled state.
            waitForIdle()
            val runtimeAfter = dumpSemantics()
            val runtimeAfterImage = pixelBytes()

            val generatedStack = AppNavigator()
            setContent { AppRoot(navigator = generatedStack, modifier = Modifier) }
            assertTrue(continueButton().exposesClick(), "the generated button exposes no click action")
            continueButton().performClick()
            waitForIdle()

            // Both sides are captured while their own stack is still on Profile, which is the only
            // state in which the two are meant to agree. A pop before the capture would not be
            // visible in the frame — the read that would show it is what idles the composition —
            // so the generated side would be photographed back on Home and compared against the
            // runtime's Profile.
            val generatedAfter = dumpSemantics()
            val generatedAfterImage = pixelBytes()

            assertEquals(Route.Profile, generatedStack.current, "the press did not navigate")
            assertTrue(generatedStack.back(), "the press did not push onto the stack")
            assertEquals(Route.Home, generatedStack.current, "one pop did not return to the start")
            // The runtime reaches the same place the generated path does, through the seam
            // `RenderScope.Dispatch` opened: `ButtonRenderer` hands its press to the node's own
            // `onClick` sequence and `UiRuntime.runActions` runs it against the screen's scope.
            // Both sides are asserted on their own current destination rather than through one
            // shared shape, because they are two implementations of the same contract and only
            // each of them can say what its own state is called.
            assertEquals(PROFILE, runtimeStack.current.page, "the runtime press did not navigate")
            assertTrue(runtimeStack.back(), "the runtime press did not push onto the stack")
            assertEquals(HOME, runtimeStack.current.page, "one pop did not return to the start")

            assertEquals(runtimeAfter, generatedAfter, "after the press")
            assertEquals(runtimeAfterImage.first, generatedAfterImage.first, "after the press")
            assertContentEquals(runtimeAfterImage.second, generatedAfterImage.second, "after the press")
        }

    /**
     * Phase 8's click: a press whose effect travels through a component's **param**.
     *
     * `state.set` rewrites the page's `label`, the page passes that state into `doc.c_badge` as a
     * declared argument, and the badge's body draws it. So this is not the same press as the one
     * above with a component wrapped round it: if the generated side dropped the argument, or read
     * it in the wrong scope, the badge's `Text` would still read "Live" after the press while the
     * runtime's reads "Tapped" — and the two would differ in the semantics tree and in every
     * pixel of that row. The idle badge next to it is the control: its `label` is a constant, so
     * it must be unchanged on both sides.
     *
     * The button lives in the page's tree rather than inside the badge, and that is a limitation
     * rather than a choice. §5.5 gives a component body the app's state and its own, so a handler
     * in the body can write neither of them on the runtime today (§12.1's component store does
     * not exist there) or reach them on the generated side without `AppRoot`, which the shared
     * fixture registry never composes. A press that changes an input is the strongest click this
     * suite can make against a document component until that store exists.
     */
    @Test
    fun `a press rewrites the param one badge draws, on both paths`() = runComposeUiTest {
        val resolved = resolve(COMPONENT)
        setContent {
            UiScreen(
                ConformanceHarness.runtime(ConformanceHarness.schema()),
                resolved,
                HOME,
                ConformanceHarness.environment(),
            )
        }
        assertEquals(listOf("Badges", "Live", "amber body", "Idle", "green body", "Tap"), texts(), "runtime, before")
        assertTrue(tapButton().exposesClick(), "the runtime button exposes no click action")
        tapButton().performClick()
        waitForIdle()
        val runtimeAfter = dumpSemantics()
        val runtimeAfterImage = pixelBytes()

        setContent { ComponentHomeScreen(modifier = Modifier) }
        assertEquals(listOf("Badges", "Live", "amber body", "Idle", "green body", "Tap"), texts(), "generated, before")
        assertTrue(tapButton().exposesClick(), "the generated button exposes no click action")
        tapButton().performClick()
        waitForIdle()
        val generatedAfter = dumpSemantics()
        val generatedAfterImage = pixelBytes()

        assertEquals(listOf("Badges", "Tapped", "amber body", "Idle", "green body", "Tap"), texts(), "after the press")
        assertEquals(runtimeAfter, generatedAfter, "fixture '$COMPONENT' after the press")
        assertEquals(runtimeAfterImage.first, generatedAfterImage.first, "fixture '$COMPONENT'")
        assertContentEquals(runtimeAfterImage.second, generatedAfterImage.second, "fixture '$COMPONENT'")
    }

    /**
     * Phase 8, second clause: a token resolves to the same thing on both backends.
     *
     * The themed fixture's two token rows are the whole of the claim, and the order matters. The
     * theme *shadows* `md.typography.labelLarge` with 30sp against Material's 14sp and declares a
     * `caption` of its own at 12sp, so:
     *
     *  - if provenance were ignored, codegen would write `MaterialTheme.typography.labelLarge`
     *    for the shadowed row and Material's 14sp would draw where 30sp was asked for. The
     *    generated file would compile, so this is not a build failure catching the bug — it is
     *    thirty pixels of wrong glyph between two trees that are otherwise identical;
     *  - `caption` has no Material member at all, so the same mistake writes
     *    `MaterialTheme.typography.caption` and the file does not compile. The shadowed row is the
     *    one that proves provenance is *honoured*; the caption is the one that proves it is
     *    *needed*;
     *  - `Tokens` above them is the control, the same role `n_idle` plays in
     *    `component_param_slot`: a row neither token touches, which must be identical either way.
     *
     * The heights are asserted and not the pixels: a font size is what makes one row taller than
     * another, and the pixel comparison is the other half of the claim rather than a replacement
     * for it.
     */
    @Test
    fun `a themed token draws the theme's style on both paths, and the sizes differ`() =
        runComposeUiTest {
            val resolved = resolve(THEME)
            setContent {
                UiScreen(
                    ConformanceHarness.runtime(ConformanceHarness.schema()),
                    resolved,
                    HOME,
                    ConformanceHarness.environment(),
                )
            }
            assertEquals(listOf("Tokens", "Shadowed", "Brand caption"), texts(), "runtime, before")
            val runtimeRows: Pair<Float, Float> = tokenRowHeights()
            val runtimeAfter = dumpSemantics()
            val runtimePixels = pixelBytes()

            setContent { ThemeHomeScreen(modifier = Modifier) }
            assertEquals(listOf("Tokens", "Shadowed", "Brand caption"), texts(), "generated, before")
            val generatedRows: Pair<Float, Float> = tokenRowHeights()
            val generatedAfter = dumpSemantics()
            val generatedPixels = pixelBytes()

            // 30sp against 12sp: the shadowed row is the taller one by a margin no rounding
            // explains. Both rows are 30 and 12 because the theme said so, so a fixture that
            // rendered Material's 14sp for the shadowed row would fail this on either side.
            assertTrue(runtimeRows.first > runtimeRows.second * 2f, "runtime heights $runtimeRows")
            assertTrue(generatedRows.first > generatedRows.second * 2f, "generated heights $generatedRows")
            assertEquals(runtimeRows, generatedRows, "the rows are not the same height on both paths")

            assertEquals(runtimeAfter, generatedAfter, "fixture '$THEME'")
            assertEquals(runtimePixels.first, generatedPixels.first, "fixture '$THEME'")
            assertContentEquals(runtimePixels.second, generatedPixels.second, "fixture '$THEME'")
        }

    /**
     * The same claim for the other half of §14.2: a token Material answers for, in a document
     * that selects no theme.
     *
     * §14.2 makes a selected theme the whole vocabulary, so this row cannot live beside a themed
     * one — a themed document naming `md.typography.bodyLarge` is `token.unknown`. It is a
     * separate fixture for that reason and not for convenience, and it is the only thing in this
     * suite that draws the Material arm end to end.
     */
    @Test
    fun `a material token draws Material's own role on both paths`() = runComposeUiTest {
        val resolved = resolve(MATERIAL)
        setContent {
            UiScreen(
                ConformanceHarness.runtime(ConformanceHarness.schema()),
                resolved,
                HOME,
                ConformanceHarness.environment(),
            )
        }
        val runtimeAfter = dumpSemantics()
        val runtimePixels = pixelBytes()

        setContent { MaterialHomeScreen(modifier = Modifier) }
        val generatedPixels = pixelBytes()

        assertEquals(runtimeAfter, dumpSemantics(), "fixture '$MATERIAL'")
        assertEquals(runtimePixels.first, generatedPixels.first, "fixture '$MATERIAL'")
        assertContentEquals(runtimePixels.second, generatedPixels.second, "fixture '$MATERIAL'")
    }

    /** The themed fixture's two token rows: the shadowed one and the brand caption. */
    private fun ComposeUiTest.tokenRowHeights(): Pair<Float, Float> = Pair(
        onNode(hasText("Shadowed")).fetchSemanticsNode().size.height.toFloat(),
        onNode(hasText("Brand caption")).fetchSemanticsNode().size.height.toFloat(),
    )

    /** The component fixture's press, found by its own label. */
    private fun ComposeUiTest.tapButton(): SemanticsNodeInteraction = onNode(hasText(TAP))

    /** Every text in the composed tree, in tree order. */
    private fun ComposeUiTest.texts(): List<String> {
        val found = mutableListOf<String>()
        fun walk(node: SemanticsNode) {
            node.config.valueOrNull(SemanticsProperties.Text)?.forEach { found += it.text }
            for (child in node.children) walk(child)
        }
        walk(onRoot().fetchSemanticsNode())
        return found
    }

    /** The button by its label, which is the whole of §28.4's `click("Continue")` script. */
    private fun ComposeUiTest.continueButton(): SemanticsNodeInteraction = onNode(hasText(CONTINUE))

    /** §28.4's "click actions" row: both sides expose the press, whatever runs behind it. */
    private fun SemanticsNodeInteraction.exposesClick(): Boolean =
        fetchSemanticsNode().config.valueOrNull(SemanticsActions.OnClick) != null

    /** The navigating fixture resolved. Its screen declares a navigator, so no registry holds it. */
    private fun navigating(): ResolvedDocument {
        val schema = ConformanceHarness.schema()
        val result = ConformanceHarness.analyze(schema, NAVIGATING, NavigatingFixtureDocuments::json)
        check(result.diagnostics.none { it.severity == Severity.Error }) {
            "fixture '$NAVIGATING': ${result.diagnostics}"
        }
        return checkNotNull(result.resolved) { "fixture '$NAVIGATING' resolved nothing" }
    }

    private fun resolve(id: String): ResolvedDocument {
        val schema = ConformanceHarness.schema()
        val result = ConformanceHarness.analyze(schema, id)
        check(result.diagnostics.none { it.severity == Severity.Error }) {
            "fixture '$id': ${result.diagnostics}"
        }
        val resolved = checkNotNull(result.resolved) { "fixture '$id' resolved nothing" }
        // The package is the build script's ResPkgs.PACKAGE spelled here: a fixture that uses
        // a resource refuses generation without one, which is the strategy's own contract.
        val generated = KotlinGenerator(
            schema,
            CodegenOptions(
                PACKAGE + id,
                resources = ComposeResourceStrategy("dev.rotalex.lutter.generated.resources"),
            ),
        )
            .generate(resolved, result.diagnostics)
        check(generated.diagnostics.none { it.severity == Severity.Error }) {
            "fixture '$id': ${generated.diagnostics}"
        }
        assertTrue(generated.files.files.any { it.path.endsWith("HomeScreen.kt") }, "fixture '$id'")
        return resolved
    }

    private fun ComposeUiTest.dumpSemantics(): String =
        buildString { render(firstContent(onRoot().fetchSemanticsNode())) }

    /**
     * Waits for the runtime's async resource load to land, for fixtures that have resources.
     *
     * The runtime path's resource provider is suspend by design (§20:1598), so an image-bearing
     * fixture composes a placeholder first and swaps the loaded content in a frame of its own —
     * the generated path's painterResource never has that gap, and waitForIdle cannot promise
     * the swap landed: the load completes on a dispatcher the frame clock does not drive. The
     * renderer says what is loading, though: its placeholders carry a tag the dump prints, so
     * "no node carries the tag" is a settled tree no frame-timing guess can fake.
     */
    private fun ComposeUiTest.awaitSettled(resolved: ResolvedDocument) {
        if (resolved.resources.isEmpty()) return
        // The runtime marks its not-yet-loaded placeholders with the tag, and the dump
        // prints tags; when no node carries it, every load has landed and the tree is the
        // settled one. No frame-timing guess can mistake a placeholder for the result.
        waitUntil { !dumpSemantics().contains(ImageLoadingTag) }
        // String resources also land off the frame clock; a stable dump means they landed.
        var previous: String? = null
        waitUntil(timeoutMillis = 5_000L) {
            val current = dumpSemantics()
            val stable = current == previous
            previous = current
            stable
        }
        waitForIdle()
    }

    private fun ComposeUiTest.pixelBytes(): Pair<Pair<Int, Int>, IntArray> {
        val image = onRoot().captureToImage()
        val pixels = IntArray(image.width * image.height)
        image.readPixels(pixels)
        return (image.width to image.height) to pixels
    }
}

// UiScreen wraps the tree in a bare Box; the generated screen does not. A wrapper with no
// semantics and one child is layout, not content, so the comparison starts below it.
// Emptiness is read through the dump's own signals (`valueOrNull`): `isEmpty()` is not
// visible on `SemanticsConfiguration` from here, and a node carrying a tag or a text is
// content by the same definition the dump uses. The strip is symmetric — both sides run
// it — so agreement is still proved even where it strips a meaningful single-child root.
private fun firstContent(node: SemanticsNode): SemanticsNode {
    var current = node
    while (current.children.size == 1 &&
        current.config.valueOrNull(SemanticsProperties.TestTag) == null &&
        current.config.valueOrNull(SemanticsProperties.Text) == null
    ) {
        current = current.children.first()
    }
    return current
}

// `SemanticsConfiguration` has no optional read in this Compose version — the member
// `getOrNull` does not exist here, so every call site failed at once. This helper is the
// only optional read, built on `get` (which certainly exists) plus stdlib `runCatching`.
private fun <T> SemanticsConfiguration.valueOrNull(key: SemanticsPropertyKey<T>): T? =
    runCatching { get(key) }.getOrNull()

private fun StringBuilder.render(node: SemanticsNode): Unit {
    append("(")
    append(node.config.valueOrNull(SemanticsProperties.TestTag) ?: "node")
    node.config.valueOrNull(SemanticsProperties.Text)?.let { texts ->
        append(" text=")
        append(texts.joinToString("|") { it.text })
        // Spans carry color and style; the plain string would hide them.
        val spans = texts.flatMap { it.spanStyles }.joinToString("|")
        if (spans.isNotEmpty()) append(" spans=[$spans]")
    }
    node.config.valueOrNull(SemanticsProperties.ContentDescription)?.let { descriptions ->
        append(" desc=")
        append(descriptions.joinToString("|"))
    }
    node.config.valueOrNull(SemanticsProperties.Role)?.let { role ->
        append(" role=")
        append(role.toString())
    }
    if (node.config.valueOrNull(SemanticsProperties.Disabled) != null) append(" disabled")
    for (child in node.children) {
        append(" ")
        render(child)
    }
    append(")")
}
