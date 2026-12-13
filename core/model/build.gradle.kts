import org.gradle.api.tasks.SourceSet
import org.gradle.api.tasks.testing.Test

plugins {
    id("lutter.kmp.library")

    alias(libs.plugins.pitest)

    alias(rootLibs.plugins.kotlin.serialization)
    alias(libs.plugins.dokka)
}

dependencies {

    commonMainApi(rootLibs.kotlinx.serialization.json)

    commonMainImplementation(libs.kotlinx.immutable)

    desktopTestImplementation(libs.kotest.runner.junit5)
}

tasks.named<Test>("desktopTest") {
    useJUnitPlatform()
}

var desktopMainSourceSet: SourceSet? = null
var desktopTestSourceSet: SourceSet? = null
var commonMainSourceSet: SourceSet? = null

kotlin {
    sourceSets {
        desktopMainSourceSet = getByName("desktopMain")
        desktopTestSourceSet = getByName("desktopTest")
        commonMainSourceSet = getByName("commonMain")
    }
}

pitest {
    targetClasses.set(setOf("dev.rotalex.lutter.model.*"))
    mainSourceSets.set(listOf(checkNotNull(desktopMainSourceSet), checkNotNull(commonMainSourceSet)))
    testSourceSets.set(listOf(checkNotNull(desktopTestSourceSet)))
    junit5PluginVersion.set(libs.versions.pitestJunit5.get())
    threads.set(4)
    outputFormats.set(setOf("XML", "HTML"))
    timestampedReports.set(false)
    failWhenNoMutations.set(false)
}
