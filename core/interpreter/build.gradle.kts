import org.gradle.api.tasks.testing.Test

plugins {
    id("lutter.kmp.library")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":core:model"))
    commonMainApi(project(":core:schema"))

    commonMainApi(rootLibs.kotlinx.coroutines.core)

    commonTestImplementation(libs.mockk)

    desktopTestImplementation(libs.kotest.runner.junit5)
}

tasks.named<Test>("desktopTest") {
    useJUnitPlatform()
}
