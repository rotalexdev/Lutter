
plugins {
    alias(rootLibs.plugins.kotlin.multiplatform) apply false
    alias(rootLibs.plugins.kotlin.jvm) apply false
    alias(rootLibs.plugins.kotlin.serialization) apply false
    alias(rootLibs.plugins.compose.compiler) apply false
    alias(rootLibs.plugins.compose) apply false
    alias(rootLibs.plugins.android.kotlin.multiplatform.library) apply false

    alias(rootLibs.plugins.android.application) apply false

    alias(libs.plugins.dokka) apply false
    alias(libs.plugins.spotless)

    base

    id("lutter.moduleGraph")
}

allprojects {
    group = "dev.rotalex.lutter"
    version = "0.1.0-SNAPSHOT"
}

spotless {
    ratchetFrom("origin/dev")
    kotlin {
        target("**/src/**/*.kt")
        ktlint()
    }
}

tasks.register("dokkaHtml") {
    group = "documentation"
    description = "Generates the Dokka HTML API site for every documented module."
    dependsOn(subprojects.mapNotNull { it.tasks.findByName("dokkaGenerateHtml") })
}
