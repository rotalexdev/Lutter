plugins {
    id("lutter.kmp.compose")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":engine:model"))
    commonMainApi(project(":engine:schema"))
    commonMainApi(project(":engine:interpreter"))
    commonMainApi(project(":engine:analysis"))

    commonMainApi(rootLibs.jetbrains.compose.ui)

    commonMainApi(rootLibs.jetbrains.compose.foundation)

    commonMainImplementation(rootLibs.jetbrains.compose.material3)
}
