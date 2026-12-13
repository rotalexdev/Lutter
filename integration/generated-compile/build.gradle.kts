import com.android.build.api.dsl.KotlinMultiplatformAndroidHostTestCompilation
import javax.inject.Inject
import org.gradle.api.tasks.testing.Test
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

plugins {
    id("lutter.kmp.compose")

    alias(libs.plugins.metro)
}

private object ResPkgs {
    const val PACKAGE = "dev.rotalex.lutter.generated.resources"
}

compose {
    resources {
        packageOfResClass = ResPkgs.PACKAGE
    }
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.freeCompilerArgs.set(
        compilerOptions.freeCompilerArgs.get().filterNot { it == "-Werror" },
    )
}

dependencies {
    commonMainImplementation(project(":core:model"))
    commonMainImplementation(project(":core:schema"))
    commonMainImplementation(project(":core:serialization"))
    commonMainImplementation(project(":core:interpreter"))
    commonMainImplementation(project(":core:analysis"))
    commonMainImplementation(project(":core:editing"))
    commonMainImplementation(project(":core:codegen"))
    commonMainImplementation(project(":core:runtime"))
    commonMainImplementation(project(":core:builtins"))
    commonMainImplementation(project(":core:builtins-compose"))

    commonMainImplementation(rootLibs.jetbrains.compose.ui)
    commonMainImplementation(rootLibs.jetbrains.compose.foundation)
    commonMainImplementation(rootLibs.jetbrains.compose.material3)
    commonMainImplementation(rootLibs.jetbrains.compose.material.icons.extended)

    commonMainImplementation(compose.components.resources)

    commonMainApi(libs.navigation.compose)
    commonMainApi(libs.navigation3.ui)
    commonMainApi(libs.lifecycle.viewmodel.compose)

    commonMainApi(libs.kotlinx.coroutines.core)

    commonMainApi(libs.koin.core)
    commonMainApi(libs.koin.compose.viewmodel)
    commonMainApi(libs.metro.runtime)
    commonMainApi(libs.metrox.viewmodel.compose)

    desktopTestImplementation(compose.desktop.uiTestJUnit4)

    androidHostTestImplementation(libs.robolectric)
    androidHostTestImplementation(libs.androidx.ui.test.junit4)

    androidHostTestImplementation(libs.androidx.ui.test.manifest)

    desktopTestImplementation(compose.desktop.currentOs)

    commonTestImplementation(project(":core:test-support"))
}

val cliRuntime by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    add(cliRuntime.name, project(":tools:cli"))
}

val fuzzRuntime by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    add(fuzzRuntime.name, project(":core:test-support"))
}

abstract class GenerateFixtures : DefaultTask() {
    @get:InputDirectory
    abstract val fixtures: DirectoryProperty

    @get:OutputDirectory
    abstract val generated: DirectoryProperty

    @get:Classpath
    abstract val cliClasspath: ConfigurableFileCollection

    /** The object the document constants are declared as, so two runs cannot collide. */
    @get:Input
    abstract val documentsObject: Property<String>

    /** False where a screen needs a receiver the registry has no way to supply. */
    @get:Input
    abstract val emitsRegistry: Property<Boolean>

    @get:Inject
    abstract val exec: ExecOperations

    @TaskAction
    fun run() {
        val out = generated.get().asFile
        out.mkdirs()
        val screens = mutableMapOf<String, String>()
        val texts = mutableMapOf<String, String>()
        val files = fixtures.get().asFile.listFiles { file -> file.extension == "json" }
            ?.sortedBy { it.name } ?: emptyList()
        for (file in files) {
            val id = file.nameWithoutExtension
            val pkg = "dev.rotalex.lutter.generated." + id.replace(Regex("[^A-Za-z0-9_]"), "_")
            exec.javaexec {
                classpath = cliClasspath
                mainClass.set("dev.rotalex.lutter.cli.MainKt")
                args("generate", file.absolutePath, "--out", File(out, id).absolutePath, "--package", pkg, "--resources-package", ResPkgs.PACKAGE)
            }
            val text = file.readText()
            require(!text.contains("\"\"\"")) { "Fixture '$id' holds a triple quote, which raw strings cannot carry" }
            texts[id] = text.replace("$", "$" + "{'$'}")
            if (emitsRegistry.get()) screens[id] = firstScreen(pkg, text)
        }
        File(out, documentsObject.get() + ".kt").writeText(documentsFile(documentsObject.get(), texts))
        if (emitsRegistry.get()) File(out, "GeneratedFixtures.kt").writeText(registryFile(screens))
    }

    private fun firstScreen(pkg: String, text: String): String {
        val root = groovy.json.JsonSlurper().parseText(text) as Map<*, *>
        val pages = (root["payload"] as Map<*, *>)["pages"] as Map<*, *>
        val first = pages.entries.sortedBy { it.key as String }.first().value as Map<*, *>
        return "$pkg.screens." + (first["name"] as String) + "Screen"
    }

    private fun documentsFile(name: String, texts: Map<String, String>): String = buildString {
        appendLine("// Generated by generateFixtures. Do not edit.")
        appendLine("package dev.rotalex.lutter.generated.compile")
        appendLine()
        appendLine("public object $name {")
        appendLine("    private val byId: Map<String, String> = mapOf(")
        for ((id, text) in texts) appendLine("        \"$id\" to \"\"\"$text\"\"\",")
        appendLine("    )")
        appendLine()
        appendLine("    public val ids: List<String> = byId.keys.sorted()")
        appendLine()
        appendLine("    public fun json(id: String): String =")
        appendLine("        byId[id] ?: throw IllegalArgumentException(\"No fixture '\$id'\")")
        appendLine("}")
    }

    private fun registryFile(screens: Map<String, String>): String = buildString {
        appendLine("// Generated by generateFixtures. Do not edit.")
        appendLine("package dev.rotalex.lutter.generated.compile")
        appendLine()
        appendLine("import androidx.compose.runtime.Composable")
        appendLine("import androidx.compose.ui.Modifier")
        appendLine()
        appendLine("public object GeneratedFixtures {")
        appendLine("    public val all: Map<String, @Composable (Modifier) -> Unit> = mapOf(")
        for ((id, screen) in screens) appendLine("        \"$id\" to { modifier -> $screen(modifier) },")
        appendLine("    )")
        appendLine("}")
    }
}

val generateFixtures by tasks.register<GenerateFixtures>("generateFixtures") {
    fixtures.set(layout.projectDirectory.dir("fixtures"))
    generated.set(layout.buildDirectory.dir("generated/lutter"))
    cliClasspath.from(cliRuntime)
    documentsObject.set("FixtureDocuments")
    emitsRegistry.set(true)
}

val generateNavigatingFixtures by tasks.register<GenerateFixtures>("generateNavigatingFixtures") {
    fixtures.set(layout.projectDirectory.dir("fixtures-navigating"))
    generated.set(layout.buildDirectory.dir("generated/lutter-navigating"))
    cliClasspath.from(cliRuntime)
    documentsObject.set("NavigatingFixtureDocuments")
    emitsRegistry.set(false)
}

abstract class GenerateStrategyFixtures : DefaultTask() {

    /** The fixtures to compile, by file name — both directories' documents are read. */
    @get:InputDirectory
    abstract val fixtures: DirectoryProperty

    @get:InputDirectory
    abstract val navigatingFixtures: DirectoryProperty

    /**
 * The fixtures whose screens take a parameter the shared registry cannot supply.
 *
 * An external declaration's screen reads `host` for its default, exactly as a navigating
 * screen reads the navigator its handler closed over, so this directory is generated for the
 * strategy task alone and never reaches the registry.
 */
    @get:InputDirectory
    abstract val hostedFixtures: DirectoryProperty

    @get:OutputDirectory
    abstract val generated: DirectoryProperty

    @get:Classpath
    abstract val cliClasspath: ConfigurableFileCollection

    /** What each variant's package hangs off; the variant's name is appended to it. */
    @get:Input
    abstract val basePackage: Property<String>

    @get:Inject
    abstract val exec: ExecOperations

    @TaskAction
    fun run() {
        val out = generated.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        val documents = documents()
        check(documents.isNotEmpty()) { "No fixture to compile under any strategy" }
        for (variant in VARIANTS) {
            val chosen: List<Pair<String, File>> = variant.fixtures?.let { names ->
                names.map { name -> name to documentNamed(name) }
            } ?: documents
            for ((id, document) in chosen) {
                val pkg = "${basePackage.get()}.${variant.packageSegment}.${id.replace(Regex("[^A-Za-z0-9_]"), "_")}"
                val target = File(out, "${variant.packageSegment}/$id")
                exec.javaexec {
                    classpath = cliClasspath
                    mainClass.set("dev.rotalex.lutter.cli.MainKt")
                    args(
                        "generate", document.absolutePath,
                        "--out", target.absolutePath,
                        "--package", pkg,
                        "--resources-package", ResPkgs.PACKAGE,
                        "--navigation", variant.navigation,
                        "--state", variant.state,
                        "--injection", variant.injection,
                    )
                }
                check(target.listFiles()?.isNotEmpty() == true) {
                    "Fixture '$id' generated nothing under ${variant.packageSegment}"
                }
            }
        }
    }

    /**
 * The two documents this task compiles, by file name.
 *
 * Read from both directories with the same non-recursive rule the other tasks use, and looked
 * up by name so a renamed fixture fails here with the name it asked for rather than silently
 * compiling a different one.
 */
    private fun documents(): List<Pair<String, File>> =
        FIXTURE_NAMES.map { name -> name to documentNamed(name) }

    /** One fixture by name, in any of the three directories this task reads. */
    private fun documentNamed(name: String): File =
        (
            jsonIn(fixtures.get().asFile) +
                jsonIn(navigatingFixtures.get().asFile) +
                jsonIn(hostedFixtures.get().asFile)
            )
            .firstOrNull { (id, _) -> id == name }
            ?.second
            ?: error("Fixture '$name' is not in any fixture directory")

    private fun jsonIn(directory: File): List<Pair<String, File>> =
        (directory.listFiles { file -> file.extension == "json" }?.sortedBy { it.name } ?: emptyList())
            .map { it.nameWithoutExtension to it }

    /** One row of the matrix: a package segment and the two flags that select it. */
    private data class Variant(
        val packageSegment: String,
        val navigation: String,
        val state: String,
        val injection: String = "none",
        /** The fixtures this row compiles, by name. Null means the two every row shares. */
        val fixtures: List<String>? = null,
    )

    private companion object {
        /**
 * What is compiled, and why not the full 3×2 matrix: `simple` + `snapshot` is the default
 * pair every other build in this repository already compiles, and the two remaining
 * combinations (`navigation-compose` + `viewmodel`, `navigation3` + `snapshot`) differ from
 * a row below only in a substitution each of those rows already proves.
 *
 * One injection row and not the matrix: `koin` is refused for a remembered holder, so
 * `viewmodel` is the only state strategy it pairs with, and the pair is worth compiling
 * because the container's Kotlin is the one thing here no unit test can resolve.
 */
        val VARIANTS: List<Variant> = listOf(
            Variant("navigationcompose", "navigation-compose", "snapshot"),
            Variant("navigation3", "navigation3", "snapshot"),
            Variant("viewmodel", "simple", "viewmodel"),
            Variant("navigation3viewmodel", "navigation3", "viewmodel"),
            Variant("viewmodelkoin", "simple", "viewmodel", injection = "koin"),
            Variant("viewmodelmetro", "simple", "viewmodel", injection = "metro"),

            Variant("externalstate", "simple", "viewmodel", fixtures = listOf("external_state")),
        )

        /** A navigating fixture and a stateful one; see the comment above the task. */
        val FIXTURE_NAMES: List<String> = listOf("button_navigate", "text_field_state")
    }
}

val generateStrategyFixtures by tasks.register<GenerateStrategyFixtures>("generateStrategyFixtures") {
    group = "build"
    description = "Generates the conformance fixtures under each navigation, state and injection " +
        "strategy, so compiling this module proves each strategy's emission resolves."
    fixtures.set(layout.projectDirectory.dir("fixtures"))
    navigatingFixtures.set(layout.projectDirectory.dir("fixtures-navigating"))
    hostedFixtures.set(layout.projectDirectory.dir("fixtures-hosted"))
    generated.set(layout.buildDirectory.dir("generated/lutter-strategies"))
    cliClasspath.from(cliRuntime)
    basePackage.set("dev.rotalex.lutter.strategies")
}

abstract class GenerateCodegenGoldens : DefaultTask() {
    @get:InputDirectory
    abstract val fixtures: DirectoryProperty

    @get:InputDirectory
    abstract val navigatingFixtures: DirectoryProperty

    @get:OutputDirectory
    abstract val goldens: DirectoryProperty

    /**
 * Where the CLI writes before it is read back.
 *
 * A real output rather than a temp directory so Gradle owns its lifetime, and emptied per
 * fixture so a file a previous run left behind cannot be read as one this run generated.
 */
    @get:OutputDirectory
    abstract val staged: DirectoryProperty

    @get:Classpath
    abstract val cliClasspath: ConfigurableFileCollection

    /** The prefix `GenerateFixtures` hands the CLI; the golden is that command's output verbatim. */
    @get:Input
    abstract val packagePrefix: Property<String>

    @get:Inject
    abstract val exec: ExecOperations

    @TaskAction
    fun run() {
        val goldensDir = goldens.get().asFile
        goldensDir.mkdirs()
        val stageRoot = staged.get().asFile
        for ((id, document) in documents()) {
            val out = File(stageRoot, id)
            out.deleteRecursively()
            out.mkdirs()
            exec.javaexec {
                classpath = cliClasspath
                mainClass.set("dev.rotalex.lutter.cli.MainKt")
                args("generate", document.absolutePath, "--out", out.absolutePath, "--package", packageName(id), "--resources-package", ResPkgs.PACKAGE)
            }
            val files = generatedIn(out)
            check(files.isNotEmpty()) { "Fixture '$id' generated no files, so there is nothing to pin" }
            val golden = goldenText(files)
            checkSanctions(id, files, golden)
            File(goldensDir, "${id}.golden").writeText(golden, Charsets.UTF_8)
            logger.lifecycle("generateCodegenGoldens: wrote ${id}.golden (${golden.length} characters)")
        }
    }

    /**
 * Every fixture on disk, from both directories, in a stable order and without a duplicate.
 *
 * Both directories rather than one because `GenerateFixtures` reads both and there is no
 * directory holding all eleven: the navigating fixture is separate because its screen takes a
 * receiver the shared registry cannot supply. Two same-named fixtures across them would have
 * the second silently overwrite the first's golden, so the collision is refused here.
 */
    private fun documents(): List<Pair<String, File>> {
        val found = jsonIn(fixtures.get().asFile) + jsonIn(navigatingFixtures.get().asFile)
        val ids = found.map { (id, _) -> id }
        check(ids.size == ids.toSet().size) { "The two fixture directories hold the same fixture: $ids" }
        return found.sortedBy { (id, _) -> id }
    }

    /**
 * `*.json` directly in [directory], and nothing below it.
 *
 * Non-recursive with the extension filter, which is `GenerateFixtures`' own line: the two
 * tasks have to see the same eleven documents, and the way to guarantee that is to spell the
 * selection the same way twice rather than to agree about it.
 */
    private fun jsonIn(directory: File): List<Pair<String, File>> {
        val files: List<File> = directory.listFiles { file -> file.extension == "json" }
            ?.sortedBy { it.name } ?: emptyList()
        return files.map { it.nameWithoutExtension to it }
    }

    /** The same derivation `GenerateFixtures` uses, and `CodegenGoldenTest` spells without. */
    private fun packageName(id: String): String =
        packagePrefix.get() + id.replace(Regex("[^A-Za-z0-9_]"), "_")

    /**
 * What the CLI wrote under [root], as `path to text`, in the order `GeneratedFiles` sorts them.
 *
 * The paths are `/`-joined and the list is sorted on the path alone, which is exactly what
 * `GeneratedFiles.files` does — so the golden's file order **is** that sort. `CodegenGoldenTest`
 * says the same thing from the other side, and both say it because a change to the sort would
 * silently reorder every golden in the repository rather than fail one.
 */
    private fun generatedIn(root: File, prefix: String = ""): List<Pair<String, String>> {
        val found = mutableListOf<Pair<String, String>>()
        val children: List<File> = root.listFiles()?.sortedBy { it.name } ?: emptyList()
        for (child in children) {
            val path = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
            if (child.isDirectory) {
                found += generatedIn(child, path)
            } else {
                found += path to child.readText(Charsets.UTF_8)
            }
        }
        return found.sortedBy { (path, _) -> path }
    }

    /** The golden format: every file in sort order, each behind its own marker line. */
    private fun goldenText(files: List<Pair<String, String>>): String = buildString {
        for ((path, content) in files) {
            appendLine(MARKER + path)
            append(content)
        }
    }

    /**
 * What has to hold of every golden before it is written.
 *
 * `CanonicalJsonGoldenTest` keeps the committed file honest against the codec by re-reading
 * the committed bytes; these are the same move against the generator, and every one is a
 * property that makes the comparison mean something rather than a style rule. Its sorted-object
 * check becomes the file order below and its canonical-number check becomes the narrower rule
 * near the bottom — a carriage return has no counterpart there to copy, which is why this one
 * is only shaped like the other two.
 */
    private fun checkSanctions(id: String, files: List<Pair<String, String>>, golden: String) {
        val paths = files.map { (path, _) -> path }
        check(paths == paths.sorted()) {
            "Fixture '$id' emitted files out of path order: $paths. The golden's order IS that sort."
        }
        val unterminated = files.filter { (_, content) -> !content.endsWith("\n") }.map { (path, _) -> path }
        check(unterminated.isEmpty()) {
            "Fixture '$id' emitted $unterminated, which do not end in a newline, so the next file's " +
                "marker would be written onto their last line"
        }

        val clashing = files.filter { (_, content) -> content.lineSequence().any { it.startsWith(MARKER) } }
        check(clashing.isEmpty()) {
            "Fixture '$id' emitted ${clashing.map { (path, _) -> path }}, which hold a line beginning " +
                "'$MARKER' — the marker this format frames files with"
        }
        check('\r' !in golden) {
            "Golden for '$id' holds a carriage return. Golden bytes are compared verbatim, so a " +
                "CRLF checkout would fail every row of this test for a reason no generator change explains."
        }

        val widened: List<String> = WIDENED_FLOAT.findAll(golden).map { it.value }.toList()
        val exponents: List<String> = EXPONENT.findAll(golden).map { it.value }.toList()
        val nonCanonical: List<String> = (widened + exponents).distinct()
        check(nonCanonical.isEmpty()) {
            "Golden for '$id' holds ${nonCanonical.size} non-canonical numbers: $nonCanonical"
        }
    }

    private companion object {
        /** Shared with `CodegenGoldenTest` by spelling, because `test-support` cannot be a build input. */
        const val MARKER: String = "### file: "

        /** More than four fractional digits: `0.10000000149011612` and not `0.1`. */
        val WIDENED_FLOAT: Regex = Regex("""\d+\.\d{5,}""")

        /**
 * Scientific notation, anchored on a word boundary so a hex literal is not read as one:
 * in `0xFF00E5` only the leading `0` follows a word boundary, and what comes after it is
 * `x`, not a digit.
 */
        val EXPONENT: Regex = Regex("""\b\d+\.?\d*E[+-]?\d""")
    }
}

val generateCodegenGoldens by tasks.register<GenerateCodegenGoldens>("generateCodegenGoldens") {
    group = "build"
    description = "Writes the codegen goldens CodegenGoldenTest compares against, for all eleven " +
        "fixtures. Run it and commit the result after any generator change: " +
        "./gradlew :integration:generated-compile:generateCodegenGoldens"
    fixtures.set(layout.projectDirectory.dir("fixtures"))
    navigatingFixtures.set(layout.projectDirectory.dir("fixtures-navigating"))
    goldens.set(layout.projectDirectory.dir("src/commonTest/resources/goldens"))
    staged.set(layout.buildDirectory.dir("tmp/codegen-goldens"))
    cliClasspath.from(cliRuntime)
    packagePrefix.set("dev.rotalex.lutter.generated.")
}

abstract class GenerateFuzzBatch : DefaultTask() {
    @get:Input
    abstract val documentCount: Property<Int>

    /** What each document's own subpackage hangs off; see `FuzzBatch.kt` for why it is per document. */
    @get:Input
    abstract val basePackage: Property<String>

    @get:OutputDirectory
    abstract val generated: DirectoryProperty

    @get:Classpath
    abstract val batchClasspath: ConfigurableFileCollection

    @get:Inject
    abstract val exec: ExecOperations

    @TaskAction
    fun run() {
        val out = generated.get().asFile
        out.mkdirs()
        exec.javaexec {
            classpath = batchClasspath
            mainClass.set("dev.rotalex.lutter.testsupport.generator.FuzzBatchKt")
            args(out.absolutePath, documentCount.get().toString(), basePackage.get(), ResPkgs.PACKAGE)
        }
    }
}

val generateFuzzBatch by tasks.register<GenerateFuzzBatch>("generateFuzzBatch") {
    group = "build"
    description = "Generates seeded documents for the nightly fuzz batch."
    generated.set(layout.buildDirectory.dir("generated/fuzz"))
    batchClasspath.from(fuzzRuntime)
    basePackage.set("dev.rotalex.lutter.fuzz")

    documentCount.set(
        providers.gradleProperty("lutter.fuzzCount").orElse("200").map { it.toInt() },
    )
}

val fuzzBatchRequested = providers.gradleProperty("lutter.fuzzBatch").orNull.toBoolean()

kotlin {

    sourceSets.named("commonMain") {
        kotlin.srcDir(generateFixtures)
        kotlin.srcDir(generateNavigatingFixtures)

        kotlin.srcDir(generateStrategyFixtures)

        if (fuzzBatchRequested) {
            kotlin.srcDir(generateFuzzBatch)
        }
    }

    android {

        compilations.withType(KotlinMultiplatformAndroidHostTestCompilation::class.java) {
            isIncludeAndroidResources = true
        }
    }
}

tasks.withType(Test::class.java).matching { it.name == "testAndroidHostTest" }.configureEach {
    jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
