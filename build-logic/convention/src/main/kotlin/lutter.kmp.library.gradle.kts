import lutter.catalogVersion
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.testing.AbstractTestTask
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")

    id("com.android.kotlin.multiplatform.library")

    id("org.jetbrains.kotlinx.kover")
}

val jvmTargetVersion = catalogVersion("jvmTarget")
val androidCompileSdk = catalogVersion("androidCompileSdk").toInt()
val androidMinSdk = catalogVersion("androidMinSdk").toInt()

val warningsAsErrors = providers.gradleProperty("lutter.warningsAsErrors").orNull.toBoolean()

kotlin {

    explicitApi()

    compilerOptions {

        if (warningsAsErrors) {
            freeCompilerArgs.add("-Werror")
        }
    }

    android {

        namespace = "dev.rotalex.lutter." + project.name.replace('-', '.')
        compileSdk = androidCompileSdk
        minSdk = androidMinSdk
        compilerOptions {
            jvmTarget.set(JvmTarget.fromTarget(jvmTargetVersion))
        }

        withHostTest {}
    }

    jvm("desktop") {
        compilerOptions {

            jvmTarget.set(JvmTarget.fromTarget(jvmTargetVersion))
        }
    }

    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

val fixturesDirectory = layout.projectDirectory.dir("src/commonTest/resources")
if (fixturesDirectory.asFile.isDirectory) {
    val embedFixtures = tasks.register<Sync>("embedFixtures") {
        group = "verification"
        description = "Materialises commonTest fixtures under build/ for inspection."
        from(fixturesDirectory)
        into(layout.buildDirectory.dir("embedded-fixtures"))
    }

    tasks.withType<AbstractTestTask>().configureEach {
        dependsOn(embedFixtures)
    }
}
