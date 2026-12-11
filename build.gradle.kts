// Plugin aliases come from the shared catalog so every module resolves the same plugin
// marker version as every other Rotalex project. This project adds no version of its own.
//
// The `apply false` declarations keep one classpath for the whole build: a subproject that
// applied an unlisted plugin would append its dependencies instead of replacing them, and
// that is how two copies of the Kotlin plugin end up in one build.
//
// Build settings — jvmTarget, compileSdk, minSdk — are not here and not in
// gradle.properties either. They come from the shared catalog, read by key through
// lutter/Catalogs.kt's catalogVersion(...), so that every Rotalex project resolves the same
// numbers. This file used to say gradle.properties, which was wrong: nothing there defines
// them, and a reader chasing that comment finds nothing at all.
plugins {
    alias(rootLibs.plugins.kotlin.multiplatform) apply false
    alias(rootLibs.plugins.kotlin.jvm) apply false
    alias(rootLibs.plugins.kotlin.serialization) apply false
    alias(rootLibs.plugins.compose.compiler) apply false
    alias(rootLibs.plugins.compose) apply false
    alias(rootLibs.plugins.android.kotlin.multiplatform.library) apply false
    // Phase 17 P6: `androidApp/` is the one module in this build that is an Android application
    // rather than a library. AGP 9 refuses `com.android.application` beside
    // `kotlin.multiplatform` in one module, which is why the app modules are per platform.
    alias(rootLibs.plugins.android.application) apply false
    // Dokka, only so the `dokkaHtml` aggregate below resolves one plugin version for the
    // whole build. Applied per module (engine + tools) by the docs workflow's task graph.
    alias(libs.plugins.dokka) apply false

    // Gives the root a `check` / `build` / `assemble` lifecycle for the graph guardrail to
    // hook into. Without it, `gradle check` would only ever match the subprojects.
    base

    id("lutter.moduleGraph")
}

allprojects {
    group = "dev.rotalex.lutter"
    version = "0.1.0-SNAPSHOT"
}

// The API site, generated from the KDoc the Phase 29 pass maintains. One aggregate task
// so the docs workflow has a single entry point; per-module configuration lives in each
// module's own build file beside its ABI dump.
tasks.register("dokkaHtml") {
    group = "documentation"
    description = "Generates the Dokka HTML API site for every documented module."
    dependsOn(subprojects.mapNotNull { it.tasks.findByName("dokkaGenerateHtml") })
}
