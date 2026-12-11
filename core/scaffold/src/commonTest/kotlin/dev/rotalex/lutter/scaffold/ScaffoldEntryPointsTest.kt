package dev.rotalex.lutter.scaffold

import dev.rotalex.lutter.codegen.GeneratedFile
import dev.rotalex.lutter.codegen.GeneratedFiles
import dev.rotalex.lutter.codegen.NavigationCompose
import dev.rotalex.lutter.schema.component.PlatformTag
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * T5's shape: with a document, the entry points host the generated `AppRoot` through the
 * `GeneratedAppRoot` written into `shared/`; without one, they stay placeholders.
 */
class ScaffoldEntryPointsTest {

    private val spec: ProjectSpec = ProjectSpec(appName = "Sample App", basePackage = "com.example.sample")

    private val codegen: GeneratedFiles = GeneratedFiles(
        listOf(
            GeneratedFile(
                "App.kt",
                """
                package com.example.sample.generated

                @Composable
                public fun AppRoot(navigator: AppNavigator, modifier: Modifier = Modifier) {
                }
                """.trimIndent(),
            ),
        ),
    )

    private fun generate(
        spec: ProjectSpec = this.spec,
        codegen: GeneratedFiles = this.codegen,
        documentJson: String? = DOCUMENT_JSON,
    ): GeneratedFiles = ScaffoldGenerator.generate(spec, codegen, emptyMap(), documentJson)

    private fun content(path: String, files: GeneratedFiles): String =
        files.files.single { it.path == path }.content

    /** The document lands where each platform reads it, and the host lands in `shared/`. */
    @Test
    fun `a hosted project writes the document and the shared host`() {
        val files = generate()
        val paths = files.files.map { it.path }

        assertTrue(ANDROID_DOCUMENT in paths, "got $paths")
        assertTrue(DESKTOP_DOCUMENT in paths, "got $paths")
        assertTrue(GENERATED_APP in paths, "got $paths")
        assertEquals(DOCUMENT_JSON, content(ANDROID_DOCUMENT, files))
        assertEquals(DOCUMENT_JSON, content(DESKTOP_DOCUMENT, files))
    }

    /** The entries call the shared host and nothing platform-shaped beyond it. */
    @Test
    fun `the entry points host the generated app`() {
        val files = generate()
        val activity = content(MAIN_ACTIVITY, files)
        val main = content(DESKTOP_MAIN, files)
        val host = content(GENERATED_APP, files)

        assertTrue(activity.contains("setContent { GeneratedAppRoot() }"), activity)
        assertTrue(activity.contains("import com.example.sample.generated.GeneratedAppRoot"), activity)
        assertFalse(activity.contains("TextView"), activity)
        assertTrue(main.contains("Window(onCloseRequest = ::exitApplication"), main)
        assertTrue(main.contains("GeneratedAppRoot()"), main)
        assertFalse(main.contains("println"), main)
        assertTrue(host.contains("remember { AppNavigator() }"), host)
        assertTrue(host.contains("MaterialTheme"), host)
        assertTrue(host.contains("AppRoot(navigator = navigator)"), host)
    }

    /** The strategy decides where the navigator is built, once, in `shared/`. */
    @Test
    fun `a navigation-compose project builds its controller in shared`() {
        val host = content(
            GENERATED_APP,
            generate(spec = spec.copy(navigation = NavigationCompose("com.example.sample"))),
        )

        assertTrue(host.contains("rememberNavController()"), host)
        assertFalse(host.contains("AppNavigator"), host)
    }

    /** Host-only deps stay host-only: activity-compose never reaches `shared`. */
    @Test
    fun `hosting wires the app build files and the catalog`() {
        val files = generate()

        val androidBuild = content("apps/android/build.gradle.kts", files)
        assertTrue(androidBuild.contains("implementation(libs.activity.compose)"), androidBuild)
        assertTrue(androidBuild.contains("alias(libs.plugins.composeCompiler)"), androidBuild)
        assertTrue(androidBuild.contains("compose = true"), androidBuild)

        val catalog = content("gradle/libs.versions.toml", files)
        assertTrue(catalog.contains("activity-compose = { module = \"androidx.activity:activity-compose\""), catalog)
        assertTrue(catalog.contains("activity-compose = \"${ScaffoldVersions.ACTIVITY_COMPOSE}\""), catalog)

        assertFalse(content("shared/build.gradle.kts", files).contains("activity"), "shared must not host")

        val desktopBuild = content("apps/desktop/build.gradle.kts", files)
        assertTrue(desktopBuild.contains("implementation(compose.desktop.currentOs)"), desktopBuild)
        assertTrue(desktopBuild.contains("alias(libs.plugins.composeCompiler)"), desktopBuild)
    }

    /** A document whose screens demand receivers is refused before a file exists. */
    @Test
    fun `an AppRoot demanding receivers is refused`() {
        val demanding = GeneratedFiles(
            listOf(
                GeneratedFile(
                    "App.kt",
                    "public fun AppRoot(host: AppHost, navigator: AppNavigator, modifier: Modifier = Modifier) {}",
                ),
            ),
        )

        val refusal = assertFailsWith<IllegalArgumentException> { generate(codegen = demanding) }

        assertTrue(refusal.message.orEmpty().contains("host"), refusal.message.orEmpty())
    }

    /** No document: placeholders stay, and no document or host is written. */
    @Test
    fun `without a document the entry points stay placeholders`() {
        val files = generate(documentJson = null)
        val paths = files.files.map { it.path }

        assertFalse(paths.any { it.endsWith("document.json") }, "got $paths")
        assertFalse(GENERATED_APP in paths, "got $paths")
        assertTrue(content(MAIN_ACTIVITY, files).contains("TextView"), "placeholder activity")
        assertTrue(content(DESKTOP_MAIN, files).contains("println"), "placeholder main")
        assertFalse(
            content("apps/android/build.gradle.kts", files).contains("activity.compose"),
            "no document, no host deps",
        )
    }

    /** The placeholder excuse is gone in both shapes. */
    @Test
    fun `no file hands rendering to a renderer`() {
        val hosted = generate().files.joinToString("\n") { it.content }
        val bare = generate(documentJson = null).files.joinToString("\n") { it.content }

        assertFalse(hosted.contains("renderer's job"), hosted)
        assertFalse(bare.contains("renderer's job"), bare)
    }

    /** Each platform gets only its own copy of the document. */
    @Test
    fun `a single-platform project writes only its own document`() {
        val desktopOnly = generate(spec = spec.copy(targetPlatforms = setOf(PlatformTag.Desktop)))
        assertFalse(desktopOnly.files.any { it.path == ANDROID_DOCUMENT }, "android copy on a desktop project")
        assertTrue(desktopOnly.files.any { it.path == DESKTOP_DOCUMENT }, "desktop copy missing")

        val androidOnly = generate(spec = spec.copy(targetPlatforms = setOf(PlatformTag.Android)))
        assertTrue(androidOnly.files.any { it.path == ANDROID_DOCUMENT }, "android copy missing")
        assertFalse(androidOnly.files.any { it.path == DESKTOP_DOCUMENT }, "desktop copy on an android project")
    }

    private companion object {
        const val DOCUMENT_JSON: String = "{\"name\":\"Todo\"}"
        const val ANDROID_DOCUMENT: String = "apps/android/src/main/assets/document.json"
        const val DESKTOP_DOCUMENT: String = "apps/desktop/src/main/resources/document.json"
        const val GENERATED_APP: String = "shared/src/commonMain/kotlin/GeneratedApp.kt"
        const val MAIN_ACTIVITY: String =
            "apps/android/src/main/kotlin/com/example/sample/androidapp/MainActivity.kt"
        const val DESKTOP_MAIN: String =
            "apps/desktop/src/main/kotlin/com/example/sample/desktopapp/Main.kt"
    }
}
