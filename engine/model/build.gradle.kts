plugins {
    id("lutter.kmp.library")

    alias(rootLibs.plugins.kotlin.serialization)
}

dependencies {

    commonMainApi(rootLibs.kotlinx.serialization.json)

    commonMainImplementation(libs.kotlinx.immutable)

}
