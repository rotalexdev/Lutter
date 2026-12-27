plugins {

    id("lutter.kmp.compose")

    alias(libs.plugins.roborazzi)

    alias(rootLibs.plugins.kotlin.serialization)
}

dependencies {

    commonMainApi(project(":core:model"))
    commonMainApi(project(":core:schema"))
    commonMainApi(project(":core:editing"))

    commonMainApi(project(":core:analysis"))
    commonMainApi(project(":core:serialization"))

    commonMainApi(rootLibs.kotlinx.serialization.json)

    commonMainApi(rootLibs.kotlinx.coroutines.core)

    commonMainApi(project(":core:runtime"))
    commonMainImplementation(rootLibs.jetbrains.compose.ui)
    commonMainImplementation(rootLibs.jetbrains.compose.foundation)
    commonMainImplementation(rootLibs.jetbrains.compose.material3)

    commonMainImplementation(rootLibs.jetbrains.compose.material.icons.extended)

    commonMainImplementation(libs.navigation3.ui)

    commonMainImplementation(libs.datastore.preferences.core)

    commonMainImplementation(libs.androidx.window.core)

    commonTestImplementation(project(":core:builtins-compose"))

    desktopTestImplementation(compose.desktop.currentOs)
    desktopTestImplementation(compose.desktop.uiTestJUnit4)
    desktopTestImplementation(libs.turbine)
    desktopTestImplementation(libs.roborazzi.compose.desktop)
    desktopTestImplementation(libs.roborazzi.core)

    commonMainImplementation(project(":core:codegen"))
    commonMainImplementation(project(":core:ui"))
}

tasks.named("check") {
    dependsOn("verifyRoborazziDesktop")
}
