import org.gradle.api.tasks.PathSensitivity
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {

    alias(rootLibs.plugins.convention.jvm.library)

    id("dev.rotalex.lutter.plugin")
}

kotlin {

    explicitApi()

    @OptIn(ExperimentalAbiValidation::class)
    abiValidation()

    compilerOptions {
        jvmTarget.set(JvmTarget.fromTarget(rootLibs.versions.jvmTarget.get()))
    }
}

lutterPlugin {

    id.set("lutter.fixture")
    version.set("1.0.0")
    apiVersion.set(1)
    pluginBuild.set("desktop-only")
    schemaEntryPoint.set("dev.rotalex.lutter.fixture.plugin.FixturePlugin")
}

dependencies {

    implementation(project(":engine:model"))
    implementation(project(":engine:schema"))

    testImplementation(project(":tools:plugin-container"))

    testImplementation(kotlin("test"))
    testImplementation(platform(libs.junit.jupiter))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()

    dependsOn("lutterPluginContainer")
    val container = layout.buildDirectory.file("lutter-plugin/lutter.fixture-1.0.0.lutterplugin")
    inputs.file(container).withPropertyName("pluginContainer").withPathSensitivity(PathSensitivity.NONE)
    systemProperty("lutter.plugin.container", container.get().asFile.absolutePath)
}

val warningsAsErrors = providers.gradleProperty("lutter.warningsAsErrors").orNull.toBoolean()
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    val kept = compilerOptions.freeCompilerArgs.get().filterNot {
        it == "-Xcontext-parameters" || it == "-Xexplicit-backing-fields"
    }
    compilerOptions.freeCompilerArgs.set(if (warningsAsErrors) kept + "-Werror" else kept)
}
