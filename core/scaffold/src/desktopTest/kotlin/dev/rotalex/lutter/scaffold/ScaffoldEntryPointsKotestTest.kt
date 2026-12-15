package dev.rotalex.lutter.scaffold

import dev.rotalex.lutter.codegen.GeneratedFile
import dev.rotalex.lutter.codegen.GeneratedFiles
import dev.rotalex.lutter.codegen.NavigationCompose
import dev.rotalex.lutter.schema.component.PlatformTag
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The entry-point hosting contract as a Kotest spec, mirroring
 * `ScaffoldEntryPointsTest` assertion for assertion.
 *
 * Second file of the T2 migration inside `:core:scaffold`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ScaffoldEntryPointsKotestTest :
    FunSpec({

        val spec: ProjectSpec =
            ProjectSpec(appName = "Sample App", basePackage = "com.example.sample")

        val codegen: GeneratedFiles =
            GeneratedFiles(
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

        val defaultSpec: ProjectSpec = spec
        val defaultCodegen: GeneratedFiles = codegen

        fun generate(
            spec: ProjectSpec = defaultSpec,
            codegen: GeneratedFiles = defaultCodegen,
            documentJson: String? = DOCUMENT_JSON,
        ): GeneratedFiles = ScaffoldGenerator.generate(spec, codegen, emptyMap(), documentJson)

        fun content(
            path: String,
            files: GeneratedFiles,
        ): String = files.files.single { it.path == path }.content

        test("a hosted project writes the document and the shared host") {
            val files =
                generate()
            val paths = files.files.map { it.path }

            (ANDROID_DOCUMENT in paths) shouldBe true
            (DESKTOP_DOCUMENT in paths) shouldBe true
            (GENERATED_APP in paths) shouldBe true
            content(ANDROID_DOCUMENT, files) shouldBe DOCUMENT_JSON
            content(DESKTOP_DOCUMENT, files) shouldBe DOCUMENT_JSON
        }

        test("the entry points host the generated app") {
            val files =
                generate()
            val activity =
                content(MAIN_ACTIVITY, files)
            val main =
                content(DESKTOP_MAIN, files)
            val host =
                content(GENERATED_APP, files)

            ("setContent { GeneratedAppRoot() }" in activity) shouldBe true
            ("import com.example.sample.generated.GeneratedAppRoot" in activity) shouldBe true
            ("TextView" in activity) shouldBe false
            ("Window(onCloseRequest = ::exitApplication" in main) shouldBe true
            ("GeneratedAppRoot()" in main) shouldBe true
            ("println" in main) shouldBe false
            ("remember { AppNavigator() }" in host) shouldBe true
            ("MaterialTheme" in host) shouldBe true
            ("AppRoot(navigator = navigator)" in host) shouldBe true
        }

        test("a navigation-compose project builds its controller in shared") {
            val host =
                content(
                    GENERATED_APP,
                    generate(spec = spec.copy(navigation = NavigationCompose("com.example.sample"))),
                )

            ("rememberNavController()" in host) shouldBe true
            ("AppNavigator" in host) shouldBe false
        }

        test("hosting wires the app build files and the catalog") {
            val files =
                generate()

            val androidBuild =
                content("apps/android/build.gradle.kts", files)
            ("implementation(libs.activity.compose)" in androidBuild) shouldBe true
            ("alias(libs.plugins.composeCompiler)" in androidBuild) shouldBe true
            ("compose = true" in androidBuild) shouldBe true

            val catalog =
                content("gradle/libs.versions.toml", files)
            ("activity-compose = { module = \"androidx.activity:activity-compose\"" in catalog) shouldBe true
            ("activity-compose = \"${ScaffoldVersions.ACTIVITY_COMPOSE}\"" in catalog) shouldBe true

            ("activity" in content("shared/build.gradle.kts", files)) shouldBe false

            val desktopBuild =
                content("apps/desktop/build.gradle.kts", files)
            ("implementation(compose.desktop.currentOs)" in desktopBuild) shouldBe true
            ("alias(libs.plugins.composeCompiler)" in desktopBuild) shouldBe true
        }

        test("an AppRoot demanding receivers is refused") {
            val demanding =
                GeneratedFiles(
                    listOf(
                        GeneratedFile(
                            "App.kt",
                            "public fun AppRoot(host: AppHost, navigator: AppNavigator, modifier: Modifier = Modifier) {}",
                        ),
                    ),
                )

            val refusal =
                shouldThrow<IllegalArgumentException> { generate(codegen = demanding) }

            ("host" in refusal.message.orEmpty()) shouldBe true
        }

        test("without a document the entry points stay placeholders") {
            val files =
                generate(documentJson = null)
            val paths = files.files.map { it.path }

            paths.any { it.endsWith("document.json") } shouldBe false
            (GENERATED_APP in paths) shouldBe false
            ("TextView" in content(MAIN_ACTIVITY, files)) shouldBe true
            ("println" in content(DESKTOP_MAIN, files)) shouldBe true
            ("activity.compose" in content("apps/android/build.gradle.kts", files)) shouldBe false
        }

        test("no file hands rendering to a renderer") {
            val hosted =
                generate().files.joinToString("\n") { it.content }
            val bare =
                generate(documentJson = null).files.joinToString("\n") { it.content }

            ("renderer's job" in hosted) shouldBe false
            ("renderer's job" in bare) shouldBe false
        }

        test("a single-platform project writes only its own document") {
            val desktopOnly =
                generate(spec = spec.copy(targetPlatforms = setOf(PlatformTag.Desktop)))
            desktopOnly.files.any { it.path == ANDROID_DOCUMENT } shouldBe false
            desktopOnly.files.any { it.path == DESKTOP_DOCUMENT } shouldBe true

            val androidOnly =
                generate(spec = spec.copy(targetPlatforms = setOf(PlatformTag.Android)))
            androidOnly.files.any { it.path == ANDROID_DOCUMENT } shouldBe true
            androidOnly.files.any { it.path == DESKTOP_DOCUMENT } shouldBe false
        }
    })

const val DOCUMENT_JSON: String = "{\"name\":\"Todo\"}"
const val ANDROID_DOCUMENT: String = "apps/android/src/main/assets/document.json"
const val DESKTOP_DOCUMENT: String = "apps/desktop/src/main/resources/document.json"
const val GENERATED_APP: String = "shared/src/commonMain/kotlin/GeneratedApp.kt"
const val MAIN_ACTIVITY: String =
    "apps/android/src/main/kotlin/com/example/sample/androidapp/MainActivity.kt"
const val DESKTOP_MAIN: String =
    "apps/desktop/src/main/kotlin/com/example/sample/desktopapp/Main.kt"
