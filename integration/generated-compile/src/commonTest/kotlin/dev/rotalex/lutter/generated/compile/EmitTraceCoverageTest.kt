package dev.rotalex.lutter.generated.compile

import dev.rotalex.lutter.codegen.CodegenOptions
import dev.rotalex.lutter.codegen.ComposeResourceStrategy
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
 * 2. **A span holds its node's call.** It opens with the callee and its parenthesis — and for a
 *    library component that callee is the binding's function name, so `m3.NavigationItem` must
 *    print `NavigationBarItem(`. A span over the wrong region fails here rather than in a
 *    screenshot.
 * 3. **A span contains its descendants.** A parent's content lambda wraps its children, so a
 *    child's span sits inside the parent's. An implementation that traced only leaves would pass
 *    (2) and fail this.
 * 4. **Every node is traced exactly once, except an intrinsic.** A library component's binding
 *    says how it is emitted, so a node whose binding is a Compose call must carry exactly one span.
 *    An intrinsic writes its own shape — `core.SlotOutlet` emits `content()` — so it may carry one
 *    or none, and its span is not required to name the type. A silent drop from a Compose call is
 *    the failure this catches; the exemption is spelled out rather than guessed per type.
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
        // The resources package the fixture task passes the CLI, and the one the committed goldens
        // were written with: a document with an image refuses to generate without it, and this test
        // generates every fixture on disk — including the ones with no `@Test` row above.
        val generator = KotlinGenerator(
            schema,
            CodegenOptions(
                basePackage = GENERATED_PACKAGE + id,
                resources = ComposeResourceStrategy(RESOURCES_PACKAGE),
            ),
        )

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

        // Coverage, over the nodes a page or component actually reaches: an orphan in the index is
        // not emitted by anything, and demanding a span for it would fail on a document that is
        // right.
        val reachable: List<ResolvedNode> =
            (resolved.pages.values.map { it.root } + resolved.components.values)
                .flatMap { root -> listOf(root) + descendants(root) }
                .distinctBy { it.id }
        val intrinsic: Set<NodeId> = reachable
            .filter { schema.components[it.type]?.codegen is CodegenBinding.Intrinsic }
            .map { it.id }
            .toSet()
        // The callee a library component must print, read from its own binding: a document type
        // and its function are not the same word — `m3.NavigationItem` emits `NavigationBarItem` —
        // so the expected name comes from the schema rather than from the type's spelling.
        val expectedCallee: Map<NodeId, String> = reachable.mapNotNull { node ->
            val binding = schema.components[node.type]?.codegen
            if (binding is CodegenBinding.ComposeCall) node.id to binding.function.name else null
        }.toMap()
        for (file in traced.files) assertFile(id, file, nodes, intrinsic, expectedCallee)
        for (node in reachable) {
            val count: Int = traced.files.sumOf { file -> file.spans.count { it.nodeId == node.id } }
            if (node.id in intrinsic) {
                // An intrinsic writes its own shape: `content()` for a slot outlet is a call and
                // is traced, and one that emitted a chain would not be. Both are its business.
                assertTrue(
                    count <= 1,
                    "fixture '$id': intrinsic node '${node.id}' of type '${node.type.value}' is " +
                        "traced $count times",
                )
            } else {
                assertEquals(
                    1,
                    count,
                    "fixture '$id': node '${node.id}' of type '${node.type.value}' is emitted as a " +
                        "call and is traced $count times",
                )
            }
        }
    }

    private fun assertFile(
        id: String,
        file: TracedFile,
        nodes: Map<NodeId, ResolvedNode>,
        intrinsic: Set<NodeId>,
        expectedCallee: Map<NodeId, String>,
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
            val text: String = file.text.substring(span.start, span.end)
            // A span is the rendering of one call, so it opens with the callee and the parenthesis
            // that follows it. For a library component the callee is the binding's function name —
            // not the document type's, which can differ by more than case.
            expectedCallee[span.nodeId]?.let { callee ->
                assertTrue(
                    opensWithCall(text, callee),
                    "fixture '$id': '${file.path}' span for '${span.nodeId}' is " +
                        "\"${text.take(40)}\", which does not open with '$callee('",
                )
            }
            assertTrue(
                text.firstOrNull()?.isLetter() == true && (text.contains('(') || text.contains(" {")),
                "fixture '$id': '${file.path}' span for '${span.nodeId}' is " +
                    "\"${text.take(40)}\", which is not a call",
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

    /**
     * Whether [text] opens with a call to [callee].
     *
     * Two shapes: `Box(...)` and `Card { ... }` — a call whose only argument is its trailing
     * content lambda prints without parentheses, which is the printer's rule and not a defect.
     */
    private fun opensWithCall(text: String, callee: String): Boolean {
        if (!text.startsWith(callee)) return false
        val rest: String = text.substring(callee.length).trimStart()
        return rest.startsWith("(") || rest.startsWith("{")
    }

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

        /** The package `generateFixtures` hands the CLI as `--resources-package`. */
        const val RESOURCES_PACKAGE: String = "dev.rotalex.lutter.generated.resources"
    }
}
