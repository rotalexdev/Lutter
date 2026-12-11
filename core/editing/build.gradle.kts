plugins {
    id("lutter.kmp.library")

    alias(rootLibs.plugins.kotlin.serialization)
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":core:model"))
    commonMainApi(project(":core:schema"))

    commonTestImplementation(project(":core:test-support"))

    commonMainApi(rootLibs.kotlinx.coroutines.core)
}
