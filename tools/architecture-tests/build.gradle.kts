import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    // The shared Rotalex JVM convention, not a local one. It owns the JDK configuration
    // this module should not restate: Java's target, from the catalog's `jvmTarget`.
    alias(rootLibs.plugins.convention.jvm.library)
}

// PLAN §23.2 gives this module no project dependencies: an architecture checker that
// depends on the architecture would only be able to see what it already believes.
//
// JUnit comes from `libs`, the gap-filler at gradle/libs.versions.toml, because it is not
// in the shared catalog yet. `rootLibs` is the shared catalog and is used by name
// everywhere else.
//
// No Konsist. PLAN §23.4 nominates it, and it was here first, but
// `Konsist.scopeFromDirectory` refuses any path outside the project it detects — this test
// JVM's project is tools/architecture-tests — so every scan of engine/... died with
// IllegalArgumentException before a rule ran. It was also never doing the work: the rules
// are the text scanners in SourceRules, and Konsist only supplied file names, text and
// imports. JUnit's own assertions are enough.
dependencies {
    testImplementation(kotlin("test"))

    testImplementation(platform(libs.junit.jupiter))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)

    // The launcher is what Gradle uses to talk to the JUnit Platform. It is a runtime
    // dependency; adding it to the compile classpath would be a lie about what the tests
    // need.
    testRuntimeOnly(libs.junit.platform.launcher)
}

// The shared convention sets Java's target from the catalog's `jvmTarget` and leaves
// Kotlin's alone, so Kotlin defaults to the JDK running Gradle — 21 in CI — and the
// plugin's own target validation rejects the pair:
//
//   Inconsistent JVM-target compatibility detected for tasks
//   'compileTestJava' (17) and 'compileTestKotlin' (21)
//
// Both sides now read the catalog's single `jvmTarget`. One number, two compilers.
kotlin {
    // Explicit API mode. The engine modules turn it on through `lutter.kmp.library`; the
    // external `convention.jvm.library` of the shared catalog does not, and PLAN §36 asks
    // for `explicitApi` everywhere, so it is switched on module-locally. This module has no
    // production source, so the mode is free here today and pins that for tomorrow: the day
    // someone adds public surface to an architecture checker, they do it with explicit
    // modifiers, not by accident.
    explicitApi()

    // ABI tracking. The engine modules get theirs from `lutter.kmp.library`; the external
    // `convention.jvm.library` of the shared catalog does not wire it, so the two tools opt
    // in module-locally — PLAN §36's row stays red while they carry no ABI dumps. The
    // `@OptIn` plus the no-arg call is the shape the convention plugin itself uses.
    //
    // The committed reference dump is empty on purpose (`api/architecture-tests.api`): a
    // module with no public production surface. A regeneration that makes it non-empty is
    // a change to review, not noise to overwrite.
    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()

    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(rootLibs.versions.jvmTarget.get()))
    }
}

// Phase 26 warning census: the shared JVM convention injects `-Xcontext-parameters` and
// `-Xexplicit-backing-fields`, which Kotlin 2.4 itself then warns are redundant for language
// version 2.4. This module cannot edit the shared plugin, so it strips the two flags at the
// task level (registered after the plugin's `configureEach`, so it runs after them) and adds
// the same conditional `-Werror` the engine convention wires from `lutter.warningsAsErrors`.
val warningsAsErrors = providers.gradleProperty("lutter.warningsAsErrors").orNull.toBoolean()
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    val kept = compilerOptions.freeCompilerArgs.get().filterNot {
        it == "-Xcontext-parameters" || it == "-Xexplicit-backing-fields"
    }
    compilerOptions.freeCompilerArgs.set(if (warningsAsErrors) kept + "-Werror" else kept)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
