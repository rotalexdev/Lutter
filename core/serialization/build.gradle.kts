import org.gradle.api.tasks.testing.Test

plugins {
    id("lutter.kmp.library")
    alias(rootLibs.plugins.kotlin.serialization)
    alias(libs.plugins.dokka)
}

kotlin {
    sourceSets {

        val nonWebMain by creating {
            dependsOn(getByName("commonMain"))
            dependencies {

                implementation(rootLibs.kotlinx.io.core)
            }
        }
        val androidMain by getting { dependsOn(nonWebMain) }
        val desktopMain by getting { dependsOn(nonWebMain) }
        val desktopTest by getting {
            dependencies {

                implementation(rootLibs.kotlinx.coroutines.core)
            }
        }
    }
}

dependencies {
    commonMainApi(project(":core:model"))
    commonMainApi(rootLibs.kotlinx.serialization.json)

    commonMainApi(rootLibs.kotlinx.serialization.cbor)

    commonTestImplementation(project(":core:test-support"))

    desktopTestImplementation(libs.kotest.runner.junit5)
}

tasks.named<Test>("desktopTest") {
    useJUnitPlatform()
}
