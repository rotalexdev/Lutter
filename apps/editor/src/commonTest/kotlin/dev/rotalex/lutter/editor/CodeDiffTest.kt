package dev.rotalex.lutter.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The code diff as a pure value: identity is empty, one edit inside a large file touches only
 * its middle, and whole files come and go by name.
 */
class CodeDiffTest {
    @Test
    fun `identical input is an empty diff`() {
        val files = mapOf("App.kt" to "fun a() {}\nfun b() {}\n")

        val diff = diffCode(files, files)

        assertTrue(diff.isEmpty)
        assertEquals(0, diff.added)
        assertEquals(0, diff.removed)
    }

    @Test
    fun `one changed line in a large file diffs only that line`() {
        val before: List<String> = (0 until 5000).map { "line$it()" }
        val after: List<String> = before.toMutableList().also { it[2500] = "changed()" }
        val baseline = mapOf("Big.kt" to before.joinToString("\n") + "\n")
        val current = mapOf("Big.kt" to after.joinToString("\n") + "\n")

        val diff = diffCode(baseline, current)

        assertEquals(1, diff.files.size)
        assertEquals(1, diff.added)
        assertEquals(1, diff.removed)
        val flagged: List<DiffLine> =
            diff.files
                .single()
                .lines
                .filter { it.kind != DiffLine.Kind.Context }
        assertEquals(
            listOf(
                DiffLine(DiffLine.Kind.Removed, "line2500()"),
                DiffLine(DiffLine.Kind.Added, "changed()"),
            ),
            flagged,
        )
    }

    @Test
    fun `a moved block reads as a removal plus an addition of the same lines`() {
        val before = "a()\nb()\nc()\nd()\n"
        val after = "a()\nc()\nd()\nb()\n"

        val diff = diffCode(mapOf("F.kt" to before), mapOf("F.kt" to after))

        // Prefix/suffix trimming leaves b() as the whole middle on both sides: the move
        // is reported honestly as one removal and one addition of the same line.
        assertEquals(1, diff.added)
        assertEquals(1, diff.removed)
        val flagged: List<DiffLine> =
            diff.files
                .single()
                .lines
                .filter { it.kind != DiffLine.Kind.Context }
        assertEquals(
            listOf(
                DiffLine(DiffLine.Kind.Removed, "b()"),
                DiffLine(DiffLine.Kind.Added, "b()"),
            ),
            flagged,
        )
    }

    @Test
    fun `added and removed files are named as such with every line flagged`() {
        val baseline = mapOf("Old.kt" to "old()\n")
        val current = mapOf("New.kt" to "new()\nnewer()\n")

        val diff = diffCode(baseline, current)

        assertEquals(listOf("New.kt", "Old.kt"), diff.files.map { it.path })
        val added = diff.files.single { it.path == "New.kt" }
        val removed = diff.files.single { it.path == "Old.kt" }
        assertTrue(added.addedFile)
        assertTrue(removed.removedFile)
        assertEquals(2, added.added)
        assertEquals(1, removed.removed)
    }

    @Test
    fun `a trailing newline alone does not manufacture a diff`() {
        val diff =
            diffCode(
                mapOf("F.kt" to "a()\n"),
                mapOf("F.kt" to "a()"),
            )

        assertTrue(diff.isEmpty, "the final newline is not a line: $diff")
    }

    @Test
    fun `an inserted line in the middle keeps its neighbours as context`() {
        val diff =
            diffCode(
                mapOf("F.kt" to "a()\nc()\n"),
                mapOf("F.kt" to "a()\nb()\nc()\n"),
            )

        val file = diff.files.single()
        assertEquals(1, diff.added)
        assertEquals(0, diff.removed)
        assertEquals(DiffLine.Kind.Added, file.lines[1].kind)
        assertEquals("b()", file.lines[1].text)
        assertEquals(DiffLine.Kind.Context, file.lines[0].kind)
        assertEquals(DiffLine.Kind.Context, file.lines[2].kind)
    }
}
