plugins {
    id("lutter.kmp.library")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":engine:model"))
    commonMainApi(project(":engine:schema"))

    commonMainApi(rootLibs.kotlinx.coroutines.core)
}
