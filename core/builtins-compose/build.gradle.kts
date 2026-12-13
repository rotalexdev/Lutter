plugins {
    id("lutter.kmp.compose")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":core:model"))
    commonMainApi(project(":core:schema"))
    commonMainImplementation(project(":core:interpreter"))
    commonMainApi(project(":core:analysis"))
    commonMainApi(project(":core:runtime"))
    commonMainImplementation(project(":core:builtins"))

    commonMainImplementation(rootLibs.jetbrains.compose.ui)
    commonMainImplementation(rootLibs.jetbrains.compose.foundation)
    commonMainImplementation(rootLibs.jetbrains.compose.material3)

    commonMainImplementation(rootLibs.jetbrains.compose.material.icons.extended)

    commonMainImplementation(compose.components.resources)

    desktopTestImplementation(compose.desktop.currentOs)
    desktopTestImplementation(compose.desktop.uiTestJUnit4)
}
