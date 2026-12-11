plugins {

    `kotlin-dsl`

    `java-gradle-plugin`
}

group = "dev.rotalex.lutter"

gradlePlugin {
    plugins {
        create("lutterPlugin") {

            id = "dev.rotalex.lutter.plugin"
            implementationClass = "dev.rotalex.lutter.gradle.LutterPluginGradlePlugin"
            displayName = "Lutter plugin packager"
            description = "Packages a JVM plugin payload and its manifest into a .lutterplugin container."
        }
    }
}

dependencies {

    implementation(rootLibs.kotlinx.serialization.json)

    testImplementation(gradleTestKit())
    testImplementation(kotlin("test"))
    testImplementation(platform(libs.junit.jupiter))
    testImplementation(libs.junit.jupiter.api)
    testRuntimeOnly(libs.junit.jupiter.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}
