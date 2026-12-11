import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {

    alias(rootLibs.plugins.convention.jvm.library)
    application
    alias(libs.plugins.dokka)
}

kotlin {
    explicitApi()

    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()

    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(rootLibs.versions.jvmTarget.get()))
    }
}

application {
    mainClass.set("dev.rotalex.lutter.mcp.MainKt")
}

dependencies {

    implementation(project(":core:model"))
    implementation(project(":core:schema"))
    implementation(project(":core:serialization"))
    implementation(project(":core:analysis"))
    implementation(project(":core:codegen"))
    implementation(project(":core:editing"))
    implementation(project(":core:builtins"))

    api(libs.kotlin.sdk.server)
    implementation(libs.ktor.server.netty)

    testImplementation(libs.kotlin.sdk.client)
    testImplementation(kotlin("test"))
    testImplementation(platform(libs.junit.jupiter))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val warningsAsErrors = providers.gradleProperty("lutter.warningsAsErrors").orNull.toBoolean()
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    val kept = compilerOptions.freeCompilerArgs.get().filterNot {
        it == "-Xcontext-parameters" || it == "-Xexplicit-backing-fields"
    }
    compilerOptions.freeCompilerArgs.set(if (warningsAsErrors) kept + "-Werror" else kept)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()

    testLogging { showStandardStreams = true }
}
