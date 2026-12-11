plugins {

    id("lutter.kmp.compose")

    alias(rootLibs.plugins.kotlin.serialization)
}

dependencies {

    commonMainApi(project(":engine:model"))
    commonMainApi(project(":engine:schema"))
    commonMainApi(project(":engine:editing"))

    commonMainApi(project(":engine:analysis"))
    commonMainApi(project(":engine:serialization"))

    commonMainApi(rootLibs.kotlinx.serialization.json)

    commonMainApi(rootLibs.kotlinx.coroutines.core)

    commonMainApi(project(":engine:runtime"))
    commonMainImplementation(rootLibs.jetbrains.compose.ui)
    commonMainImplementation(rootLibs.jetbrains.compose.foundation)
    commonMainImplementation(rootLibs.jetbrains.compose.material3)

    commonMainImplementation(rootLibs.jetbrains.compose.material.icons.extended)

    commonMainImplementation(libs.navigation3.ui)

    commonMainImplementation(libs.datastore.preferences.core)

    commonMainImplementation(libs.androidx.window.core)

    commonTestImplementation(project(":engine:builtins-compose"))

    desktopTestImplementation(compose.desktop.currentOs)
    desktopTestImplementation(compose.desktop.uiTestJUnit4)

    commonMainImplementation(project(":engine:codegen"))
}
