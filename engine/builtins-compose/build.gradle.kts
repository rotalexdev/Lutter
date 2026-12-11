plugins {
    id("lutter.kmp.compose")
    alias(libs.plugins.dokka)
}

dependencies {
    commonMainApi(project(":engine:model"))
    commonMainApi(project(":engine:schema"))
    commonMainApi(project(":engine:interpreter"))
    commonMainApi(project(":engine:analysis"))
    commonMainApi(project(":engine:runtime"))
    commonMainApi(project(":engine:builtins"))
    // Implementation: renderers are internal, so no compose type leaks into signatures.
    commonMainImplementation(rootLibs.jetbrains.compose.ui)
    commonMainImplementation(rootLibs.jetbrains.compose.foundation)
    commonMainImplementation(rootLibs.jetbrains.compose.material3)
    // The icon glyphs render through our own name map, so only this module ever sees the
    // artifact; the catalog owns the version (the last JB icons publish) and has no core alias.
    commonMainImplementation(rootLibs.jetbrains.compose.material.icons.extended)
    // Image decoding: the common bytes-to-bitmap entry point lives in the resources artifact.
    commonMainImplementation(compose.components.resources)
    // Skiko's native library, or the desktop image tests die initializing Skia.
    desktopTestImplementation(compose.desktop.currentOs)
    desktopTestImplementation(compose.desktop.uiTestJUnit4)
}
