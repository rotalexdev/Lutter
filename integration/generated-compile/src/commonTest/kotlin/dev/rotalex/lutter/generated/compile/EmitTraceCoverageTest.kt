package dev.rotalex.lutter.generated.compile

import dev.rotalex.lutter.codegen.CodegenOptions
import dev.rotalex.lutter.codegen.KotlinGenerator
import dev.rotalex.lutter.codegen.TracedFile
import dev.rotalex.lutter.model.diagnostic.Severity
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.schema.component.CodegenBinding
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * PLAN §32 18.6 T4: every widget a fixture emits is traced to exactly one span, and the spans nest.
 *
 * The code pane's whole promise is that the text it shows is the text that emits the selected node,
 * scrolled to where that node starts. That is a claim about **provenance**, and provenance is the
 * one thing a test can check without trusting the printer: the span was written while printing, so
 * the test asks whether the characters inside it are the ones the node's call produced.
 *
 * Four invariants, each of which a plausible implementation gets wrong:
 *
 * 1. **The traced text is the ordinary text.** Markers ride on the string and are stripped at the
 *    end, so a leak would corrupt every golden; this compares the two generations byte for byte.
 * 2. **A span holds its node's call.** Its text names the component — `Text(` for `m3.Text` — so a
 *    span over the wrong region fails here rather than in a screenshot.
 * 3. **A span contains its descendants.** A parent's content lambda wraps its children, so a
 *    child's span sits inside the parent's. An implementation that traced only leaves would pass
 *    (2) and fail this.
 * 4. **Every node is traced, except the ones that are not calls.** A slot outlet draws no box of
 *    its own, so it carries no trace; every other node in a page or component carries exactly one.
 *    A silent drop is the failure this catches.
 *
 * The harness is `CodegenGoldenTest`'s, deliberately: the same fixtures, the same analyze-then-
 * generate order, the same diagnostics handed to the generator. A trace test over different input
 * would prove something about a different document set.
 */
class EmitTraceCoverageTest {

    @Test
    fun `every fixture traces every widget to one span that contains its descendants`() {
        val ids: List<String> = (FixtureDocuments.ids + NavigatingFixtureDocuments.ids).sorted()
        assertTrue(ids.isNotEmpty(), "No fixtures: this test would pass by covering nothing")
        for (id in ids) fixture(id)
    }

    private fun fixture(id: String) {
        val schema = ConformanceHarness.schema()
        val analysis = ConformanceHarness.analyze(schema, id, documents(id))
        assertTrue(analysis.diagnostics.isEmpty(), "fixture '$id': ${analysis.diagnostics}")
        val resolved = assertNotNull(analysis.resolved, "fixture '$id' resolved nothing")
        val generator = KotlinGenerator(schema, CodegenOptions(GENERATED_PACKAGE + id))

        val plain = generator.generate(resolved, analysis.diagnostics)
        assertTrue(
            plain.diagnostics.none { it.severity == Severity.Error },
            "fixture '$id' refused to generate: ${plain.diagnostics}",
        )
        val traced = generator.generateTraced(resolved, analysis.diagnostics)
        assertEquals(
            plain.files.files.map { it.path },
            traced.result.files.files.map { it.path },
            "fixture '$id': tracing changed which files are generated",
        )
        plain.files.files.zip(traced.result.files.files).forEach { (ordinary, tracedFile) ->
            assertEquals(
                ordinary.content,
                tracedFile.content,
                "fixture '$id': '${ordinary.path}' differs when traced, so a marker leaked",
            )
        }
        assertEquals(
            traced.result.files.files.map { it.path },
            traced.files.map { it.path },
            "fixture '$id': the traced files are not the generated files",
        )

        val nodes: Map<NodeId, ResolvedNode> = resolved.nodes
        for (file in traced.files) assertFile(id, file, nodes)

        // Coverage, over the nodes a page or component actually reaches: an orphan in the index is
        // not emitted by anything, and demanding a span for it would fail on a document that is
        // right.
        val reachable: Set<NodeId> =
            (resolved.pages.values.map { it.root } + resolved.components.values)
                .flatMap { root -> descendants(root) + root }
                .map { it.id }
                .toSet()
        for (node in reachable.map { nodes.getValue(it) }) {
            // A component instance has no spec of its own — `emitInstance` answers it from the
            // declaration — and it is emitted as a call like any other, so "no spec" is a call and
            // only an intrinsic is not.
            val binding: CodegenBinding? = schema.components[node.type]?.codegen
            val isCall: Boolean = binding !is CodegenBinding.Intrinsic
            val count: Int = traced.files.sumOf { file -> file.spans.count { it.nodeId == node.id } }
            if (isCall) {
                assertEquals(
                    1,
                    count,
                    "fixture '$id': node '${node.id}' of type '${node.type.value}' is emitted as a " +
                        "call and is traced $count times",
                )
            } else {
                assertEquals(
                    0,
                    count,
                    "fixture '$id': node '${node.id}' of type '${node.type.value}' is not a call and " +
                        "must carry no span",
                )
            }
        }
    }

    private fun assertFile(
        id: String,
        file: TracedFile,
        nodes: Map<NodeId, ResolvedNode>,
    ) {
        for (span in file.spans) {
            assertTrue(span.start >= 0, "fixture '$id': '${file.path}' has a negative span start")
            assertTrue(
                span.start < span.end && span.end <= file.text.length,
                "fixture '$id': '${file.path}' span ${span.start}..${span.end} of ${file.text.length} " +
                    "characters is not a range inside the file",
            )
            val node: ResolvedNode = assertNotNull(
                nodes[span.nodeId],
                "fixture '$id': '${file.path}' traces '${span.nodeId}', which the document never declares",
            )
            val call: String = node.type.value.substringAfterLast('.')
            val text: String = file.text.substring(span.start, span.end)
            // Not the type's spelling: `doc.c_badge` emits `CBadge(...)`, and a library type's
            // function can differ from its id by case alone. What must hold is that the span names
            // the component at all — letters and digits, both lowercased, so `c_badge` and `CBadge`
            // are the same word.
            assertTrue(
                spine(text).contains(spine(call)),
                "fixture '$id': '${file.path}' span for '${span.nodeId}' is \"${text.take(40)}\", " +
                    "which never names '$call'",
            )
            assertEquals(
                span.nodeId,
                file.nodeAt(span.start),
                "fixture '$id': '${file.path}' does not name '${span.nodeId}' at the start of its own span",
            )
            for (child in descendants(node)) {
                val childSpan = file.spanOf(child.id) ?: continue
                assertTrue(
                    span.start <= childSpan.start && childSpan.end <= span.end,
                    "fixture '$id': '${file.path}' puts '${child.id}' at " +
                        "${childSpan.start}..${childSpan.end}, outside its parent's " +
                        "${span.start}..${span.end}",
                )
            }
        }
        // Two spans may be disjoint or nested — never partially overlapping, which would be a
        // range that starts inside one call and ends inside another.
        val ordered = file.spans.sortedBy { it.start }
        for ((before, after) in ordered.zipWithNext()) {
            if (before.nodeId == after.nodeId) continue
            assertTrue(
                before.end <= after.start || after.end <= before.end,
                "fixture '$id': '${file.path}' spans '${before.nodeId}' " +
                    "(${before.start}..${before.end}) and '${after.nodeId}' " +
                    "(${after.start}..${after.end}) partially overlap",
            )
        }
    }

    /** A word reduced to the letters and digits that spell it: `c_badge` and `CBadge` agree. */
    private fun spine(text: String): String =
        text.lowercase().filter { it.isLetterOrDigit() }

    private fun descendants(node: ResolvedNode): List<ResolvedNode> =
        node.slots.values.flatten().flatMap { child -> listOf(child) + descendants(child) }

    private fun documents(id: String): (String) -> String =
        if (id in NavigatingFixtureDocuments.ids) {
            NavigatingFixtureDocuments::json
        } else {
            FixtureDocuments::json
        }

    private companion object {
        /** The same prefix `CodegenGoldenTest` generates with, so the traces describe its files. */
        const val GENERATED_PACKAGE: String = "dev.rotalex.lutter.generated."
    }
}
