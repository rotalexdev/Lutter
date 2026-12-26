
pluginManagement {

    includeBuild("build-logic")

    includeBuild("plugins/lutter-plugin")

    repositories {
        google()
        // Google's read-only mirror of Maven Central: same artifacts, served
        // without the per-IP rate limit Central applies to shared CI egress.
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {

    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)

    repositories {
        google()
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
        mavenCentral()
    }

    versionCatalogs {

        create("rootLibs") {
            from("io.github.alexanderrotela20.catalog:version-catalog:1.2.7")
        }

    }
}

rootProject.name = "lutter"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":core:model")
include(":core:schema")
include(":core:serialization")
include(":core:interpreter")
include(":core:analysis")
include(":core:editing")
include(":core:codegen")
include(":core:scaffold")
include(":core:runtime")
include(":core:builtins")
include(":core:builtins-compose")
include(":core:ui")
include(":core:test-support")
include(":tools:cli")
include(":tools:mcp")

include(":tools:plugin-container")
include(":tools:architecture-tests")
include(":integration:generated-compile")

include(":integration:fixture-plugin")
include(":samples:desktop-preview")
include(":apps:editor")

include(":apps:desktop")

include(":apps:android")
