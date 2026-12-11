plugins {
    id("lutter.kmp.library")

    alias(rootLibs.plugins.kotlin.serialization)
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":engine:model"))
    commonMainApi(project(":engine:schema"))

    commonTestImplementation(project(":engine:test-support"))

    commonMainApi(rootLibs.kotlinx.coroutines.core)
}
