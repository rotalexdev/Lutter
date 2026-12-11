plugins {
    id("lutter.kmp.library")

    alias(rootLibs.plugins.kotlin.serialization)
    alias(libs.plugins.dokka)
}

dependencies {

    commonMainApi(rootLibs.kotlinx.serialization.json)

    commonMainImplementation(libs.kotlinx.immutable)

}
