package dev.rotalex.lutter.samples.desktoppreview

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.builtins.compose.BuiltinEngine
import dev.rotalex.lutter.builtins.compose.DocumentResources
import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.dsl.buildDocument
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.BackStackNavigator
import dev.rotalex.lutter.runtime.RuntimeEnvironment
import dev.rotalex.lutter.runtime.UiApp
import kotlin.test.Test

/**
 * A `text` that references a `String` resource renders what the document declares, on a host.
 *
 * The unit below `:engine:builtins-compose` proves the provider's selection; this proves the
 * wiring the acceptance names (S5): the reference reaches the provider through the renderer,
 * the environment's locale picks the variant, and the unqualified variant answers a locale the
 * document never spelled. It renders through [UiApp] over a real document, so nothing here is
 * a hand-built `RenderScope` that could agree with a mistake in the renderer.
 */
@OptIn(ExperimentalTestApi::class)
class StringResourceRenderTest {

    /**
     * One page, one Text, one string resource with an English literal and a Spanish variant.
     *
     * The unqualified variant is `Hello` on purpose: a request for a locale the document does
     * not declare must fall back to it, and a second literal would make that indistinguishable
     * from a miss that drew something.
     */
    private fun document(): UiDocument = buildDocument(
        name = "StringResource",
        packageName = "com.example.resources",
    ) {
        resource("r_greeting", name = "Greeting", kind = ResourceKind.String) {
            variant(emptySet(), ResourceSource.Text("Hello"))
            variant(setOf(Qualifier.Locale("es")), ResourceSource.Text("Hola"))
        }
        page(name = "Home", route = "/home") {
            node("core.Column") {
                slot(
                    "children",
                    listOf(
                        node("m3.Text", id = NodeId("n_text")) {
                            prop("text", Value.Ref(RefKind.Resource, "r_greeting"))
                        },
                    ),
                )
            }
        }
    }

    private fun runWithLocale(locale: String, expected: String) = runComposeUiTest {
        val schema = BuiltinEngine.schema()
        val document = document()
        val resolved = BuiltinEngine.resolve(schema, document)
        val runtime = BuiltinEngine.runtime(schema)
        val navigator = BackStackNavigator(document.app.startPage)

        setContent {
            UiApp(
                runtime,
                resolved,
                RuntimeEnvironment(
                    navigator = navigator,
                    resources = DocumentResources(document.resources),
                    locale = locale,
                ),
            )
        }

        // The provider answers off the composition's dispatcher, so the string arrives after
        // the first frame — the same reason ImageRenderer's conformance waits on its tag.
        waitUntil(timeoutMillis = 5_000L) {
            onAllNodes(hasText(expected)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `the variant for the environment's locale answers the reference`() = runWithLocale("es", "Hola")

    @Test
    fun `a locale the document does not spell falls back to the unqualified variant`() =
        runWithLocale("fr", "Hello")
}
