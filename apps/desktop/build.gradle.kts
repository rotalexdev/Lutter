
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {

    id("lutter.kmp.compose")
}

dependencies {

    commonMainImplementation(project(":apps:editor"))
    commonMainImplementation(project(":core:builtins-compose"))
    commonMainImplementation(project(":core:runtime"))
    commonMainImplementation(project(":core:serialization"))

    commonMainImplementation(rootLibs.jetbrains.compose.ui)
    commonMainImplementation(rootLibs.jetbrains.compose.foundation)
    commonMainImplementation(rootLibs.jetbrains.compose.material3)

    desktopMainImplementation(compose.desktop.currentOs)
    desktopMainImplementation(libs.filekit.dialogs)

    desktopMainImplementation(rootLibs.kotlinx.coroutines.core)

    desktopTestImplementation(compose.desktop.uiTestJUnit4)
    desktopTestImplementation(compose.desktop.currentOs)
}

compose.desktop {
    application {
        mainClass = "dev.rotalex.lutter.desktopapp.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.AppImage, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "LutterEditor"

            packageVersion = (findProperty("packageVersion") as String?) ?: "0.1.0"
            description = "Lutter desktop editor"
            vendor = "Lutter"
            modules(
                "jdk.unsupported",
                "java.naming",
                "java.management",
                "jdk.zipfs",
            )
        }
    }
}
