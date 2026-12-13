
plugins {
    id("lutter.kmp.library")

    alias(libs.plugins.pitest)

    alias(rootLibs.plugins.kotlin.serialization)
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":core:model"))
    commonMainApi(project(":core:schema"))

    commonTestImplementation(project(":core:test-support"))

    commonMainApi(rootLibs.kotlinx.coroutines.core)
}

pitest {
    targetClasses.set(setOf("dev.rotalex.lutter.editing.*"))
    threads.set(4)
    outputFormats.set(setOf("XML", "HTML"))
    timestampedReports.set(false)
    failWhenNoMutations.set(false)
}
