plugins {
    id("lutter.kmp.library")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":core:model"))
    commonMainApi(project(":core:schema"))
    commonMainImplementation(project(":core:serialization"))
    commonMainImplementation(project(":core:interpreter"))
    commonMainImplementation(project(":core:analysis"))
    commonMainImplementation(project(":core:editing"))
    commonMainImplementation(project(":core:codegen"))
    commonMainImplementation(project(":core:runtime"))
    commonMainImplementation(project(":core:builtins"))
    commonMainImplementation(project(":core:builtins-compose"))
}

val lutterBenchmark = providers.gradleProperty("lutter.benchmark").orNull
val lutterBenchmarkPrevious = providers.gradleProperty("lutter.benchmarkPreviousFile").orNull
tasks.withType<Test>().configureEach {
    systemProperty("lutter.benchmark", lutterBenchmark.orEmpty())
    systemProperty("lutter.benchmarkPreviousFile", lutterBenchmarkPrevious.orEmpty())
    if (lutterBenchmark != null) {
        testLogging { showStandardStreams = true }
    }
}
