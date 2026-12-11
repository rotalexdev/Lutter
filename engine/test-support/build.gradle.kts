plugins {
    id("lutter.kmp.library")
    alias(libs.plugins.dokka)
}

// Test support is allowed to see every engine module, which is the point of it: a fake
// environment needs the interpreter's contracts, a golden test needs the model, and a
// render test needs the runtime. It is also the module that would notice a cycle forming,
// because the graph checker and the compilation classpath now see the same shape.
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

// The §29 harness is opt-in by design (`PerformanceHarnessTest`'s KDoc): an unset
// property is the harness's own `Off` spelling, so no check build pays the five-row
// budget. `-Plutter.benchmark=measure|record|assert` is the whole of the wiring, which
// is what the nightly job and a developer's own machine both drive it through.
//
// `showStandardStreams` belongs to the same opt-in tier: the harness's table and
// its `.baselineNs` lines are the test's stdout, which Gradle swallows by default -
// the first benchmark run measured all five rows green and its report contained
// none of them, so whenever the property is set, stdout is echoed and readable.
val lutterBenchmark = providers.gradleProperty("lutter.benchmark").orNull
val lutterBenchmarkPrevious = providers.gradleProperty("lutter.benchmarkPreviousFile").orNull
tasks.withType<Test>().configureEach {
    systemProperty("lutter.benchmark", lutterBenchmark.orEmpty())
    systemProperty("lutter.benchmarkPreviousFile", lutterBenchmarkPrevious.orEmpty())
    if (lutterBenchmark != null) {
        testLogging { showStandardStreams = true }
    }
}
