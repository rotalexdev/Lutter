package dev.rotalex.lutter.cli

import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/**
 * `lutter scaffold`, through [execute] like every other command test here.
 *
 * What is asserted is the tree on disk and the exit code, not the generator's internals: §32
 * Phase 14's claim is that a CLI produces a project, and a test that read
 * `ScaffoldGenerator` directly would still pass with the command unwired.
 *
 * The flags' defaults are asserted too, because a default is a decision this command makes on
 * the caller's behalf: `--package` invents `com.example.<slug>` only so that a first scaffold
 * does not need a company domain, and the one-line report names the package it chose so the
 * invention is visible rather than discoverable in a file.
 */
class ScaffoldCliTest {

    @TempDir
    lateinit var directory: File

    /** One invocation: the code a shell would see, and both streams. */
    private fun invoke(vararg args: String): Invocation {
        val out = StringBuilder()
        val err = StringBuilder()
        val exit = execute(args.toList(), out, err)
        return Invocation(exit, out, err)
    }

    private class Invocation(val exit: Int, val out: StringBuilder, val err: StringBuilder)

    private fun lutter(vararg args: String): Int = execute(args.toList(), StringBuilder(), StringBuilder())

    private fun output(): File = File(directory, "out")

    private fun relativePaths(root: File): List<String> = root.walkTopDown()
        .filter { it.isFile }
        .map { it.relativeTo(root).invariantSeparatorsPath }
        .sorted()
        .toList()

    // -------------------------------------------------------------------------------------
    // The project
    // -------------------------------------------------------------------------------------

    @Test
    fun `scaffold writes a project and reports one line`() {
        val invocation = invoke("scaffold", "Sample App", "--out", output().path)

        assertEquals(ExitCode.Ok, invocation.exit)
        assertEquals("", invocation.err.toString())

        val report = invocation.out.toString()
        assertEquals(1, report.lines().count { it.isNotBlank() }, "one line, got: $report")
        assertTrue(report.contains("lutter scaffold: wrote"), report)

        val paths = relativePaths(output())
        listOf(
            "settings.gradle.kts",
            "gradle/libs.versions.toml",
            "shared/build.gradle.kts",
            "androidApp/build.gradle.kts",
            "desktopApp/build.gradle.kts",
        ).forEach { assertTrue(it in paths, "missing '$it' in $paths") }
    }

    /** `--package` reaches the files that carry a package, and the default does too. */
    @Test
    fun `the package is the flag's, or a visible placeholder`() {
        assertEquals(ExitCode.Ok, lutter("scaffold", "Sample App", "--package", "org.acme.app", "--out", output().path))
        val manifest = File(output(), "androidApp/src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("org.acme.app"), manifest)

        val defaulted = File(directory, "default-out")
        assertEquals(ExitCode.Ok, lutter("scaffold", "Sample App", "--out", defaulted.path))
        val defaultedManifest = File(defaulted, "androidApp/src/main/AndroidManifest.xml").readText()
        assertTrue(defaultedManifest.contains("com.example.sampleapp"), defaultedManifest)
    }

    /** §32 P14's scope: only the two runners this engine can build. */
    @Test
    fun `platforms decide which app modules exist`() {
        assertEquals(
            ExitCode.Ok,
            lutter("scaffold", "Desktop Only", "--platforms", "desktop", "--out", output().path),
        )

        val paths = relativePaths(output())
        assertFalse(paths.any { it.startsWith("androidApp/") }, "got $paths")
        assertTrue("desktopApp/build.gradle.kts" in paths, "got $paths")
    }

    // -------------------------------------------------------------------------------------
    // The document
    // -------------------------------------------------------------------------------------

    /** The two halves of generation meet: `--document` puts the UI in `shared/`. */
    @Test
    fun `a document's codegen lands in the shared module`() {
        val document = write(VALID, "valid.json")

        assertEquals(
            ExitCode.Ok,
            lutter("scaffold", "Sample App", "--out", output().path, "--document", document.path),
        )

        val shared = relativePaths(File(output(), "shared/src/commonMain/kotlin"))
        assertTrue(shared.isNotEmpty(), "no generated Kotlin in the shared module")
    }

    /** Absent a document there is no UI, and a scaffold that emitted one anyway would be codegen. */
    @Test
    fun `no document means no generated ui`() {
        assertEquals(ExitCode.Ok, lutter("scaffold", "Bare", "--out", output().path))

        assertFalse(File(output(), "shared/src/commonMain/kotlin").exists())
    }

    /**
     * A refused document writes nothing at all.
     *
     * Half a project is worse than none: it looks like a project, and the first `gradle build`
     * a user runs fails on code they did not write.
     */
    @Test
    fun `a rejected document leaves no tree behind`() {
        val document = write(UNKNOWN_COMPONENT, "unknown.json")

        assertEquals(
            ExitCode.Rejected,
            lutter("scaffold", "Broken", "--out", output().path, "--document", document.path),
        )
        assertFalse(output().exists(), "a rejected document must not create the output directory")
    }

    /**
     * A document that declares a string resource wires the project and defaults the package.
     *
     * The whole chain in one assertion set: the generated screen imports `Res` from the package
     * the build generates it into, and the `values` file carries the entry the accessor reads.
     * Each is checked because any one alone leaves a project that does not compile.
     */
    @Test
    fun `a document's resources wire the project and default the package`() {
        val document = write(RESOURCE_DOCUMENT, "resource.json")

        assertEquals(
            ExitCode.Ok,
            lutter("scaffold", "Sample App", "--out", output().path, "--document", document.path),
        )

        val shared = File(output(), "shared/build.gradle.kts").readText()
        assertTrue(shared.contains("packageOfResClass = \"com.example.sampleapp.resources\""), shared)
        assertTrue(shared.contains("implementation(compose.components.resources)"), shared)

        val xml = File(output(), "shared/src/commonMain/composeResources/values/strings.xml").readText()
        assertTrue(xml.contains("<string name=\"greeting\">Hello</string>"), xml)

        val kotlin = File(output(), "shared/src/commonMain/kotlin").walkTopDown()
            .filter { it.isFile }
            .joinToString("\n") { it.readText() }
        assertTrue(kotlin.contains("stringResource(Res.string.greeting)"), kotlin)
        assertTrue(kotlin.contains("import com.example.sampleapp.resources.Res"), kotlin)
    }

    /** With a document, both entry points host the generated UI and carry the document. */
    @Test
    fun `a document's entry points host the generated app root`() {
        val document = write(RESOURCE_DOCUMENT, "resource.json")

        assertEquals(
            ExitCode.Ok,
            lutter("scaffold", "Sample App", "--out", output().path, "--document", document.path),
        )

        val activity = File(
            output(),
            "androidApp/src/main/kotlin/com/example/sampleapp/androidapp/MainActivity.kt",
        ).readText()
        assertTrue(activity.contains("setContent { GeneratedAppRoot() }"), activity)

        val main = File(
            output(),
            "desktopApp/src/main/kotlin/com/example/sampleapp/desktopapp/Main.kt",
        ).readText()
        assertTrue(main.contains("Window(onCloseRequest = ::exitApplication"), main)

        val host = File(output(), "shared/src/commonMain/kotlin/GeneratedApp.kt").readText()
        assertTrue(host.contains("AppRoot(navigator = navigator)"), host)
        assertTrue(host.contains("remember { AppNavigator() }"), host)

        val androidJson = File(output(), "androidApp/src/main/assets/document.json").readText()
        val desktopJson = File(output(), "desktopApp/src/main/resources/document.json").readText()
        assertEquals(androidJson, desktopJson)
        assertTrue(androidJson.contains("ScaffoldResource"), androidJson)
    }

    /** A bundled image beside the document lands in the generated drawable directory. */
    @Test
    fun `a bundled image beside the document lands in the drawable directory`() {
        File(directory, "hero.png").writeBytes("fake png bytes".encodeToByteArray())
        val document = write(IMAGE_DOCUMENT, "image.json")

        assertEquals(
            ExitCode.Ok,
            lutter("scaffold", "Sample App", "--out", output().path, "--document", document.path),
        )

        val copied = File(
            output(),
            "shared/src/commonMain/composeResources/drawable/hero.png",
        ).readBytes()
        assertEquals("fake png bytes", copied.decodeToString())
    }

    /** A declared bundled image that is not on disk refuses the scaffold before any file. */
    @Test
    fun `a missing bundled image is refused before anything is written`() {
        val document = write(IMAGE_DOCUMENT, "image.json")

        assertEquals(
            ExitCode.Unusable,
            lutter("scaffold", "Sample App", "--out", output().path, "--document", document.path),
        )
        assertFalse(output().exists(), "a refused scaffold must not create the output directory")
    }

    /** A bundled font beside the document lands in the generated font directory. */
    @Test
    fun `a bundled font beside the document lands in the font directory`() {
        File(directory, "body.ttf").writeBytes("fake font bytes".encodeToByteArray())
        val document = write(FONT_DOCUMENT, "font.json")

        assertEquals(
            ExitCode.Ok,
            lutter("scaffold", "Sample App", "--out", output().path, "--document", document.path),
        )

        val copied = File(
            output(),
            "shared/src/commonMain/composeResources/font/body.ttf",
        ).readBytes()
        assertEquals("fake font bytes", copied.decodeToString())
    }

    /** An embedded image payload is decoded, verified and copied like a bundled file. */
    @Test
    fun `an embedded image payload lands in the drawable directory`() {
        val document = write(embeddedImageDocument(), "embedded.json")

        assertEquals(
            ExitCode.Ok,
            lutter("scaffold", "Sample App", "--out", output().path, "--document", document.path),
        )

        val copied = File(
            output(),
            "shared/src/commonMain/composeResources/drawable/hero.png",
        ).readBytes()
        assertTrue(
            copied.contentEquals(
                java.util.Base64.getDecoder().decode(
                    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8Xw8AAwMCAO+ip1sAAAAASUVORK5CYII=",
                ),
            ),
            "the scaffolded drawable is not the embedded payload",
        )
    }

    /** A payload whose hash lies is refused before anything is written. */
    @Test
    fun `a corrupted embedded payload is refused before anything is written`() {
        val document = write(embeddedImageDocument(corrupt = true), "corrupt.json")

        assertEquals(
            ExitCode.Unusable,
            lutter("scaffold", "Sample App", "--out", output().path, "--document", document.path),
        )
        assertFalse(output().exists(), "a refused scaffold must not create the output directory")
    }

    private fun embeddedImageDocument(corrupt: Boolean = false): String {
        val hash: String = if (corrupt) {
            "0000000000000000000000000000000000000000000000000000000000000000"
        } else {
            "155412fe85a0c2ada29621a09e9b7a9bdedf09ce0ecd7ac3e44da103f3564b6d"
        }
        return IMAGE_DOCUMENT.replace(
            """{"type": "bundled", "path": "hero.png"}""",
            """{"type": "embedded", "hash": "$hash", "data": "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8Xw8AAwMCAO+ip1sAAAAASUVORK5CYII="}""",
        )
    }

    /** `--resources-package` overrides the scaffold's own choice, and reaches the build file. */
    @Test
    fun `--resources-package is the package the project wires`() {
        assertEquals(
            ExitCode.Ok,
            lutter("scaffold", "Sample App", "--resources-package", "org.acme.resources", "--out", output().path),
        )

        val shared = File(output(), "shared/build.gradle.kts").readText()
        assertTrue(shared.contains("packageOfResClass = \"org.acme.resources\""), shared)
    }

    // -------------------------------------------------------------------------------------
    // The strategies
    // -------------------------------------------------------------------------------------

    /**
     * `--navigation navigation3` reaches the Gradle project, not only the Kotlin.
     *
     * This is the pairing the flag could get wrong without any test noticing: the generated
     * project compiles `NavDisplay` and its catalog never declares `navigation3-ui`, and the
     * first failure is a build a user runs by hand.
     */
    @Test
    fun `navigation3 reaches the project's catalog and shared module`() {
        assertEquals(
            ExitCode.Ok,
            lutter("scaffold", "Sample App", "--navigation", "navigation3", "--out", output().path),
        )

        val catalog = File(output(), "gradle/libs.versions.toml").readText()
        val shared = File(output(), "shared/build.gradle.kts").readText()
        assertTrue(catalog.contains("navigation3-ui"), catalog)
        assertTrue(shared.contains("implementation(libs.navigation3.ui)"), shared)
    }

    /** `--state viewmodel` is the same claim for the lifecycle artifact. */
    @Test
    fun `viewmodel state reaches the project's catalog and shared module`() {
        assertEquals(
            ExitCode.Ok,
            lutter("scaffold", "Sample App", "--state", "viewmodel", "--out", output().path),
        )

        val catalog = File(output(), "gradle/libs.versions.toml").readText()
        val shared = File(output(), "shared/build.gradle.kts").readText()
        assertTrue(catalog.contains("lifecycle-viewmodel-compose"), catalog)
        assertTrue(shared.contains("implementation(libs.lifecycle.viewmodel.compose)"), shared)
    }

    /**
     * A misspelt strategy is refused before anything is written.
     *
     * Silence is the failure mode this guards: a fallen-back default generates a project that
     * builds and does not do what the caller asked for, and the caller has to diff two trees to
     * find out.
     */
    @Test
    fun `an unknown navigation strategy is a usage failure naming the accepted ones`() {
        val invocation = invoke(
            "scaffold",
            "Sample App",
            "--navigation",
            "navigaton3",
            "--out",
            output().path,
        )

        assertEquals(ExitCode.Unusable, invocation.exit)
        val message = invocation.err.toString()
        assertTrue(message.contains("navigaton3"), message)
        assertTrue(message.contains("navigation3"), message)
        assertFalse(output().exists())
    }

    @Test
    fun `an unknown state strategy is a usage failure naming the accepted ones`() {
        val invocation = invoke("scaffold", "Sample App", "--state", "redux", "--out", output().path)

        assertEquals(ExitCode.Unusable, invocation.exit)
        assertTrue(invocation.err.toString().contains("viewmodel"), invocation.err.toString())
        assertFalse(output().exists())
    }

    // -------------------------------------------------------------------------------------
    // Refusals
    // -------------------------------------------------------------------------------------

    @Test
    fun `an unknown platform is a usage failure naming the supported ones`() {
        val invocation = invoke("scaffold", "Sample App", "--platforms", "ios", "--out", output().path)

        assertEquals(ExitCode.Unusable, invocation.exit)
        val message = invocation.err.toString()
        assertTrue(message.contains("ios"), message)
        assertTrue(message.contains("android"), message)
        assertFalse(output().exists())
    }

    /**
     * §15.5's I4 boundary as a caller meets it: the Kotlin is sound, the project cannot host the
     * compiler, and the refusal says which of the two commands serves which half.
     */
    @Test
    fun `a container the scaffold cannot host is refused before any file exists`() {
        val invocation = invoke("scaffold", "Sample App", "--state", "viewmodel", "--injection", "hilt", "--out", output().path)

        assertEquals(ExitCode.Unusable, invocation.exit)
        val message = invocation.err.toString()
        assertTrue(message.contains("hilt"), message)
        assertTrue(message.contains("commonMain"), message)
        assertTrue(message.contains("lutter generate"), message)
        assertFalse(output().exists())
    }

    @Test
    fun `a missing app name is a usage failure`() {
        val invocation = invoke("scaffold", "--out", output().path)

        assertEquals(ExitCode.Unusable, invocation.exit)
        assertTrue(invocation.err.toString().contains("scaffold <app-name>"), invocation.err.toString())
    }

    /** The app name reaches `rootProject.name`, which Gradle will not accept with a colon in it. */
    @Test
    fun `an app name that cannot name a project is refused`() {
        assertEquals(ExitCode.Unusable, lutter("scaffold", "Sample: App", "--out", output().path))
        assertFalse(output().exists())
    }

    private fun write(text: String, name: String): File = File(directory, name).apply { writeText(text) }

    private companion object {

        /** The smallest clean document: two `m3.Text` children in a `core.Column`. */
        val VALID: String = """
            {
              "format": "lutter.ui-document",
              "formatVersion": 1,
              "schemaVersion": 1,
              "payload": {
                "app": {"packageName": "com.example.cli", "startPage": "p_home"},
                "components": {},
                "meta": {"name": "ScaffoldValid"},
                "nodes": {
                  "n_a": {
                    "id": "n_a",
                    "type": "m3.Text",
                    "props": {"text": {"type": "const", "value": {"type": "str", "v": "Hello"}}}
                  },
                  "n_b": {
                    "id": "n_b",
                    "type": "m3.Text",
                    "props": {"text": {"type": "const", "value": {"type": "str", "v": "World"}}}
                  },
                  "n_root": {
                    "id": "n_root",
                    "type": "core.Column",
                    "props": {"spacing": {"type": "const", "value": {"type": "dp", "v": 8}}},
                    "slots": {"children": ["n_a", "n_b"]}
                  }
                },
                "pages": {
                  "p_home": {"id": "p_home", "name": "Home", "route": "home", "root": "n_root"}
                }
              }
            }
        """.trimIndent()

        /** [VALID] with a component nobody registered, which `SchemaPass` rejects. */
        val UNKNOWN_COMPONENT: String = VALID.replace("core.Column", "acme.Nope")

        /**
         * [VALID] with one string resource and a `m3.Text` that references it.
         *
         * The literal is replaced by a `Value.Ref`, which is what makes this document exercise
         * the resource path end to end: analysis accepts it (`TextSpec.text` declares a `String`
         * resource kind), codegen spells `stringResource(Res.string.greeting)`, and the scaffold
         * has to write both the entry and the package that accessor resolves through.
         */
        /** One bundled font beside the document, referenced from a text. */
        val FONT_DOCUMENT: String = """
            {
              "format": "lutter.ui-document",
              "formatVersion": 1,
              "schemaVersion": 1,
              "payload": {
                "app": {"packageName": "com.example.cli", "startPage": "p_home"},
                "components": {},
                "meta": {"name": "ScaffoldFont"},
                "nodes": {
                  "n_display": {
                    "id": "n_display",
                    "type": "m3.Text",
                    "props": {
                      "fontFamily": {
                        "type": "const",
                        "value": {"type": "ref", "kind": "resource", "id": "r_body"}
                      },
                      "text": {"type": "const", "value": {"type": "str", "v": "Display"}}
                    }
                  },
                  "n_root": {
                    "id": "n_root",
                    "type": "core.Column",
                    "slots": {"children": ["n_display"]}
                  }
                },
                "pages": {
                  "p_home": {"id": "p_home", "name": "Home", "route": "home", "root": "n_root"}
                },
                "resources": {
                  "r_body": {
                    "id": "r_body",
                    "name": "body",
                    "kind": "font",
                    "variants": [
                      {"qualifiers": [], "source": {"type": "bundled", "path": "body.ttf"}}
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        /** One bundled image beside the document, referenced from a page. */
        val IMAGE_DOCUMENT: String = """
            {
              "format": "lutter.ui-document",
              "formatVersion": 1,
              "schemaVersion": 1,
              "payload": {
                "app": {"packageName": "com.example.cli", "startPage": "p_home"},
                "components": {},
                "meta": {"name": "ScaffoldImage"},
                "nodes": {
                  "n_hero": {
                    "id": "n_hero",
                    "type": "m3.Image",
                    "props": {
                      "source": {
                        "type": "const",
                        "value": {"type": "ref", "kind": "resource", "id": "r_hero"}
                      },
                      "contentDescription": {"type": "const", "value": {"type": "str", "v": "Hero image"}}
                    }
                  },
                  "n_root": {
                    "id": "n_root",
                    "type": "core.Column",
                    "props": {"spacing": {"type": "const", "value": {"type": "dp", "v": 8}}},
                    "slots": {"children": ["n_hero"]}
                  }
                },
                "pages": {
                  "p_home": {"id": "p_home", "name": "Home", "route": "home", "root": "n_root"}
                },
                "resources": {
                  "r_hero": {
                    "id": "r_hero",
                    "name": "hero",
                    "kind": "image",
                    "variants": [
                      {"qualifiers": [], "source": {"type": "bundled", "path": "hero.png"}}
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val RESOURCE_DOCUMENT: String = """
            {
              "format": "lutter.ui-document",
              "formatVersion": 1,
              "schemaVersion": 1,
              "payload": {
                "app": {"packageName": "com.example.cli", "startPage": "p_home"},
                "components": {},
                "meta": {"name": "ScaffoldResource"},
                "nodes": {
                  "n_greeting": {
                    "id": "n_greeting",
                    "type": "m3.Text",
                    "props": {
                      "text": {
                        "type": "const",
                        "value": {"type": "ref", "kind": "resource", "id": "r_greeting"}
                      }
                    }
                  },
                  "n_root": {
                    "id": "n_root",
                    "type": "core.Column",
                    "props": {"spacing": {"type": "const", "value": {"type": "dp", "v": 8}}},
                    "slots": {"children": ["n_greeting"]}
                  }
                },
                "pages": {
                  "p_home": {"id": "p_home", "name": "Home", "route": "home", "root": "n_root"}
                },
                "resources": {
                  "r_greeting": {
                    "id": "r_greeting",
                    "name": "greeting",
                    "kind": "string",
                    "variants": [
                      {"qualifiers": [], "source": {"type": "text", "value": "Hello"}}
                    ]
                  }
                }
              }
            }
        """.trimIndent()
    }
}
