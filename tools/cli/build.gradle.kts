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
    applicationName = "lutter"
    mainClass.set("dev.rotalex.lutter.cli.MainKt")
}

dependencies {

    implementation(project(":engine:model"))
    implementation(project(":engine:schema"))
    implementation(project(":engine:serialization"))
    implementation(project(":engine:analysis"))
    implementation(project(":engine:codegen"))
    implementation(project(":engine:builtins"))

    implementation(project(":engine:scaffold"))

    implementation(project(":tools:plugin-container"))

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
}
