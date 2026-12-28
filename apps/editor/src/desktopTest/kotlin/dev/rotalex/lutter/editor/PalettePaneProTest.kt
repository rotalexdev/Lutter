package dev.rotalex.lutter.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.down
import androidx.compose.ui.test.moveBy
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.up
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.ui.PaletteEntryPreview
import dev.rotalex.lutter.editor.ui.PalettePane
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.runtime.PlatformHost
import dev.rotalex.lutter.runtime.ResourceProvider
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import io.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The pro palette pane: search, keyboard insertion, preview that writes nothing, favorites from
 * the row overflow and recents on insert — over the same drop-target insert the shell wires.
 *
 * The compact/expanded hash guard skips itself only while the goldens do not exist yet, so the
 * record workflow's bootstrap run can write them; once recorded it asserts on every run.
 */
@OptIn(ExperimentalTestApi::class)
class PalettePaneProTest {
    private fun insertInto(session: EditorSession): (PaletteEntry) -> Unit =
        { entry ->
            session.dropTargets(entry.type).firstOrNull()?.let { target ->
                session.insert(entry.type, target)
            }
        }

    @Test
    fun `clicking a row inserts once, records a recent and undoes once`() =
        runComposeUiTest {
            val session = session()
            var recents: List<String> by mutableStateOf(emptyList())
            setContent {
                MaterialTheme {
                    PalettePane(
                        sections = session.palette(),
                        onInsert = insertInto(session),
                        recents = recents,
                        onRecentsChange = { recents = it },
                        modifier = Modifier.size(240.dp, 640.dp),
                    )
                }
            }
            val before = session.document.nodes.size

            onNodeWithTag("palette:${LABEL.value}").performClick()
            waitForIdle()

            assertEquals(before + 1, session.document.nodes.size)
            assertEquals(listOf(LABEL.value), recents)
            assertTrue(session.undo(), "one undo for the click insert")
            assertFalse(session.undo(), "no second undo: the insert was one command")
        }

    @Test
    fun `escape clears the search first and only then asks to close`() =
        runComposeUiTest {
            val session = session()
            var escapeAsked = false
            setContent {
                MaterialTheme {
                    PalettePane(
                        sections = session.palette(),
                        onInsert = insertInto(session),
                        onEscape = { escapeAsked = true },
                        modifier = Modifier.size(240.dp, 640.dp),
                    )
                }
            }
            onNodeWithTag("palette-search").performTextInput("cap")
            waitForIdle()
            onNodeWithText("Label").assertIsDisplayed()
            assertTrue(
                onAllNodesWithText("Panel").fetchSemanticsNodes().isEmpty(),
                "the search hides the non-matching entry",
            )

            onNodeWithTag("palette-search").performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            assertFalse(escapeAsked, "the first Escape only clears the search")
            onNodeWithText("Panel").assertIsDisplayed()

            onNodeWithTag("palette-search").performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            assertTrue(escapeAsked, "the second Escape asks the host to close")
        }

    @Test
    fun `arrows move the active row and enter inserts it once`() =
        runComposeUiTest {
            val session = session()
            setContent {
                MaterialTheme {
                    PalettePane(
                        sections = session.palette(),
                        onInsert = insertInto(session),
                        modifier = Modifier.size(240.dp, 640.dp),
                    )
                }
            }
            onNodeWithTag("palette-search").performClick()
            onNodeWithTag("palette-search").performKeyInput { pressKey(Key.DirectionDown) }
            waitForIdle()
            val before = session.document.nodes.size

            onNodeWithTag("palette-search").performKeyInput { pressKey(Key.Enter) }
            waitForIdle()

            // One insertion happened (a subtree of at least the inserted node), as one undo.
            assertTrue(session.document.nodes.size > before, "Enter inserted the active entry")
            assertTrue(session.undo(), "one undo for the keyboard insert")
            assertEquals(before, session.document.nodes.size)
            assertFalse(session.undo(), "no second undo for the keyboard insert")
        }

    @Test
    fun `a search with no results names the query and offers to clear it`() =
        runComposeUiTest {
            val session = session()
            setContent {
                MaterialTheme {
                    PalettePane(
                        sections = session.palette(),
                        onInsert = insertInto(session),
                        modifier = Modifier.size(240.dp, 640.dp),
                    )
                }
            }
            onNodeWithTag("palette-search").performTextInput("zzzz")
            waitForIdle()

            onNodeWithTag("palette-empty").assertIsDisplayed()
            onNodeWithTag("palette-empty").assertTextEquals("No components match \"zzzz\"")
            onNodeWithTag("palette-empty-clear").performClick()
            waitForIdle()

            onNodeWithText("Panel").assertIsDisplayed()
        }

    @Test
    fun `favorite toggles from the row overflow without touching the document`() =
        runComposeUiTest {
            val session = session()
            var favorites: List<String> by mutableStateOf(emptyList())
            setContent {
                MaterialTheme {
                    PalettePane(
                        sections = session.palette(),
                        onInsert = insertInto(session),
                        favorites = favorites,
                        onFavoritesChange = { favorites = it },
                        modifier = Modifier.size(240.dp, 640.dp),
                    )
                }
            }
            val before = JsonDocumentCodec.encode(session.document)

            onNodeWithTag("palette-overflow:${LABEL.value}").performClick()
            waitForIdle()
            onNodeWithText("Add to favorites").performClick()
            waitForIdle()

            assertEquals(listOf(LABEL.value), favorites)
            assertTrue(
                before.contentEquals(JsonDocumentCodec.encode(session.document)),
                "favorite writes no document change",
            )
            assertFalse(session.undo(), "favorite is not an undoable edit")

            onNodeWithTag("palette-overflow:${LABEL.value}").performClick()
            waitForIdle()
            onNodeWithText("Remove from favorites").performClick()
            waitForIdle()
            assertEquals(emptyList(), favorites)
        }

    @Test
    fun `preview opens from the overflow and closes writing nothing`() =
        runComposeUiTest {
            val session = session(schema = BuiltinEngine.schema())
            setContent {
                MaterialTheme {
                    PalettePane(
                        sections = session.palette(),
                        onInsert = insertInto(session),
                        previewContent = { entry -> Text("live:${entry.type.value}") },
                        modifier = Modifier.size(240.dp, 640.dp),
                    )
                }
            }
            val before = JsonDocumentCodec.encode(session.document)
            val textType = "palette:m3.Text"

            // Filter first so the row is composed, then open from its overflow.
            onNodeWithTag("palette-search").performTextInput("Text")
            waitForIdle()
            onNodeWithTag("palette-overflow:m3.Text").performClick()
            waitForIdle()
            onNodeWithText("Preview").performClick()
            waitForIdle()

            onNodeWithTag("palette-preview").assertIsDisplayed()
            onNodeWithText("live:m3.Text").assertIsDisplayed()
            onNodeWithContentDescription("Close preview").performClick()
            waitForIdle()

            assertTrue(
                before.contentEquals(JsonDocumentCodec.encode(session.document)),
                "preview wrote no document change",
            )
            assertFalse(session.undo(), "preview is not an undoable edit")
            assertTrue(
                onNodeWithTag(textType).fetchSemanticsNode().boundsInRoot.width > 0f,
                "the row is still there after the preview closed",
            )
        }

    @Test
    fun `compact rows insert exactly like expanded rows`() =
        runComposeUiTest {
            val session = session()
            setContent {
                MaterialTheme {
                    PalettePane(
                        sections = session.palette(),
                        onInsert = insertInto(session),
                        compact = true,
                        modifier = Modifier.size(390.dp, 640.dp).testTag("palette-compact"),
                    )
                }
            }
            val before = session.document.nodes.size

            onNodeWithTag("palette:${LABEL.value}").performClick()
            waitForIdle()

            assertEquals(before + 1, session.document.nodes.size)
            assertTrue(session.undo(), "one undo for the compact insert")
        }

    @Test
    fun `long-press drag from the palette still drops through onDrop`() =
        runComposeUiTest {
            val session = session()
            var dropped: ComponentType? = null
            setContent {
                MaterialTheme {
                    PalettePane(
                        sections = session.palette(),
                        onInsert = insertInto(session),
                        onDrop = { entry, _ -> dropped = entry.type },
                        modifier = Modifier.size(240.dp, 640.dp),
                    )
                }
            }

            onNodeWithTag("palette:${LABEL.value}").performTouchInput {
                down(center)
                advanceEventTime(600)
                moveBy(Offset(0f, 120f))
                advanceEventTime(100)
                up()
            }
            waitForIdle()

            assertEquals(LABEL, dropped)
        }

    private fun builtinSession(): EditorSession = session(document = editorDocument(), schema = BuiltinEngine.schema())

    @Test
    fun `golden full palette expanded`() =
        runDesktopComposeUiTest {
            val session = builtinSession()
            setContent {
                MaterialTheme {
                    Box(Modifier.size(240.dp, 640.dp)) {
                        PalettePane(
                            sections = session.palette(),
                            onInsert = insertInto(session),
                        )
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/palette-full-expanded.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden full palette compact`() =
        runDesktopComposeUiTest {
            val session = builtinSession()
            setContent {
                MaterialTheme {
                    Box(Modifier.size(390.dp, 640.dp)) {
                        PalettePane(
                            sections = session.palette(),
                            onInsert = insertInto(session),
                            compact = true,
                        )
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/palette-full-compact.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden palette search results compact`() =
        runDesktopComposeUiTest {
            val session = builtinSession()
            setContent {
                MaterialTheme {
                    Box(Modifier.size(390.dp, 640.dp)) {
                        PalettePane(
                            sections = session.palette(),
                            onInsert = insertInto(session),
                            compact = true,
                        )
                    }
                }
            }
            onNodeWithTag("palette-search").performTextInput("text")
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/palette-search-results.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden palette empty state compact`() =
        runDesktopComposeUiTest {
            val session = builtinSession()
            setContent {
                MaterialTheme {
                    Box(Modifier.size(390.dp, 640.dp)) {
                        PalettePane(
                            sections = session.palette(),
                            onInsert = insertInto(session),
                            compact = true,
                        )
                    }
                }
            }
            onNodeWithTag("palette-search").performTextInput("zzzz")
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/palette-empty-state.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden palette preview card expanded`() =
        runDesktopComposeUiTest {
            val session = builtinSession()
            val runtime = BuiltinEngine.runtime(BuiltinEngine.schema())
            setContent {
                MaterialTheme {
                    Box(Modifier.size(240.dp, 640.dp)) {
                        PalettePane(
                            sections = session.palette(),
                            onInsert = insertInto(session),
                            previewContent = { entry ->
                                PaletteEntryPreview(
                                    session = session,
                                    runtime = runtime,
                                    resources = { ResourceProvider.Empty },
                                    platform = PlatformHost.None,
                                    locale = "en",
                                    entry = entry,
                                )
                            },
                        )
                    }
                }
            }
            onNodeWithTag("palette-search").performTextInput("Text")
            waitForIdle()
            onNodeWithTag("palette-overflow:m3.Text").performClick()
            waitForIdle()
            onNodeWithText("Preview").performClick()
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/palette-preview-card.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `golden palette recents and favorites expanded`() =
        runDesktopComposeUiTest {
            val session = builtinSession()
            var recents: List<String> by mutableStateOf(listOf("m3.Text"))
            var favorites: List<String> by mutableStateOf(listOf("m3.Button"))
            setContent {
                MaterialTheme {
                    Box(Modifier.size(240.dp, 640.dp)) {
                        PalettePane(
                            sections = session.palette(),
                            onInsert = insertInto(session),
                            recents = recents,
                            favorites = favorites,
                            onRecentsChange = { recents = it },
                            onFavoritesChange = { favorites = it },
                        )
                    }
                }
            }
            waitForIdle()
            onRoot().captureRoboImage(
                "src/desktopTest/snapshots/palette-recents-favorites.png",
                roborazziOptions =
                    RoborazziOptions(
                        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01F),
                    ),
            )
        }

    @Test
    fun `compact palette golden differs from the expanded capture`() {
        fun sha256(file: String): String? =
            File("src/desktopTest/snapshots/$file")
                .takeIf { it.exists() }
                ?.let { source ->
                    MessageDigest
                        .getInstance("SHA-256")
                        .digest(source.readBytes())
                        .joinToString("") { "%02x".format(it) }
                }

        // Absent goldens are the record workflow's bootstrap: this test must not fail the
        // very run that records them, or the branch could never get its first captures.
        // Once both files exist — every normal CI run — equality fails loudly here.
        val compact: String? = sha256("palette-full-compact.png")
        val expanded: String? = sha256("palette-full-expanded.png")
        if (compact != null && expanded != null) {
            assertTrue(
                compact != expanded,
                "compact palette golden is a real compact capture, not the expanded one",
            )
        }
    }
}
