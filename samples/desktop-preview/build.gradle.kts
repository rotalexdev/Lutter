
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {

    id("lutter.kmp.compose")
}

dependencies {

    commonMainApi(project(":core:model"))
    commonMainImplementation(project(":core:serialization"))
    commonMainImplementation(project(":core:runtime"))
    commonMainImplementation(project(":core:builtins-compose"))

    commonMainImplementation(rootLibs.jetbrains.compose.ui)
    commonMainImplementation(rootLibs.jetbrains.compose.foundation)
    commonMainImplementation(rootLibs.jetbrains.compose.material3)

    desktopMainImplementation(compose.desktop.currentOs)

    desktopTestImplementation(compose.desktop.uiTestJUnit4)
    desktopTestImplementation(compose.desktop.currentOs)

    desktopMainImplementation(rootLibs.kotlinx.coroutines.core)

    desktopMainImplementation(rootLibs.kotlinx.io.core)
}

compose.desktop {
    application {
        mainClass = "dev.rotalex.lutter.samples.desktoppreview.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.AppImage, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "LutterPreview"
            packageVersion = "1.0.0"
            description = "Lutter desktop preview"
            vendor = "Lutter"

            linux {
                debMaintainer = "Lutter"
            }

            modules(
                "jdk.unsupported",
                "java.naming",
                "java.management",
                "jdk.zipfs",
            )
        }
    }
}
