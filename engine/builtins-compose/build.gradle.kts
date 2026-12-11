plugins {
    id("lutter.kmp.compose")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":engine:model"))
    commonMainApi(project(":engine:schema"))
    commonMainApi(project(":engine:interpreter"))
    commonMainApi(project(":engine:analysis"))
    commonMainApi(project(":engine:runtime"))
    commonMainApi(project(":engine:builtins"))

    commonMainImplementation(rootLibs.jetbrains.compose.ui)
    commonMainImplementation(rootLibs.jetbrains.compose.foundation)
    commonMainImplementation(rootLibs.jetbrains.compose.material3)

    commonMainImplementation(rootLibs.jetbrains.compose.material.icons.extended)

    commonMainImplementation(compose.components.resources)

    desktopTestImplementation(compose.desktop.currentOs)
    desktopTestImplementation(compose.desktop.uiTestJUnit4)
}
