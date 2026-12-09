package dev.rotalex.lutter.scaffold

import dev.rotalex.lutter.codegen.GeneratedFile
import dev.rotalex.lutter.codegen.GeneratedFiles
import dev.rotalex.lutter.codegen.GeneratedLibrary
import dev.rotalex.lutter.codegen.GeneratedPlugin
import dev.rotalex.lutter.codegen.NavigationCompose
import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.PluralCategory
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.schema.component.PlatformTag

/**
 * §33's other half of generation: a project, from a [ProjectSpec].
 *
 * `:engine:codegen` answers "what Kotlin does this document mean"; this answers "what Gradle
 * project is that Kotlin compiled in". §32 Phase 14 keeps them separate on purpose, and the
 * separation is the reason both are testable: a scaffold mistake produces a project with the
 * wrong modules — which no amount of correct Kotlin repairs — and a codegen mistake produces
 * quarrelling Kotlin in a project that is fine.
 *
 * ### The shape is D28's, not the JetBrains default
 *
 * `androidApp/`, `desktopApp/` and `shared/`. Not `composeApp/`: AGP 9 refuses
 * `com.android.application` beside `kotlin.multiplatform` in one module, so the per-platform
 * app module is not a preference — it is the only shape that compiles. `shared/` keeps
 * JetBrains' name because a generated project *is* a generated app, which is exactly the role
 * this repository does not have (§22's module list says so in as many words).
 *
 * ### AGP 9 decides the wiring, and the two module classes differ
 *
 * An app module applies `com.android.application` **alone**: AGP 9 has built-in Kotlin and
 * refuses `org.jetbrains.kotlin.android` alongside it. A KMP library needs both
 * `org.jetbrains.kotlin.multiplatform` and `com.android.kotlin.multiplatform.library` — the
 * pairing this repository itself uses — because built-in Kotlin replaces the `kotlin-android`
 * plugin only.
 *
 * ### Emitted, not resolved
 *
 * Every version comes from [ScaffoldVersions], which the build generates from the catalog it
 * resolves against. A number written here would be a second source of truth that goes stale on
 * the first upgrade, and a generated app that pins a version this engine never built against is
 * a bug report waiting for the person who tries it.
 *
 * Ios and Web targets are not emitted. §2's C1 narrowed the platform scope to Android and
 * Desktop/JVM, and §21.1 records that adding another target stays a build edit no phase plans,
 * so a spec that lists them gets the two runners this build can actually produce rather than a
 * module nothing here can compile.
 */
public object ScaffoldGenerator {

    /** The module holding the generated UI and the runtime wiring. */
    public const val SHARED_MODULE: String = "shared"

    /** The Android entry point, present when the spec targets Android. */
    public const val ANDROID_APP_MODULE: String = "androidApp"

    /** The desktop entry point, present when the spec targets Desktop. */
    public const val DESKTOP_APP_MODULE: String = "desktopApp"

    /**
     * [spec] as a project, with [codegen]'s files placed in the shared module.
     *
     * Pure and total for a well-formed spec: the same arguments produce byte-identical
     * `GeneratedFiles`, which is what §32's "regeneration is byte-stable" asks. Nothing here
     * reads the clock, the environment or a map whose iteration order is unspecified.
     *
     * @param spec the project to generate. Its `appName` must be usable as a Gradle project
     *   name and its `basePackage` as a Kotlin package; both are validated, because a scaffold
     *   that emits a project nobody can open is worse than one that refuses.
     * @param codegen the UI a `UiDocument` generated, placed under
     *   `shared/src/commonMain/kotlin/` with its own relative path.
     * @param resources the document's resource declarations, written into
     *   `shared/src/commonMain/composeResources/` when the spec's [ProjectSpec.resources] names a
     *   package. Absent, a project with a resources strategy still gets an empty `values` file, so
     *   the generated `Res` class exists for the Kotlin that imports it.
     * @param documentJson the document's canonical JSON, present exactly when this project hosts
     *   the generated UI: it is written to `androidApp/src/main/assets/document.json` and
     *   `desktopApp/src/main/resources/document.json`, and its presence is what turns the entry
     *   points from placeholders that prove the module builds into hosts of the generated
     *   `AppRoot`. Absent (no `--document`), the project is today's: an empty `shared` module
     *   behind entry points that show the app name and nothing else.
     * @param assets the bundled payloads read from beside the document, one per variant the
     *   scaffold writes into `composeResources/`. An image variant with no matching asset is
     *   refused rather than skipped, since the generated code names its accessor either way.
     */
    public fun generate(
        spec: ProjectSpec,
        codegen: GeneratedFiles = GeneratedFiles(emptyList()),
        resources: Map<ResourceId, ResourceDecl> = emptyMap(),
        documentJson: String? = null,
        assets: List<ScaffoldAsset> = emptyList(),
    ): GeneratedFiles {
        requireAppName(spec.appName)
        requirePackage(spec.basePackage)
        // A container that has no place in the project this writes is refused before a file
        // exists: the alternative is a tree that looks generated and resolves no graph.
        spec.injection.scaffoldRefusal?.let { reason ->
            throw IllegalArgumentException(reason)
        }
        val hosting: Boolean = documentJson != null
        if (hosting) requireHostable(codegen)

        val android: Boolean = PlatformTag.Android in spec.targetPlatforms
        val desktop: Boolean = PlatformTag.Desktop in spec.targetPlatforms
        val packageDirectory: String = spec.basePackage.replace('.', '/')
        // The strategies' own answer, not a list this file keeps: a strategy that needs a library
        // declares it, and the generated project's catalog and `shared` module follow from that
        // one fact. Sorted so two runs over one spec emit identical files.
        val dependencies: List<GeneratedDependency> =
            (spec.navigation.libraries + spec.state.libraries + spec.injection.libraries)
                .map(::dependency)
                .sortedBy { it.alias }

        val plugins: List<GeneratedPluginEntry> =
            spec.injection.plugins.map(::plugin).sortedBy { it.alias }

        val hostingDependencies: List<GeneratedDependency> =
            if (hosting && android) {
                listOf(
                    GeneratedDependency(
                        alias = "activity-compose",
                        versionKey = "activity-compose",
                        version = ScaffoldVersions.ACTIVITY_COMPOSE,
                        coordinates = "androidx.activity:activity-compose",
                        accessor = "libs.activity.compose",
                    ),
                )
            } else {
                emptyList()
            }

        val files = mutableListOf<GeneratedFile>()
        files += GeneratedFile("settings.gradle.kts", settings(spec, android, desktop))
        files += GeneratedFile("build.gradle.kts", rootBuild(android, desktop, plugins))
        files += GeneratedFile("gradle.properties", GRADLE_PROPERTIES)
        // `gradle/libs.versions.toml` and not `libs.versions.toml`: that is the path Gradle
        // reads a catalog from. A catalog in the project root is a file nothing loads, so
        // every `libs.` accessor in the build scripts is an unresolved reference — which is
        // how the first CI build of a scaffolded project failed.
        files += GeneratedFile(
                "gradle/libs.versions.toml",
                catalog(android, desktop, dependencies + hostingDependencies, plugins),
            )
        files += GeneratedFile(
            "$SHARED_MODULE/build.gradle.kts",
            sharedBuild(spec, android, desktop, dependencies, plugins),
        )
        if (spec.resources.resPackage != null) {
            files += stringsFiles(resources)
        }
        if (hosting) {
            files += GeneratedFile(
                "$SHARED_MODULE/src/commonMain/kotlin/GeneratedApp.kt",
                generatedApp(spec),
            )
        }
        files += assetFiles(resources, assets)

        if (android) {
            files += GeneratedFile("$ANDROID_APP_MODULE/build.gradle.kts", androidAppBuild(spec, hosting))
            files += GeneratedFile("$ANDROID_APP_MODULE/src/main/AndroidManifest.xml", manifest(spec))
            files += GeneratedFile(
                "$ANDROID_APP_MODULE/src/main/kotlin/$packageDirectory/androidapp/MainActivity.kt",
                mainActivity(spec, hosting),
            )
            if (documentJson != null) {
                files += GeneratedFile("$ANDROID_APP_MODULE/src/main/assets/document.json", documentJson)
            }
        }

        if (desktop) {
            files += GeneratedFile("$DESKTOP_APP_MODULE/build.gradle.kts", desktopAppBuild(spec, hosting))
            files += GeneratedFile(
                "$DESKTOP_APP_MODULE/src/main/kotlin/$packageDirectory/desktopapp/Main.kt",
                desktopMain(spec, hosting),
            )
            if (documentJson != null) {
                files += GeneratedFile("$DESKTOP_APP_MODULE/src/main/resources/document.json", documentJson)
            }
        }

        codegen.files.forEach { file ->
            files += GeneratedFile("$SHARED_MODULE/src/commonMain/kotlin/${file.path}", file.content)
        }

        return GeneratedFiles(files)
    }

    /**
     * One catalog entry and one `shared` dependency, as [ScaffoldGenerator] emits both.
     *
     * @property alias the catalog's alias, which is also the library's name in the module it
     *   names — `navigation3-ui` for `navigation3-ui`.
     * @property versionKey the `[versions]` key [alias] refers to.
     * @property version the number that key carries, from [ScaffoldVersions].
     * @property coordinates the module as `group:artifact`, with no version: the version is the
     *   `version.ref` above, so the number exists once in the emitted project too.
     * @property accessor the generated `libs` accessor a build script reads.
     */
    /**
     * [plugin]'s catalog and build-file coordinates.
     *
     * A separate record from [GeneratedDependency] because the two are written to different places
     * and mean different things: a dependency is linked, a plugin changes how the module compiles.
     */
    private data class GeneratedPluginEntry(
        val alias: String,
        val versionKey: String,
        val version: String,
        val id: String,
        val accessor: String,
    )

    private fun plugin(plugin: GeneratedPlugin): GeneratedPluginEntry = when (plugin) {
        GeneratedPlugin.Metro -> GeneratedPluginEntry(
            alias = "metro",
            versionKey = "metro",
            version = ScaffoldVersions.METRO,
            id = "dev.zacsweers.metro",
            accessor = "libs.plugins.metro",
        )
    }

    private data class GeneratedDependency(
        val alias: String,
        val versionKey: String,
        val version: String,
        val coordinates: String,
        val accessor: String,
    )

    /**
     * [library]'s catalog entry.
     *
     * A `when` over the enum rather than a map, so a library added to `GeneratedLibrary` and left
     * unanswered here is a compile error — the failure this module exists to prevent is a
     * generated project that resolves nothing.
     *
     * Each version is read from [ScaffoldVersions], which the build generates from the catalogs
     * it resolves against; none is written here.
     */
    private fun dependency(library: GeneratedLibrary): GeneratedDependency = when (library) {
        GeneratedLibrary.NavigationCompose -> GeneratedDependency(
            alias = "navigation-compose",
            versionKey = "navigationCompose",
            version = ScaffoldVersions.NAVIGATION_COMPOSE,
            coordinates = "org.jetbrains.androidx.navigation:navigation-compose",
            accessor = "libs.navigation.compose",
        )

        GeneratedLibrary.Navigation3 -> GeneratedDependency(
            alias = "navigation3-ui",
            versionKey = "navigation3",
            version = ScaffoldVersions.NAVIGATION3,
            // `navigation3-runtime` — where `NavKey` and `NavEntry` live — comes with it.
            coordinates = "org.jetbrains.androidx.navigation3:navigation3-ui",
            accessor = "libs.navigation3.ui",
        )

        GeneratedLibrary.LifecycleViewModelCompose -> GeneratedDependency(
            alias = "lifecycle-viewmodel-compose",
            versionKey = "lifecycleViewmodelCompose",
            version = ScaffoldVersions.LIFECYCLE_VIEWMODEL_COMPOSE,
            coordinates = "org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose",
            accessor = "libs.lifecycle.viewmodel.compose",
        )

        GeneratedLibrary.Coroutines -> GeneratedDependency(
            alias = "kotlinx-coroutines-core",
            versionKey = "coroutines",
            version = ScaffoldVersions.COROUTINES,
            coordinates = "org.jetbrains.kotlinx:kotlinx-coroutines-core",
            accessor = "libs.kotlinx.coroutines.core",
        )

        GeneratedLibrary.HiltAndroid -> GeneratedDependency(
            alias = "hilt-android",
            versionKey = "hilt",
            version = ScaffoldVersions.HILT,
            coordinates = "com.google.dagger:hilt-android",
            accessor = "libs.hilt.android",
        )

        GeneratedLibrary.HiltNavigationCompose -> GeneratedDependency(
            alias = "hilt-navigation-compose",
            versionKey = "hiltNavigationCompose",
            version = ScaffoldVersions.HILT_NAVIGATION_COMPOSE,
            coordinates = "androidx.hilt:hilt-navigation-compose",
            accessor = "libs.hilt.navigation.compose",
        )

        GeneratedLibrary.MetroRuntime -> GeneratedDependency(
            alias = "metro-runtime",
            versionKey = "metro",
            version = ScaffoldVersions.METRO,
            coordinates = "dev.zacsweers.metro:runtime",
            accessor = "libs.metro.runtime",
        )

        GeneratedLibrary.MetroxViewModelCompose -> GeneratedDependency(
            alias = "metrox-viewmodel-compose",
            versionKey = "metro",
            version = ScaffoldVersions.METRO,
            coordinates = "dev.zacsweers.metro:metrox-viewmodel-compose",
            accessor = "libs.metrox.viewmodel.compose",
        )

        GeneratedLibrary.KoinCore -> GeneratedDependency(
            alias = "koin-core",
            versionKey = "koin",
            version = ScaffoldVersions.KOIN,
            coordinates = "io.insert-koin:koin-core",
            accessor = "libs.koin.core",
        )

        GeneratedLibrary.KoinComposeViewModel -> GeneratedDependency(
            alias = "koin-compose-viewmodel",
            versionKey = "koin",
            version = ScaffoldVersions.KOIN,
            // `KoinApplication` and `koinViewModel()`. It brings `koin-compose` too, whose
            // `koinConfiguration` the generated root calls.
            coordinates = "io.insert-koin:koin-compose-viewmodel",
            accessor = "libs.koin.compose.viewmodel",
        )
    }

    private const val GRADLE_PROPERTIES: String = """org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g
org.gradle.caching=true
org.gradle.parallel=true

kotlin.code.style=official

# A Compose UI on Android is an AndroidX UI; without this AGP refuses the first dependency
# that resolves to an androidx coordinate.
android.useAndroidX=true
"""

    private fun requireAppName(appName: String) {
        require(appName.isNotBlank()) { "a project needs a name" }
        require(APP_NAME.matches(appName)) {
            "app name '$appName' is not usable as a project name: letters, digits, spaces, '.', '-' and '_' only"
        }
    }

    private fun requirePackage(basePackage: String) {
        require(PACKAGE.matches(basePackage)) {
            "base package '$basePackage' is not a Kotlin package: dot-separated identifiers, at least two"
        }
        require(basePackage.split('.').none { it in RESERVED }) {
            "base package '$basePackage' uses a Kotlin keyword as a segment"
        }
    }

    private val APP_NAME: Regex = Regex("""^[A-Za-z0-9][A-Za-z0-9 ._-]*$""")

    private val PACKAGE: Regex = Regex("""^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$""")

    /** Segments Kotlin refuses unquoted, plus the one Gradle reads as a namespace claim. */
    private val RESERVED: Set<String> = setOf("class", "object", "interface", "fun", "val", "var", "package", "import")

    private fun settings(spec: ProjectSpec, android: Boolean, desktop: Boolean): String = buildString {
        appendLine("// Generated by Lutter. Regenerating this project overwrites this file.")
        appendLine()
        appendLine("pluginManagement {")
        appendLine("    repositories {")
        appendLine("        google()")
        appendLine("        gradlePluginPortal()")
        appendLine("        mavenCentral()")
        appendLine("    }")
        appendLine("}")
        appendLine()
        appendLine("dependencyResolutionManagement {")
        appendLine("    repositories {")
        appendLine("        google()")
        appendLine("        mavenCentral()")
        appendLine("    }")
        appendLine("}")
        appendLine()
        // A Gradle project name cannot carry every character an app name can, and the two are
        // the same field on purpose: a project whose root name disagrees with the app is a
        // rename nobody remembers to do twice.
        appendLine("rootProject.name = \"${spec.appName.replace(' ', '-')}\"")
        appendLine()
        appendLine("include(\":$SHARED_MODULE\")")
        if (android) appendLine("include(\":$ANDROID_APP_MODULE\")")
        if (desktop) appendLine("include(\":$DESKTOP_APP_MODULE\")")
    }

    private fun rootBuild(
        android: Boolean,
        desktop: Boolean,
        plugins: List<GeneratedPluginEntry>,
    ): String = buildString {
        appendLine("// Generated by Lutter. `apply false` keeps one plugin classpath for the build.")
        appendLine()
        appendLine("plugins {")
        if (android) {
            appendLine("    alias(libs.plugins.androidApplication) apply false")
            appendLine("    alias(libs.plugins.androidKotlinMultiplatformLibrary) apply false")
        }
        appendLine("    alias(libs.plugins.kotlinMultiplatform) apply false")
        if (desktop) appendLine("    alias(libs.plugins.kotlinJvm) apply false")
        appendLine("    alias(libs.plugins.composeMultiplatform) apply false")
        appendLine("    alias(libs.plugins.composeCompiler) apply false")
        for (entry in plugins) appendLine("    alias(${entry.accessor}) apply false")
        appendLine("}")
    }

    private fun catalog(
        android: Boolean,
        desktop: Boolean,
        dependencies: List<GeneratedDependency>,
        plugins: List<GeneratedPluginEntry>,
    ): String = buildString {
        appendLine("# Generated by Lutter from the catalog this engine builds and tests against.")
        appendLine("# A version here that the engine never resolved is a project nobody has compiled.")
        appendLine()
        appendLine("[versions]")
        appendLine("kotlin = \"${ScaffoldVersions.KOTLIN}\"")
        if (android) appendLine("agp = \"${ScaffoldVersions.AGP}\"")
        appendLine("compose = \"${ScaffoldVersions.COMPOSE}\"")
        appendLine("composeCompiler = \"${ScaffoldVersions.COMPOSE_COMPILER}\"")
        appendLine("jvmTarget = \"${ScaffoldVersions.JVM_TARGET}\"")
        if (android) {
            appendLine("androidCompileSdk = \"${ScaffoldVersions.ANDROID_COMPILE_SDK}\"")
            appendLine("androidMinSdk = \"${ScaffoldVersions.ANDROID_MIN_SDK}\"")
        }
        for (entry in plugins) appendLine("${entry.versionKey} = \"${entry.version}\"")
        for (entry in dependencies) appendLine("${entry.versionKey} = \"${entry.version}\"")
        // The whole table is absent when the strategies need nothing, which is what keeps the
        // default generated project's catalog byte-identical to the one before §15's seams: a
        // feature that adds a table nothing fills would rewrite every golden for no statement.
        if (dependencies.isNotEmpty()) {
            appendLine()
            appendLine("[libraries]")
            for (entry in dependencies) {
                appendLine(
                    "${entry.alias} = { module = \"${entry.coordinates}\", " +
                        "version.ref = \"${entry.versionKey}\" }",
                )
            }
        }
        appendLine()
        appendLine("[plugins]")
        if (android) {
            appendLine(
                "androidApplication = { id = \"com.android.application\", version.ref = \"agp\" }",
            )
            appendLine(
                "androidKotlinMultiplatformLibrary = { id = \"com.android.kotlin.multiplatform.library\", version.ref = \"agp\" }",
            )
        }
        appendLine("kotlinMultiplatform = { id = \"org.jetbrains.kotlin.multiplatform\", version.ref = \"kotlin\" }")
        if (desktop) appendLine("kotlinJvm = { id = \"org.jetbrains.kotlin.jvm\", version.ref = \"kotlin\" }")
        appendLine("composeMultiplatform = { id = \"org.jetbrains.compose\", version.ref = \"compose\" }")
        appendLine("composeCompiler = { id = \"org.jetbrains.kotlin.plugin.compose\", version.ref = \"composeCompiler\" }")
        for (entry in plugins) {
            appendLine(
                "${entry.alias} = { id = \"${entry.id}\", version.ref = \"${entry.versionKey}\" }",
            )
        }
    }

    private fun sharedBuild(
        spec: ProjectSpec,
        android: Boolean,
        desktop: Boolean,
        dependencies: List<GeneratedDependency>,
        plugins: List<GeneratedPluginEntry>,
    ): String = buildString {
        val resourcesPackage: String? = spec.resources.resPackage
        appendLine("// Generated by Lutter. The platform-neutral half of the app: it holds the generated UI")
        appendLine("// and the runtime that renders it, and the two app modules are only entry points.")
        appendLine()
        appendLine("import org.jetbrains.kotlin.gradle.dsl.JvmTarget")
        appendLine()
        appendLine("plugins {")
        appendLine("    alias(libs.plugins.kotlinMultiplatform)")
        if (android) appendLine("    alias(libs.plugins.androidKotlinMultiplatformLibrary)")
        appendLine("    alias(libs.plugins.composeMultiplatform)")
        appendLine("    alias(libs.plugins.composeCompiler)")
        for (entry in plugins) appendLine("    alias(${entry.accessor})")
        appendLine("}")
        appendLine()
        appendLine("kotlin {")
        if (android) {
            appendLine("    android {")
            appendLine("        namespace = \"${spec.basePackage}.shared\"")
            appendLine("        compileSdk = libs.versions.androidCompileSdk.get().toInt()")
            appendLine("        minSdk = libs.versions.androidMinSdk.get().toInt()")
            appendLine()
            appendLine("        compilerOptions {")
            appendLine("            jvmTarget.set(JvmTarget.fromTarget(libs.versions.jvmTarget.get()))")
            appendLine("        }")
            appendLine("    }")
            appendLine()
        }
        if (desktop) {
            appendLine("    jvm(\"desktop\") {")
            appendLine("        compilerOptions {")
            appendLine("            jvmTarget.set(JvmTarget.fromTarget(libs.versions.jvmTarget.get()))")
            appendLine("        }")
            appendLine("    }")
            appendLine()
        }
        appendLine("    sourceSets {")
        appendLine("        commonMain.dependencies {")
        appendLine("            implementation(compose.runtime)")
        appendLine("            implementation(compose.foundation)")
        appendLine("            implementation(compose.material3)")
        // §20:1598: the generated screens import `Res` and its accessors from the package the
        // block below names, and `compose.components.resources` is the artifact that generates
        // them. The shorthand is the deprecated spelling, but the catalog carries no resources
        // alias and the coordinate is the plugin's own — the same wiring
        // `:integration:generated-compile` proves compiles.
        if (resourcesPackage != null) {
            appendLine("            implementation(compose.components.resources)")
        }
        // The generated UI's own dependencies: what the navigation and state strategies it was
        // generated under call. Absent for the default pair, which is why the default project's
        // build file is unchanged by this feature.
        for (entry in dependencies) appendLine("            implementation(${entry.accessor})")
        appendLine("        }")
        if (desktop) {
            appendLine()
            appendLine("        val desktopMain by getting {")
            appendLine("            dependencies {")
            appendLine("                implementation(compose.desktop.currentOs)")
            appendLine("            }")
            appendLine("        }")
        }
        appendLine("    }")
        appendLine("}")
        // §20:1598's resource half, wired only when a strategy names a package: the plugin
        // generates `Res` into it, and the resource directory the scaffold writes is what it
        // reads. The default project emits neither, the same way it emits no `[libraries]`.
        if (resourcesPackage != null) {
            appendLine()
            appendLine("compose {")
            appendLine("    resources {")
            appendLine("        packageOfResClass = \"$resourcesPackage\"")
            appendLine("    }")
            appendLine("}")
        }
    }

    private fun androidAppBuild(spec: ProjectSpec, hosting: Boolean): String = buildString {
        appendLine("// Generated by Lutter. No `org.jetbrains.kotlin.android`: AGP 9 compiles Kotlin itself,")
        appendLine("// and applying the old plugin beside it is a build failure rather than a warning.")
        appendLine("// No `kotlin { compilerOptions { jvmTarget } }` either: built-in Kotlin takes it from")
        appendLine("// `compileOptions.targetCompatibility`, so setting both would be one number twice.")
        appendLine()
        appendLine("plugins {")
        appendLine("    alias(libs.plugins.androidApplication)")
        if (hosting) {
            appendLine("    alias(libs.plugins.composeMultiplatform)")
            appendLine("    alias(libs.plugins.composeCompiler)")
        }
        appendLine("}")
        appendLine()
        appendLine("android {")
        appendLine("    namespace = \"${spec.basePackage}.androidapp\"")
        appendLine("    compileSdk = libs.versions.androidCompileSdk.get().toInt()")
        appendLine()
        appendLine("    defaultConfig {")
        appendLine("        applicationId = \"${spec.basePackage}\"")
        appendLine("        minSdk = libs.versions.androidMinSdk.get().toInt()")
        appendLine("        targetSdk = libs.versions.androidCompileSdk.get().toInt()")
        appendLine("        versionCode = 1")
        appendLine("        versionName = \"1.0\"")
        appendLine("    }")
        appendLine()
        appendLine("    compileOptions {")
        appendLine("        sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())")
        appendLine("        targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())")
        appendLine("    }")
        if (hosting) {
            appendLine()
            appendLine("    buildFeatures {")
            appendLine("        compose = true")
            appendLine("    }")
        }
        appendLine("}")
        appendLine()
        appendLine("dependencies {")
        appendLine("    implementation(project(\":$SHARED_MODULE\"))")
        if (hosting) {
            appendLine("    implementation(libs.activity.compose)")
        }
        appendLine("}")
    }

    private fun manifest(spec: ProjectSpec): String = buildString {
        appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
        appendLine("<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">")
        appendLine()
        appendLine("    <application")
        appendLine("        android:label=\"${spec.appName}\"")
        appendLine("        android:theme=\"@android:style/Theme.Material.Light.NoActionBar\">")
        appendLine("        <activity")
        appendLine("            android:name=\"${spec.basePackage}.androidapp.MainActivity\"")
        appendLine("            android:exported=\"true\">")
        appendLine("            <intent-filter>")
        appendLine("                <action android:name=\"android.intent.action.MAIN\" />")
        appendLine("                <category android:name=\"android.intent.category.LAUNCHER\" />")
        appendLine("            </intent-filter>")
        appendLine("        </activity>")
        appendLine("    </application>")
        appendLine()
        appendLine("</manifest>")
    }

    private fun mainActivity(spec: ProjectSpec, hosting: Boolean): String =
        if (hosting) {
            """package ${spec.basePackage}.androidapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import ${spec.basePackage}.generated.GeneratedAppRoot

/**
 * The Android entry point: hosts the generated UI from `shared/`.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { GeneratedAppRoot() }
    }
}
"""
        } else {
            """package ${spec.basePackage}.androidapp

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

/**
 * The Android entry point. No document was scaffolded with this project, so there is
 * no generated UI to host: scaffold with `--document` to host it here.
 */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply { text = "${spec.appName}" })
    }
}
"""
        }

    private fun desktopAppBuild(spec: ProjectSpec, hosting: Boolean): String = buildString {
        if (hosting) {
            appendLine("// Generated by Lutter. A plain JVM application hosting the generated UI from the")
            appendLine("// shared module.")
        } else {
            appendLine("// Generated by Lutter. A plain JVM application. No document was scaffolded with")
            appendLine("// this project, so its `main` only prints the app name.")
        }
        appendLine()
        appendLine("import org.jetbrains.kotlin.gradle.dsl.JvmTarget")
        appendLine()
        appendLine("plugins {")
        appendLine("    alias(libs.plugins.kotlinJvm)")
        if (hosting) {
            appendLine("    alias(libs.plugins.composeMultiplatform)")
            appendLine("    alias(libs.plugins.composeCompiler)")
        }
        appendLine("    application")
        appendLine("}")
        appendLine()
        appendLine("application {")
        appendLine("    mainClass.set(\"${spec.basePackage}.desktopapp.MainKt\")")
        appendLine("}")
        appendLine()
        appendLine("// Both compilers, one number. Kotlin takes its target from the catalog, so Java has")
        appendLine("// to as well: left alone, `compileJava` follows the JDK that runs Gradle (21 in CI)")
        appendLine("// and the build fails on \"inconsistent JVM-target compatibility\" before any code is")
        appendLine("// compiled. The same failure this repository already hit in `:tools:cli`.")
        appendLine("java {")
        appendLine("    sourceCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())")
        appendLine("    targetCompatibility = JavaVersion.toVersion(libs.versions.jvmTarget.get())")
        appendLine("}")
        appendLine()
        appendLine("kotlin {")
        appendLine("    compilerOptions {")
        appendLine("        jvmTarget.set(JvmTarget.fromTarget(libs.versions.jvmTarget.get()))")
        appendLine("    }")
        appendLine("}")
        appendLine()
        appendLine("dependencies {")
        appendLine("    implementation(project(\":$SHARED_MODULE\"))")
        if (hosting) {
            appendLine("    implementation(compose.desktop.currentOs)")
        }
        appendLine("}")
    }

    private fun desktopMain(spec: ProjectSpec, hosting: Boolean): String =
        if (hosting) {
            """package ${spec.basePackage}.desktopapp

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import ${spec.basePackage}.generated.GeneratedAppRoot

/**
 * The desktop entry point: a window over the generated UI from `shared/`.
 */
fun main() = application {
    Window(onCloseRequest = ::exitApplication, title = "${spec.appName}") {
        GeneratedAppRoot()
    }
}
"""
        } else {
            """package ${spec.basePackage}.desktopapp

fun main() {
    // No document was scaffolded with this project, so there is no generated UI to show yet.
    println("${spec.appName} - generated by Lutter. The shared module carries the UI.")
}
"""
        }

    /**
     * The entry host in `shared/`: builds the navigator where the strategy is known once,
     * so each app module's entry point stays platform-only.
     */
    private fun generatedApp(spec: ProjectSpec): String =
        if (spec.navigation is NavigationCompose) {
            """package ${spec.basePackage}.generated

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.navigation.compose.rememberNavController
import ${spec.basePackage}.AppRoot

/**
 * Hosts the generated [AppRoot] in a [MaterialTheme].
 */
@Composable
fun GeneratedAppRoot() {
    val navigator = rememberNavController()
    MaterialTheme {
        AppRoot(navigator = navigator)
    }
}
"""
        } else {
            """package ${spec.basePackage}.generated

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import ${spec.basePackage}.AppNavigator
import ${spec.basePackage}.AppRoot

/**
 * Hosts the generated [AppRoot] in a [MaterialTheme].
 */
@Composable
fun GeneratedAppRoot() {
    val navigator = remember { AppNavigator() }
    MaterialTheme {
        AppRoot(navigator = navigator)
    }
}
"""
        }

    /**
     * Refuses a document whose `AppRoot` demands params the scaffolded host does not supply.
     * The params are read from the emitted `App.kt`, since codegen owns that shape.
     */
    private fun requireHostable(codegen: GeneratedFiles) {
        val app: String = codegen.files.firstOrNull { it.path == "App.kt" }?.content ?: return
        val unsupported: List<String> =
            appRootParameters(app).orEmpty().filter { it !in HOSTABLE_PARAMETERS }
        require(unsupported.isEmpty()) {
            "the generated AppRoot demands parameter(s) ${unsupported.joinToString(", ")}, which " +
                "the scaffolded entry points do not supply yet: host, snackbar and dialog " +
                "receivers are not wired by the scaffold"
        }
    }

    /** The parameter names of the `AppRoot` declaration in [app], or null when there is none. */
    private fun appRootParameters(app: String): List<String>? {
        val start: Int = app.indexOf("fun AppRoot(")
        if (start < 0) return null
        val open: Int = app.indexOf('(', start)
        val close: Int = app.indexOf(')', open)
        if (open < 0 || close < 0) return null
        return app.substring(open + 1, close)
            .split(',')
            .map { it.substringBefore('=').substringBefore(':').trim() }
            .filter { it.isNotEmpty() }
    }

    private val HOSTABLE_PARAMETERS: Set<String> = setOf("navigator", "modifier")

    /**
     * The base `values/strings.xml` for [resources]' string declarations.
     *
     * One entry per [ResourceKind.String] declaration whose unqualified variant holds a
     * [ResourceSource.Text]: that is the variant an empty environment selects, and the only one
     * the base `values/` directory can carry. Locale directories are Phase 23's, so a string with
     * no unqualified text is refused instead of being written under the wrong locale — the
     * generated code references the accessor whatever this file holds, and a missing entry is a
     * compile error nobody can trace back to the document.
     *
     * Entries are sorted by name so two runs over one document emit the same bytes, which is the
     * same determinism obligation the rest of this module keeps.
     */
    /**
     * The `strings.xml` files: the base `values/` for the locale-less variants, and one
     * `values-<tag>/` per locale any string or plural declaration carries (D46).
     */
    private fun stringsFiles(resources: Map<ResourceId, ResourceDecl>): List<GeneratedFile> {
        val base: String = "$SHARED_MODULE/src/commonMain/composeResources"
        val files: MutableList<GeneratedFile> = mutableListOf(
            GeneratedFile("$base/values/strings.xml", stringsXml(resources, localeTag = null)),
        )
        val tags: List<String> = resources.values
            .filter { it.kind == ResourceKind.String || it.kind == ResourceKind.Plural }
            .flatMap { decl -> decl.variants }
            .flatMap { variant -> variant.qualifiers.filterIsInstance<Qualifier.Locale>().map { it.tag } }
            .distinct()
            .sorted()
        for (tag in tags) {
            files += GeneratedFile(
                "$base/values-${androidQualifier(tag)}/strings.xml",
                stringsXml(resources, localeTag = tag),
            )
        }
        return files
    }

    private fun stringsXml(resources: Map<ResourceId, ResourceDecl>, localeTag: String?): String {
        fun variantFor(decl: ResourceDecl): ResourceVariant? =
            decl.variants.firstOrNull { variant ->
                val locales: List<Qualifier.Locale> =
                    variant.qualifiers.filterIsInstance<Qualifier.Locale>()
                if (localeTag == null) {
                    locales.isEmpty()
                } else {
                    locales.singleOrNull()?.tag == localeTag && variant.qualifiers.size == 1
                }
            }

        val strings: List<Pair<String, String>> =
            resources.values
                .filter { it.kind == ResourceKind.String }
                .sortedBy { it.name }
                .mapNotNull { decl ->
                    val variant: ResourceVariant = variantFor(decl) ?: run {
                        if (localeTag == null) {
                            throw IllegalArgumentException(
                                "resource '${decl.id}' is a string with no unqualified variant, " +
                                    "and the base 'values/' file has nothing to fall back to",
                            )
                        }
                        return@mapNotNull null
                    }
                    val text = variant.source as? ResourceSource.Text
                        ?: throw IllegalArgumentException(
                            "resource '${decl.id}' is a string whose unqualified variant is not text, and " +
                                "the scaffold writes only text strings",
                        )
                    decl.name to text.value
                }
        val duplicated: String? =
            strings.groupBy { it.first }.entries.firstOrNull { it.value.size > 1 }?.key
        require(duplicated == null) {
            "two string resources are named '$duplicated', and compose-resources refuses a " +
                "duplicate entry"
        }
        val plurals: List<Pair<String, Map<PluralCategory, String>>> =
            resources.values
                .filter { it.kind == ResourceKind.Plural }
                .sortedBy { it.name }
                .mapNotNull { decl ->
                    val variant: ResourceVariant = variantFor(decl) ?: return@mapNotNull null
                    decl.name to variant.plurals
                }
        val duplicatedPlural: String? =
            plurals.groupBy { it.first }.entries.firstOrNull { it.value.size > 1 }?.key
        require(duplicatedPlural == null) {
            "two plural resources are named '$duplicatedPlural', and compose-resources refuses a " +
                "duplicate entry"
        }
        return buildString {
            appendLine("<?xml version=\"1.0\" encoding=\"utf-8\"?>")
            appendLine("<resources>")
            for ((name, value) in strings) {
                appendLine("    <string name=\"${escapeAttribute(name)}\">${escapeText(value)}</string>")
            }
            for ((name, forms) in plurals) {
                appendLine("    <plurals name=\"${escapeAttribute(name)}\">")
                for ((category, form) in forms.entries.sortedBy { it.key.ordinal }) {
                    appendLine(
                        "        <item quantity=\"${categoryQuantity(category)}\">" +
                            "${escapeText(form)}</item>",
                    )
                }
                appendLine("    </plurals>")
            }
            appendLine("</resources>")
        }
    }

    /** The Android `quantity` spelling of a CLDR category. */
    private fun categoryQuantity(category: PluralCategory): String = when (category) {
        PluralCategory.Zero -> "zero"
        PluralCategory.One -> "one"
        PluralCategory.Two -> "two"
        PluralCategory.Few -> "few"
        PluralCategory.Many -> "many"
        PluralCategory.Other -> "other"
    }

    /**
     * The Android resource qualifier for a BCP-47 [tag]: `es`, `es-rES`, or the `b+` form
     * when the tag carries a script or further subtags a single `-r` cannot spell.
     */
    private fun androidQualifier(tag: String): String {
        val parts: List<String> = tag.replace('_', '-').split('-').filter { it.isNotEmpty() }
        if (parts.size <= 1) return parts.firstOrNull()?.lowercase() ?: tag
        val rest: List<String> = parts.drop(1)
        val hasScript: Boolean = rest.any { it.length == 4 && it.all(Char::isLetter) }
        val regionLike: Boolean = rest.size == 1 &&
            ((rest[0].length == 2 && rest[0].all(Char::isLetter)) ||
                (rest[0].length == 3 && rest[0].all(Char::isDigit)))
        if (!hasScript && regionLike) {
            return parts[0].lowercase() + "-r" + rest[0].uppercase()
        }
        return parts.joinToString(separator = "+", prefix = "b+") { part ->
            when {
                part.length == 4 && part.all(Char::isLetter) ->
                    part.lowercase().replaceFirstChar { it.titlecase() }
                part.length == 2 && part.all(Char::isLetter) && parts.indexOf(part) > 0 ->
                    part.uppercase()
                else -> part.lowercase()
            }
        }
    }

    /**
     * [value] as XML character data.
     *
     * The three entities every XML parser needs; compose-resources explicitly does not want
     * Android's `@`/`?`/quote escaping on top of them.
     */
    private fun escapeText(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** [value] as an XML attribute value: [escapeText] plus the quote that would end it. */
    private fun escapeAttribute(value: String): String = escapeText(value).replace("\"", "&quot;")

    /**
     * The composeResources files for [resources]' image and font declarations, one per
     * supplied [assets] entry. A variant with no matching asset is refused: generated code
     * names an accessor whose file must exist or the generated project does not compile.
     */
    private fun assetFiles(
        resources: Map<ResourceId, ResourceDecl>,
        assets: List<ScaffoldAsset>,
    ): List<GeneratedFile> {
        val decls: List<ResourceDecl> = resources.values
            .filter { it.kind == ResourceKind.Image || it.kind == ResourceKind.Font }
            .sortedBy { it.id.value }
        val declIds: Set<ResourceId> = decls.map { it.id }.toSet()
        for (asset in assets) {
            require(asset.resource in declIds) {
                "asset for resource '${asset.resource}' has no image or font declaration to land in"
            }
        }
        val files = mutableListOf<GeneratedFile>()
        for (decl in decls) {
            for (variant in decl.variants) {
                val asset: ScaffoldAsset = assets.singleOrNull {
                    it.resource == decl.id && it.qualifiers == variant.qualifiers
                } ?: throw IllegalArgumentException(
                    "resource '${decl.id}' is a ${decl.kind.name.lowercase()} variant (${variant.qualifiers}) the scaffold has no bytes for",
                )
                val extension: String = asset.extension.lowercase()
                    .ifEmpty { sniffExtension(decl, asset.bytes) }
                val extensions: Set<String> =
                    if (decl.kind == ResourceKind.Image) IMAGE_EXTENSIONS else FONT_EXTENSIONS
                require(extension in extensions) {
                    "resource '${decl.id}' asset extension '$extension' is not a ${decl.kind.name.lowercase()} type (${extensions.joinToString(", ")})"
                }
                val dir: String = when (decl.kind) {
                    ResourceKind.Image -> drawableDir(decl, variant.qualifiers)
                    else -> fontDir(decl, variant.qualifiers)
                }
                files += GeneratedFile(
                    "$SHARED_MODULE/src/commonMain/composeResources/$dir/${decl.name}.$extension",
                    asset.bytes,
                )
            }
        }
        val duplicated: String? =
            files.groupBy { it.path }.entries.firstOrNull { it.value.size > 1 }?.key
        require(duplicated == null) { "two assets write '$duplicated'" }
        return files
    }

    /** The composeResources directory for an image variant: base, or its density bucket. */
    private fun drawableDir(decl: ResourceDecl, qualifiers: Set<Qualifier>): String {
        if (qualifiers.isEmpty()) return "drawable"
        val densities: List<Qualifier.Density> = qualifiers.filterIsInstance<Qualifier.Density>()
        require(qualifiers.size == 1 && densities.size == 1) {
            "resource '${decl.id}' is an image with qualifiers $qualifiers, and the scaffold " +
                "writes only unqualified or density-qualified drawable variants"
        }
        return "drawable-" + densityBucket(densities.single().dpi)
    }

    /** The composeResources directory for a font variant: fonts have no density buckets. */
    private fun fontDir(decl: ResourceDecl, qualifiers: Set<Qualifier>): String {
        require(qualifiers.isEmpty()) {
            "resource '${decl.id}' is a font with qualifiers $qualifiers, and the scaffold " +
                "writes only unqualified font variants"
        }
        return "font"
    }

    /** The type [bytes] sniff to from their magic bytes, or a refusal naming [decl]. */
    private fun sniffExtension(decl: ResourceDecl, bytes: ByteArray): String {
        fun has(vararg prefix: Int): Boolean =
            bytes.size >= prefix.size && prefix.indices.all { bytes[it] == prefix[it].toByte() }
        val sniffed: String? = when {
            has(0x89, 0x50, 0x4E, 0x47) -> "png"
            has(0xFF, 0xD8, 0xFF) -> "jpg"
            bytes.size >= 2 && bytes[0] == 'B'.code.toByte() && bytes[1] == 'M'.code.toByte() -> "bmp"
            bytes.size >= 12 &&
                bytes.copyOfRange(0, 4).decodeToString() == "RIFF" &&
                bytes.copyOfRange(8, 12).decodeToString() == "WEBP" -> "webp"
            has(0x00, 0x01, 0x00, 0x00) || has(0x74, 0x72, 0x75, 0x65) -> "ttf"
            has(0x4F, 0x54, 0x54, 0x4F) -> "otf"
            bytes.firstOrNull { it > 0x20 } == '<'.code.toByte() -> "xml"
            else -> null
        }
        return sniffed ?: throw IllegalArgumentException(
            "resource '${decl.id}' asset bytes are not a recognised ${decl.kind.name.lowercase()} type",
        )
    }

    private fun densityBucket(dpi: Int): String = when {
        dpi <= 120 -> "ldpi"
        dpi <= 160 -> "mdpi"
        dpi <= 240 -> "hdpi"
        dpi <= 320 -> "xhdpi"
        dpi <= 480 -> "xxhdpi"
        else -> "xxxhdpi"
    }

    private val IMAGE_EXTENSIONS: Set<String> = setOf("png", "jpg", "jpeg", "bmp", "webp", "xml")

    private val FONT_EXTENSIONS: Set<String> = setOf("ttf", "otf")
}
