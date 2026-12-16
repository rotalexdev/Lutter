package dev.rotalex.lutter.scaffold

import dev.rotalex.lutter.codegen.GeneratedFile
import dev.rotalex.lutter.codegen.GeneratedFiles
import dev.rotalex.lutter.codegen.GeneratedPlugin
import dev.rotalex.lutter.codegen.Hilt
import dev.rotalex.lutter.codegen.Koin
import dev.rotalex.lutter.codegen.Metro
import dev.rotalex.lutter.codegen.Navigation3
import dev.rotalex.lutter.codegen.NavigationCompose
import dev.rotalex.lutter.codegen.ViewModelState
import dev.rotalex.lutter.schema.component.PlatformTag
import dev.rotalex.lutter.testsupport.Golden
import dev.rotalex.lutter.testsupport.classpathGoldenSource
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

/**
 * The generated project shape as a Kotest spec, mirroring
 * `ScaffoldGeneratorTest` assertion for assertion.
 *
 * Fifth and last file of the T2 migration inside `:core:scaffold`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class ScaffoldGeneratorKotestTest :
    FunSpec({

        val spec: ProjectSpec =
            ProjectSpec(appName = "Sample App", basePackage = "com.example.sample")

        val codegen: GeneratedFiles =
            GeneratedFiles(
                listOf(
                    GeneratedFile("App.kt", "package com.example.sample.generated\n\n// App\n"),
                    GeneratedFile("AppHost.kt", "package com.example.sample.generated\n\n// AppHost\n"),
                ),
            )

        val defaultSpec: ProjectSpec = spec

        fun generated(spec: ProjectSpec = defaultSpec): List<String> =
            ScaffoldGenerator.generate(spec, codegen).files.map { it.path }

        fun content(
            path: String,
            spec: ProjectSpec = defaultSpec,
        ): String =
            ScaffoldGenerator
                .generate(spec, codegen)
                .files
                .single { it.path == path }
                .content

        fun render(files: GeneratedFiles): String =
            buildString {
                files.files.forEach { file ->
                    appendLine(MARKER + file.path)
                    appendLine(file.content.trimEnd('\n'))
                    appendLine()
                }
            }

        test("the project has the shape D28 decided") {
            val paths =
                generated()

            listOf(
                "settings.gradle.kts",
                "build.gradle.kts",
                "gradle.properties",
                "gradle/libs.versions.toml",
                "shared/build.gradle.kts",
                "apps/android/build.gradle.kts",
                "apps/android/src/main/AndroidManifest.xml",
                "apps/desktop/build.gradle.kts",
            ).forEach { (it in paths) shouldBe true }

            paths.any { it.startsWith("composeApp/") } shouldBe false
        }

        test("a desktop-only project has no android module") {
            val paths =
                generated(spec.copy(targetPlatforms = setOf(PlatformTag.Desktop)))

            paths.any { it.startsWith("apps/android/") } shouldBe false
            ("apps/desktop/build.gradle.kts" in paths) shouldBe true
            (
                content("gradle/libs.versions.toml", spec.copy(targetPlatforms = setOf(PlatformTag.Desktop)))
                    .contains("com.android.application")
            ) shouldBe false
        }

        test("generated ui lands in the shared module") {
            val paths =
                generated()

            ("shared/src/commonMain/kotlin/App.kt" in paths) shouldBe true
            ("shared/src/commonMain/kotlin/AppHost.kt" in paths) shouldBe true
        }

        test("the catalog carries the versions the build was tested with") {
            val catalog =
                content("gradle/libs.versions.toml")

            ("kotlin = \"${ScaffoldVersions.KOTLIN}\"" in catalog) shouldBe true
            ("agp = \"${ScaffoldVersions.AGP}\"" in catalog) shouldBe true
            ("compose = \"${ScaffoldVersions.COMPOSE}\"" in catalog) shouldBe true
            ("androidCompileSdk = \"${ScaffoldVersions.ANDROID_COMPILE_SDK}\"" in catalog) shouldBe true
        }

        test("the default strategies add no dependency") {
            val catalog =
                content("gradle/libs.versions.toml")
            val shared =
                content("shared/build.gradle.kts")

            ("[libraries]" in catalog) shouldBe false
            ("navigation3" in catalog) shouldBe false
            ("libs.navigation" in shared) shouldBe false
            ("libs.lifecycle" in shared) shouldBe false
        }

        test("a navigation3 project depends on navigation3-ui") {
            val navigation3 =
                spec.copy(navigation = Navigation3("com.example.sample"))
            val catalog =
                content("gradle/libs.versions.toml", navigation3)
            val shared =
                content("shared/build.gradle.kts", navigation3)

            ("[libraries]" in catalog) shouldBe true
            ("navigation3 = \"${ScaffoldVersions.NAVIGATION3}\"" in catalog) shouldBe true
            (
                "navigation3-ui = { module = \"org.jetbrains.androidx.navigation3:navigation3-ui\", " +
                    "version.ref = \"navigation3\" }" in catalog
            ) shouldBe true
            ("implementation(libs.navigation3.ui)" in shared) shouldBe true
            ("libs.lifecycle" in shared) shouldBe false
        }

        test("a koin project depends on the container and its compose lookup") {
            val koin =
                spec.copy(state = ViewModelState, injection = Koin)
            val catalog =
                content("gradle/libs.versions.toml", koin)
            val shared =
                content("shared/build.gradle.kts", koin)

            ("koin = \"${ScaffoldVersions.KOIN}\"" in catalog) shouldBe true
            ("koin-core = { module = \"io.insert-koin:koin-core\", version.ref = \"koin\" }" in catalog) shouldBe true
            (
                "koin-compose-viewmodel = { module = \"io.insert-koin:koin-compose-viewmodel\", " +
                    "version.ref = \"koin\" }" in catalog
            ) shouldBe true
            ("implementation(libs.koin.core)" in shared) shouldBe true
            ("implementation(libs.koin.compose.viewmodel)" in shared) shouldBe true
        }

        test("a metro project depends on the runtime and applies its compiler plugin") {
            val metro =
                spec.copy(state = ViewModelState, injection = Metro)
            val catalog =
                content("gradle/libs.versions.toml", metro)
            val root =
                content("build.gradle.kts", metro)
            val shared =
                content("shared/build.gradle.kts", metro)

            ("metro = \"${ScaffoldVersions.METRO}\"" in catalog) shouldBe true
            (
                "metro-runtime = { module = \"dev.zacsweers.metro:runtime\", version.ref = \"metro\" }" in
                    catalog
            ) shouldBe true
            (
                "metrox-viewmodel-compose = " +
                    "{ module = \"dev.zacsweers.metro:metrox-viewmodel-compose\", version.ref = \"metro\" }" in
                    catalog
            ) shouldBe true
            ("metro = { id = \"dev.zacsweers.metro\", version.ref = \"metro\" }" in catalog) shouldBe true
            ("alias(libs.plugins.metro) apply false" in root) shouldBe true
            ("alias(libs.plugins.metro)" in shared) shouldBe true
            ("implementation(libs.metro.runtime)" in shared) shouldBe true
            ("implementation(libs.metrox.viewmodel.compose)" in shared) shouldBe true
            metro.injection.plugins.contains(GeneratedPlugin.Metro) shouldBe true
        }

        test("a container the project cannot host is refused by name") {
            val hilt =
                spec.copy(state = ViewModelState, injection = Hilt)

            val refusal =
                shouldThrow<IllegalArgumentException> {
                    ScaffoldGenerator.generate(hilt)
                }

            refusal.message shouldBe Hilt.scaffoldRefusal

            ScaffoldGenerator.generate(spec.copy(state = ViewModelState))
        }

        test("a viewmodel project depends on lifecycle-viewmodel-compose") {
            val viewModel =
                spec.copy(state = ViewModelState)
            val catalog =
                content("gradle/libs.versions.toml", viewModel)
            val shared =
                content("shared/build.gradle.kts", viewModel)

            (
                "lifecycle-viewmodel-compose = " +
                    "{ module = \"org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose\", " +
                    "version.ref = \"lifecycleViewmodelCompose\" }" in catalog
            ) shouldBe true
            ("implementation(libs.lifecycle.viewmodel.compose)" in shared) shouldBe true
            ("libs.navigation3" in shared) shouldBe false
        }

        test("the two strategies contribute their libraries without duplication") {
            val both =
                spec.copy(
                    navigation = NavigationCompose("com.example.sample"),
                    state = ViewModelState,
                )
            val catalog =
                content("gradle/libs.versions.toml", both)
            val shared =
                content("shared/build.gradle.kts", both)

            ("navigation-compose = " in catalog) shouldBe true
            ("lifecycle-viewmodel-compose = " in catalog) shouldBe true
            shared
                .windowed("implementation(libs.navigation.compose)".length)
                .count { it == "implementation(libs.navigation.compose)" } shouldBe 1
        }

        test("emitting twice is byte-identical") {
            val first =
                ScaffoldGenerator.generate(spec, codegen)
            val second =
                ScaffoldGenerator.generate(spec, codegen)

            first shouldBe second
            render(first) shouldBe render(second)
        }

        test("the scaffolded shape matches its golden") {
            Golden.assertEquals(
                "goldens/scaffold_sample_app.golden",
                render(ScaffoldGenerator.generate(spec, codegen)),
                classpathGoldenSource(),
            )
        }
    })

const val MARKER: String = "### file: "
