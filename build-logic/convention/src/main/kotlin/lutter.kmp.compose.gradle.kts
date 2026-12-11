import lutter.rootLibs

plugins {
    id("lutter.kmp.library")

    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

kotlin {
    android {

        androidResources {
            enable = true
        }
    }
}

dependencies {

    commonMainImplementation(rootLibs.findLibrary("jetbrains-compose-runtime").get())
}
