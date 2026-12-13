import org.gradle.api.tasks.testing.Test

plugins {
    id("lutter.kmp.library")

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
