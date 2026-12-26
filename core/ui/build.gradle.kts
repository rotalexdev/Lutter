import org.gradle.api.tasks.testing.Test

plugins {
    id("lutter.kmp.compose")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(rootLibs.jetbrains.compose.ui)

    commonMainImplementation(rootLibs.jetbrains.compose.foundation)
    commonMainImplementation(rootLibs.jetbrains.compose.material3)
    commonMainImplementation(rootLibs.jetbrains.compose.material.icons.extended)

    desktopTestImplementation(compose.desktop.currentOs)
    desktopTestImplementation(compose.desktop.uiTestJUnit4)
    desktopTestImplementation(libs.kotest.runner.junit5)
}

tasks.named<Test>("desktopTest") {
    useJUnitPlatform()
}
