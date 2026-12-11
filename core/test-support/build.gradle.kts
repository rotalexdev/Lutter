plugins {
    id("lutter.kmp.library")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":core:model"))
    commonMainApi(project(":core:schema"))
    commonMainApi(project(":core:serialization"))
    commonMainApi(project(":core:interpreter"))
    commonMainApi(project(":core:analysis"))
    commonMainApi(project(":core:editing"))
    commonMainApi(project(":core:codegen"))
    commonMainApi(project(":core:runtime"))
    commonMainApi(project(":core:builtins"))
    commonMainApi(project(":core:builtins-compose"))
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
