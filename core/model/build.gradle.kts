import org.gradle.api.tasks.testing.Test

plugins {
    id("lutter.kmp.library")

    alias(libs.plugins.pitest)

    alias(rootLibs.plugins.kotlin.serialization)
    alias(libs.plugins.dokka)
}

dependencies {
    pitestTestCompile("junit:junit:4.13.2")
    pitestTestCompile("org.jetbrains.kotlin:kotlin-test-junit:${rootLibs.versions.kotlin.get()}")
    pitestTestCompile(rootLibs.kotlinx.serialization.json)
    pitestTestCompile(libs.kotlinx.immutable)
    pitestTestCompile(rootLibs.kotlinx.coroutines.core)

    commonMainApi(rootLibs.kotlinx.serialization.json)

    commonMainImplementation(libs.kotlinx.immutable)

    desktopTestImplementation(libs.kotest.runner.junit5)
}

tasks.named<Test>("desktopTest") {
    useJUnitPlatform()
}

pitest {
    targetClasses.set(setOf("dev.rotalex.lutter.model.*"))
    threads.set(4)
    outputFormats.set(setOf("XML", "HTML"))
    timestampedReports.set(false)
    failWhenNoMutations.set(false)
    mutationThreshold.set(85)
}

tasks.register("test") {
    group = "verification"
    description = "Runs the Android host tests the PIT task builds on."
    dependsOn("testAndroidHostTest")
}
