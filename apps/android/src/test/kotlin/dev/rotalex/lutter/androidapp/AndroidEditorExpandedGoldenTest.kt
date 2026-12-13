package dev.rotalex.lutter.androidapp

import androidx.compose.runtime.CompositionLocalProvider
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.rememberNavigationEventDispatcherOwner
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.editor.EditorPreview
import dev.rotalex.lutter.editor.EditorSession
import dev.rotalex.lutter.editor.ui.EditorShell
import dev.rotalex.lutter.editor.ui.theme.LutterTheme
import dev.rotalex.lutter.serialization.JsonDocumentCodec
import org.junit.Rule
import org.junit.Test


/**
 * The editor shell expanded across a tablet width, as a golden image.
 *
 * The same session, document and preview the Robolectric suites drive, rendered
 * once into a retained golden instead: a layout regression changes pixels and
 * fails here, where the semantics-only suites would still pass. Goldens are
 * recorded by the paparazzi workflow, never by hand.
 */
class AndroidEditorExpandedGoldenTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_TABLET)

    private val schema = BuiltinEngine.schema()

    @Test
    fun `the shell renders the bundled navigation document`() {
        val session = session()
        paparazzi.snapshot {
            val navOwner = rememberNavigationEventDispatcherOwner(parent = null)
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides navOwner) {
                LutterTheme {
                    EditorShell(session, preview(session), BuiltinEngine.runtime(schema), save = null)
                }
            }
        }
    }

    private fun session(): EditorSession {
        val document = JsonDocumentCodec.decode(DOCUMENT.encodeToByteArray()).document
        return EditorSession.open(document, schema)
    }

    private fun preview(session: EditorSession): EditorPreview =
        EditorPreview(session, analyze = { BuiltinEngine.analyze(schema, it) })

    private companion object {
        const val DOCUMENT: String = """
        {
          "format": "lutter.ui-document",
          "formatVersion": 1,
          "schemaVersion": 1,
          "payload": {
            "app": {"packageName": "com.example.conformance", "startPage": "p_home"},
            "components": {},
            "meta": {"name": "ButtonNavigate"},
            "nodes": {
              "n_btn": {
                "id": "n_btn",
                "slots": {"content": ["n_btn_label"]},
                "type": "m3.Button"
              },
              "n_btn_label": {
                "id": "n_btn_label",
                "props": {"text": {"type": "const", "value": {"type": "str", "v": "Continue"}}},
                "type": "m3.Text"
              },
              "n_profile_text": {
                "id": "n_profile_text",
                "props": {"text": {"type": "const", "value": {"type": "str", "v": "Profile"}}},
                "type": "m3.Text"
              },
              "n_root": {
                "id": "n_root",
                "props": {"spacing": {"type": "const", "value": {"type": "dp", "v": 8}}},
                "slots": {"children": ["n_title", "n_btn"]},
                "type": "core.Column"
              },
              "n_title": {
                "id": "n_title",
                "props": {"text": {"type": "const", "value": {"type": "str", "v": "Welcome"}}},
                "type": "m3.Text"
              }
            },
            "pages": {
              "p_home": {"id": "p_home", "name": "Home", "root": "n_root", "route": "home"},
              "p_profile": {"id": "p_profile", "name": "Profile", "root": "n_profile_text", "route": "profile"}
            }
          }
        }
        """
    }
}
