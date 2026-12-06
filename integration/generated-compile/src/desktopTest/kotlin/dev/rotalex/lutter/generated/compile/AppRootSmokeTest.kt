package dev.rotalex.lutter.generated.compile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.renderComposeScene
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.rotalex.lutter.generated.demo_desktop_showcase.AppNavigator as DemoAppNavigator
import dev.rotalex.lutter.generated.demo_desktop_showcase.AppRoot as DemoAppRoot
import dev.rotalex.lutter.generated.text_string_resource.AppNavigator
import dev.rotalex.lutter.generated.text_string_resource.AppRoot
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

/**
 * Phase 19's desktop smoke test: the generated `AppRoot` for the string-resource fixture
 * builds from a fixed document, shows its first page, and paints it to a PNG CI uploads.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
class AppRootSmokeTest {

    @Test
    fun `the first page shows the literal and the resource text`() = runComposeUiTest {
        setContent { AppRoot(navigator = AppNavigator()) }

        waitUntil(timeoutMillis = 5_000L) {
            onAllNodes(hasText("Hello")).fetchSemanticsNodes().size == 2
        }
        onAllNodes(hasText("Hello")).assertCountEquals(2)
    }

    @Test
    fun `the first page paints to a screenshot`() {
        val output = File(OUTPUT_DIR).apply { mkdirs() }
        val image = renderComposeScene(width = WIDTH, height = HEIGHT) {
            surface { AppRoot(navigator = AppNavigator()) }
        }

        write(image, output.resolve("text-string-resource.png"))
        assertTrue(image.width > 0 && image.height > 0, "the first page rendered empty")
    }

    @Test
    fun `the demo page shows its header and primary action`() = runComposeUiTest {
        setContent { DemoAppRoot(navigator = DemoAppNavigator()) }

        waitUntil(timeoutMillis = 5_000L) {
            onAllNodes(hasText("Good morning, Ada")).fetchSemanticsNodes().isNotEmpty()
        }
        onAllNodes(hasText("New task")).assertCountEquals(1)
        onAllNodes(hasText("OPEN TASKS")).assertCountEquals(1)
    }

    @Test
    fun `the demo page paints to a screenshot`() {
        val output = File(OUTPUT_DIR).apply { mkdirs() }
        val image = renderComposeScene(width = 1600, height = 1000) {
            surface { DemoAppRoot(navigator = DemoAppNavigator()) }
        }

        write(image, output.resolve("demo-desktop-showcase.png"))
        assertTrue(image.width > 0 && image.height > 0, "the demo page rendered empty")
    }

    @Composable
    private fun surface(content: @Composable () -> Unit) {
        Box(Modifier.fillMaxSize().background(Color.White)) {
            MaterialTheme { content() }
        }
    }

    private fun write(image: Image, target: File) {
        val encoded = image.encodeToData(EncodedImageFormat.PNG)
        checkNotNull(encoded) { "Skia could not encode '${target.absolutePath}' as PNG" }
        target.writeBytes(encoded.bytes)
        check(target.length() > 0) { "'${target.absolutePath}' was written empty" }
    }

    private companion object {
        const val OUTPUT_DIR: String = "build/screenshots"
        const val WIDTH: Int = 900
        const val HEIGHT: Int = 700
    }
}
