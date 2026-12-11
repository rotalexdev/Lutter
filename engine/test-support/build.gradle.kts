plugins {
    id("lutter.kmp.library")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":engine:model"))
    commonMainApi(project(":engine:schema"))
    commonMainApi(project(":engine:serialization"))
    commonMainApi(project(":engine:interpreter"))
    commonMainApi(project(":engine:analysis"))
    commonMainApi(project(":engine:editing"))
    commonMainApi(project(":engine:codegen"))
    commonMainApi(project(":engine:runtime"))
    commonMainApi(project(":engine:builtins"))
    commonMainApi(project(":engine:builtins-compose"))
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
