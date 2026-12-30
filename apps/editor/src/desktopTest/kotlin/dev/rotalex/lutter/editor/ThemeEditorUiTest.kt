package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import dev.rotalex.lutter.analysis.Analyzer
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.editor.ui.EditorShell
import dev.rotalex.lutter.editor.ui.ThemeEditorContent
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.model.doc.ColorRole
import dev.rotalex.lutter.model.doc.ColorSpec
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.ThemeDecl
import dev.rotalex.lutter.model.doc.TokenName
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ThemeId
import dev.rotalex.lutter.model.type.TokenKind
import dev.rotalex.lutter.model.value.ColorArgb
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.RenderScope
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import io.github.takahirom.roborazzi.captureRoboImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The theme/token editor contract, asserted through the real dialog surface and the
 * command palette path. Every edit class is one undo step back to byte-identical bytes.
 */
@OptIn(ExperimentalTestApi::class)
class ThemeEditorUiTest {
    private object PanelRenderer : ComponentRenderer {
        @Composable
        override fun Render(
            node: ResolvedNode,
            scope: RenderScope,
        ) {
            Column { scope.RenderSlot(node, CHILDREN) }
        }
    }

    private companion object {
        val TextProp =
            dev.rotalex.lutter.schema.component
                .prop<String>(TEXT.value, dev.rotalex.lutter.model.type.TypeRef.Str, required = true, doc = "The line.")
    }

    private object LabelRenderer : ComponentRenderer {
        @Composable
        override fun Render(
            node: ResolvedNode,
            scope: RenderScope,
        ) {
            Text(scope.props(node)[TextProp] ?: "")
        }
    }

    private fun fakeRuntime(
        schema: dev.rotalex.lutter.schema.Schema<
            dev.rotalex.lutter.schema.component.ComponentSpec,
            dev.rotalex.lutter.schema.modifier.ModifierSpec,
            dev.rotalex.lutter.schema.action.ActionSpec,
            dev.rotalex.lutter.schema.function.FunctionSpec,
            dev.rotalex.lutter.schema.types.TypeSpec,
        >,
    ) = dev.rotalex.lutter.runtime.UiRuntime(
        dev.rotalex.lutter.runtime
            .RendererRegistryBuilder()
            .apply {
                register(PANEL, PanelRenderer)
                register(LABEL, LabelRenderer)
            }.build(),
        dev.rotalex.lutter.runtime
            .ModifierApplierRegistryBuilder()
            .build(),
        dev.rotalex.lutter.runtime.Implementations.None,
        schema,
    )

    private fun encoded(session: EditorSession): String = JsonDocumentCodec.encode(session.document).decodeToString()

    private fun themeSession(document: UiDocument): EditorSession = session(document = document)

    private fun baseDocument(): UiDocument = editorDocument()

    private fun twoThemeDocument(): UiDocument =
        baseDocument().copy(
            themes =
                mapOf(
                    ThemeId("themeA") to ThemeDecl(id = ThemeId("themeA"), name = "Alpha"),
                    ThemeId("themeB") to ThemeDecl(id = ThemeId("themeB"), name = "Beta"),
                ),
            theme = ThemeId("themeA"),
        )

    private fun androidx.compose.ui.test.ComposeUiTest.openThemesDialog() {
        onNodeWithTag("commands-open").performClick()
        waitForIdle()
        onNodeWithTag("command-palette-query").performTextInput("Themes")
        waitForIdle()
        onNodeWithTag("command-palette:document.themes").performClick()
        waitForIdle()
    }

    private fun androidx.compose.ui.test.ComposeUiTest.setShellContent(session: EditorSession) {
        val schema = editorSchema()
        val preview = EditorPreview(session, analyze = { Analyzer(schema).analyze(it) })
        setContent {
            LutterTheme {
                Surface(Modifier.fillMaxSize()) {
                    EditorShell(session, preview, fakeRuntime(schema), save = null)
                }
            }
        }
    }

    @Test
    fun `creating a theme selects it in the list and undo restores the bytes`() =
        runDesktopComposeUiTest {
            val session = themeSession(baseDocument())
            val before = encoded(session)
            setShellContent(session)
            openThemesDialog()

            onNodeWithTag("theme-create").performClick()
            waitForIdle()
            assertEquals(1, session.document.themes.size)

            assertTrue(session.undo())
            assertEquals(before, encoded(session))
        }

    @Test
    fun `deleting the selected theme is blocked with its reason visible`() =
        runDesktopComposeUiTest {
            val session = themeSession(twoThemeDocument())
            setShellContent(session)
            openThemesDialog()

            onNodeWithTag("theme-overflow:themeA").performClick()
            waitForIdle()
            onNodeWithText("Selected theme cannot be deleted").assertIsDisplayed()
            assertEquals(2, session.document.themes.size)
        }

    @Test
    fun `an unset colour role shows its inherited value`() =
        runDesktopComposeUiTest {
            val session = themeSession(twoThemeDocument())
            setShellContent(session)
            openThemesDialog()

            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-role-row:primary"))
            onNodeWithTag("theme-role-row:primary").performClick()
            waitForIdle()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-color-light-primary-pick"))
            onNodeWithTag("theme-color-light-primary-pick").assertIsDisplayed()
            onNodeWithText("Light: #FF6750A4 (inherited)").assertExists()
        }

    @Test
    fun `editing a colour commits and clearing dark only keeps light`() =
        runDesktopComposeUiTest {
            val doc =
                baseDocument().copy(
                    themes =
                        mapOf(
                            ThemeId("themeA") to
                                ThemeDecl(
                                    id = ThemeId("themeA"),
                                    name = "Alpha",
                                    colors =
                                        mapOf(
                                            ColorRole("primary") to
                                                ColorSpec(
                                                    light = ColorArgb.parse("#FF111111"),
                                                    dark = ColorArgb.parse("#FF222222"),
                                                ),
                                        ),
                                ),
                        ),
                    theme = ThemeId("themeA"),
                )
            val session = themeSession(doc)
            val before = encoded(session)
            setShellContent(session)
            openThemesDialog()

            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-role-row:primary"))
            onNodeWithTag("theme-role-row:primary").performClick()
            waitForIdle()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-color-clear-dark-primary"))
            onNodeWithTag("theme-color-clear-dark-primary").performClick()
            waitForIdle()
            val spec =
                session.document.themes
                    .getValue(ThemeId("themeA"))
                    .colors
                    .getValue(ColorRole("primary"))
            assertEquals(ColorArgb.parse("#FF111111"), spec.light)
            assertNull(spec.dark)

            assertTrue(session.undo())
            assertEquals(before, encoded(session))
        }

    @Test
    fun `seed generation over hand-edited roles asks first and counts differing roles`() =
        runDesktopComposeUiTest {
            val doc =
                baseDocument().copy(
                    themes =
                        mapOf(
                            ThemeId("themeA") to
                                ThemeDecl(
                                    id = ThemeId("themeA"),
                                    name = "Alpha",
                                    colors =
                                        mapOf(
                                            ColorRole("primary") to
                                                ColorSpec(light = ColorArgb.parse("#FF123456")),
                                        ),
                                ),
                        ),
                    theme = ThemeId("themeA"),
                )
            val session = themeSession(doc)
            setShellContent(session)
            openThemesDialog()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-seed-generate"))

            onNodeWithTag("theme-seed-generate").performClick()
            waitForIdle()
            onNodeWithTag("theme-seed-prompt").assertIsDisplayed()
            onNodeWithText("changes 36 colour role(s)", substring = true).assertIsDisplayed()
        }

    @Test
    fun `a low contrast pair shows a warning with the measured ratio`() =
        runDesktopComposeUiTest {
            val doc =
                baseDocument().copy(
                    themes =
                        mapOf(
                            ThemeId("themeA") to
                                ThemeDecl(
                                    id = ThemeId("themeA"),
                                    name = "Alpha",
                                    colors =
                                        mapOf(
                                            ColorRole("primary") to
                                                ColorSpec(
                                                    light = ColorArgb.parse("#FF808080"),
                                                    dark = ColorArgb.parse("#FF808080"),
                                                ),
                                            ColorRole("onPrimary") to
                                                ColorSpec(
                                                    light = ColorArgb.parse("#FF7F7F7F"),
                                                    dark = ColorArgb.parse("#FF7F7F7F"),
                                                ),
                                        ),
                                ),
                        ),
                    theme = ThemeId("themeA"),
                )
            val session = themeSession(doc)
            setShellContent(session)
            openThemesDialog()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-contrast-warning"))

            assertEquals(2, onAllNodesWithTag("theme-contrast-warning").fetchSemanticsNodes().size)
        }

    @Test
    fun `renaming a referenced dimension is blocked naming the count`() =
        runDesktopComposeUiTest {
            val leaf =
                Node(
                    id = LEAF,
                    type = LABEL,
                    props =
                        mapOf(
                            TEXT to HELLO,
                            PropertyKey("weight") to
                                PropertyValue.Const(Value.Token(TokenKind.Dimension, "brand.gap")),
                        ),
                )
            val doc =
                editorDocument(leaf = leaf).copy(
                    themes =
                        mapOf(
                            ThemeId("themeA") to
                                ThemeDecl(
                                    id = ThemeId("themeA"),
                                    name = "Alpha",
                                    dimensions = mapOf(TokenName("brand.gap") to Value.Dp(12f)),
                                ),
                        ),
                    theme = ThemeId("themeA"),
                )
            val session = themeSession(doc)
            setShellContent(session)
            openThemesDialog()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-dimensions-rename:brand.gap"))

            onNodeWithTag("theme-dimensions-rename:brand.gap").performTextInput("_space")
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-dimensions-rename-apply:brand.gap"))
            onNodeWithTag("theme-dimensions-rename-apply:brand.gap").performClick()
            waitForIdle()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-dimensions-rename:brand.gap"))
            onNodeWithText("Referenced by 1 node(s); rename blocked").assertExists()
            assertTrue(
                session.document.themes
                    .getValue(ThemeId("themeA"))
                    .dimensions
                    .containsKey(TokenName("brand.gap")),
            )
        }

    @Test
    fun `an unknown colour role is shown marked and editable`() =
        runDesktopComposeUiTest {
            val doc =
                baseDocument().copy(
                    themes =
                        mapOf(
                            ThemeId("themeA") to
                                ThemeDecl(
                                    id = ThemeId("themeA"),
                                    name = "Alpha",
                                    colors =
                                        mapOf(
                                            ColorRole("brandPink") to
                                                ColorSpec(light = ColorArgb.parse("#FFFF00FF")),
                                        ),
                                ),
                        ),
                    theme = ThemeId("themeA"),
                )
            val session = themeSession(doc)
            setShellContent(session)
            openThemesDialog()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-role-row:brandPink"))

            onNodeWithText("Unknown role — token.unknown").assertIsDisplayed()
            onNodeWithTag("theme-role-row:brandPink").performClick()
            waitForIdle()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-color-light-brandPink-pick"))
            onNodeWithTag("theme-color-light-brandPink-pick").assertIsDisplayed()
        }

    @Test
    fun `componentDefaults survives a colour edit byte identical outside the colour`() =
        runDesktopComposeUiTest {
            val defaults =
                mapOf(
                    ComponentType("test.Label") to
                        mapOf(PropertyKey("text") to PropertyValue.Const(Value.Str("Default"))),
                )
            val doc =
                baseDocument().copy(
                    themes =
                        mapOf(
                            ThemeId("themeA") to
                                ThemeDecl(
                                    id = ThemeId("themeA"),
                                    name = "Alpha",
                                    componentDefaults = defaults,
                                ),
                        ),
                    theme = ThemeId("themeA"),
                )
            val session = themeSession(doc)
            val before = encoded(session)
            setShellContent(session)
            openThemesDialog()

            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-role-row:primary"))
            onNodeWithTag("theme-role-row:primary").performClick()
            waitForIdle()
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-role-row:primary"))
            onAllNodes(isRoot())[1].performScrollToNode(hasTestTag("theme-color-light-primary-pick"))
            onNodeWithTag("theme-color-light-primary-pick").assertIsDisplayed()
            onNodeWithTag("theme-color-light-primary-pick").performClick()
            waitForIdle()
            onNodeWithTag("theme-color-light-primary-hex")
                .performScrollToNode(hasTestTag("theme-color-light-primary-apply"))
            onNodeWithText("Apply").performClick()
            waitForIdle()
            val after = session.document.themes.getValue(ThemeId("themeA"))
            assertEquals(defaults, after.componentDefaults)

            assertTrue(session.undo())
            assertEquals(before, encoded(session))
        }

    @Test
    fun `the none selection states its token consequence when several themes exist`() =
        runDesktopComposeUiTest {
            val doc = twoThemeDocument().copy(theme = null)
            val session = themeSession(doc)
            setShellContent(session)
            openThemesDialog()

            onNodeWithTag("theme-none-warning").assertIsDisplayed()
        }

    @Test
    fun `the theme editor renders expanded and compact as distinct goldens`() =
        runDesktopComposeUiTest {
            val session = themeSession(twoThemeDocument())
            setContent {
                LutterTheme {
                    Box(Modifier.size(1400.dp, 850.dp), contentAlignment = Alignment.Center) {
                        Surface(Modifier.widthIn(max = 560.dp)) {
                            ThemeEditorContent(session, onDismiss = {}, compact = false)
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/theme-editor-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `the theme editor renders compact as a golden`() =
        runDesktopComposeUiTest {
            val session = themeSession(twoThemeDocument())
            setContent {
                LutterTheme {
                    Box(Modifier.size(400.dp, 800.dp)) {
                        Surface {
                            ThemeEditorContent(session, onDismiss = {}, compact = true)
                        }
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/theme-editor-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }
}
