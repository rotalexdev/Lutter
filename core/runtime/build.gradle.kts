import org.gradle.api.tasks.testing.Test

plugins {
    id("lutter.kmp.compose")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":core:model"))
    commonMainApi(project(":core:schema"))
    commonMainApi(project(":core:interpreter"))
    commonMainApi(project(":core:analysis"))

    commonMainApi(rootLibs.jetbrains.compose.ui)

    commonMainApi(rootLibs.jetbrains.compose.foundation)

    commonMainImplementation(rootLibs.jetbrains.compose.material3)

    desktopTestImplementation(libs.kotest.runner.junit5)
}

tasks.named<Test>("desktopTest") {
    useJUnitPlatform()
}
