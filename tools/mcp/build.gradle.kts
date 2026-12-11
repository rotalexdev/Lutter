import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // The shared Rotalex JVM convention plus `application`, exactly as `:tools:cli`: this
    // module is a runnable process a client spawns, not a library a host embeds (the
    // Android HTTP host arrives as its own slice and consumes the same server factory).
    alias(rootLibs.plugins.convention.jvm.library)
    application
    alias(libs.plugins.dokka)
}

// Same pair of compilers as `:tools:cli`: the shared convention sets Java's target from the
// catalog and leaves Kotlin's to the JDK, which the toolchain validation rejects.
kotlin {
    explicitApi()

    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()

    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(rootLibs.versions.jvmTarget.get()))
    }
}

application {
    mainClass.set("dev.rotalex.lutter.mcp.MainKt")
}

dependencies {
    // The CLI's row minus scaffold and the plugin container (see ModuleGraphRules): decode
    // through the codec, validate through analysis, edit through the planner/applier whose
    // patches are the write boundary, generate through codegen.
    implementation(project(":engine:model"))
    implementation(project(":engine:schema"))
    implementation(project(":engine:serialization"))
    implementation(project(":engine:analysis"))
    implementation(project(":engine:codegen"))
    implementation(project(":engine:editing"))
    implementation(project(":engine:builtins"))

    // The official MCP Kotlin SDK (gap-filler catalog): server, stdio transport, and the
    // Ktor Streamable HTTP route. Netty hosts the desktop `--http` mode. `api`, not
    // `implementation`: the Android host builds its server from this module's factory and
    // names the SDK's types in its own signatures, so they must ride the compile classpath.
    api(libs.kotlin.sdk.server)
    implementation(libs.ktor.server.netty)

    testImplementation(libs.kotlin.sdk.client)
    testImplementation(kotlin("test"))
    testImplementation(platform(libs.junit.jupiter))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// Phase 26 warning census, same as the other tools on the shared convention: strip the two
// flags the convention injects that Kotlin 2.4 itself calls redundant, and take the same
// conditional `-Werror` the engine convention wires from `lutter.warningsAsErrors`.
val warningsAsErrors = providers.gradleProperty("lutter.warningsAsErrors").orNull.toBoolean()
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    val kept = compilerOptions.freeCompilerArgs.get().filterNot {
        it == "-Xcontext-parameters" || it == "-Xexplicit-backing-fields"
    }
    compilerOptions.freeCompilerArgs.set(if (warningsAsErrors) kept + "-Werror" else kept)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // The scripted-client test spawns this module's own main class as a server process; the
    // classpath it needs is the test runtime's, handed over by the test itself.
    testLogging { showStandardStreams = true }
}
