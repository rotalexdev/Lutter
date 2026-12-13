plugins {
    id("lutter.kmp.library")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":core:model"))
    commonMainApi(project(":core:schema"))

    commonMainApi(rootLibs.kotlinx.coroutines.core)

    commonTestImplementation(libs.mockk)
}
