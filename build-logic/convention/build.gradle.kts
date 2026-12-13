plugins {
    `kotlin-dsl`
}

dependencies {

    compileOnly(rootLibs.kotlin.gradlePlugin)
    compileOnly(rootLibs.compose.compiler.gradlePlugin)
    compileOnly(rootLibs.compose.gradlePlugin)
    compileOnly(rootLibs.android.gradlePlugin)
    compileOnly(libs.kover.gradle.plugin)
}
