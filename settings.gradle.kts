
pluginManagement {

    includeBuild("build-logic")

    includeBuild("plugins/lutter-plugin")

    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {

    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)

    repositories {
        google()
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

include(":engine:model")
include(":engine:schema")
include(":engine:serialization")
include(":engine:interpreter")
include(":engine:analysis")
include(":engine:editing")
include(":engine:codegen")
include(":engine:scaffold")
include(":engine:runtime")
include(":engine:builtins")
include(":engine:builtins-compose")
include(":engine:test-support")
include(":tools:cli")
include(":tools:mcp")

include(":tools:plugin-container")
include(":tools:architecture-tests")
include(":integration:generated-compile")

include(":integration:fixture-plugin")
include(":samples:desktop-preview")
include(":app:editor")

include(":desktopApp")

include(":androidApp")
