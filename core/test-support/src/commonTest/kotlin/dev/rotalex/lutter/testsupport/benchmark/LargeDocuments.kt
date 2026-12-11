package dev.rotalex.lutter.testsupport.benchmark

import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandPlanner
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.patch.PatchApplier
import dev.rotalex.lutter.editing.template.IdRemapper
import dev.rotalex.lutter.editing.template.NodeTemplate
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.SequentialIdGenerator
import dev.rotalex.lutter.testsupport.generator.DocumentGenerator
import dev.rotalex.lutter.testsupport.generator.codegenCorpusView

/** and node count. The one number every scenario below is stated against. */
internal const val BENCHMARK_TARGET_NODES: Int = 10_000

/**
 * The seed the base document is generated from.
 *
 * Any seed works, because [composeLargeDocument] grows whatever it is given; this one is
 * fixed so that the workload is a **function of a constant** and a benchmark run on two
 * machines is measuring the same document. The base document's node count is whatever seed 1
 * draws, which is a few dozen — which is precisely why the composition loop, not the seed, is
 * what reaches ten thousand.
 */
internal const val BENCHMARK_BASE_SEED: Long = 1L

/** Prefix for the node ids the clones are given. Cannot collide with the generator's own. */
internal const val BENCHMARK_NODE_PREFIX: String = "bench_n_"

/** Prefix for the ids of the pages the clones are added under. */
internal const val BENCHMARK_PAGE_PREFIX: String = "bench_p"

/** The package file layout is generated into. Fixed, like the seed, for the same reason. */
internal const val BENCHMARK_BASE_PACKAGE: String = "com.example.benchmark"

/**
 * A composed document and how it was put together.
 *
 * The counts are the workload's identity. A benchmark that does not record what it
 * measured cannot be compared with anything, and "ten thousand nodes" is not an identity: two
 * runs of this function agree on [nodes] and [pages] to the last, which is what lets a
 * regression report name a difference in the engine rather than a difference in the fixture.
 */
internal class ComposedDocument(

    /** The document. */
    val document: UiDocument,

    /** How many nodes the **generated** document held before a single page was copied. */
    val baseNodes: Int,

    /** How many pages were added to reach the target. Zero when the base document was big enough. */
    val addedPages: Int,

    /** The page every copy was taken from, named so a failure can say what it copied. */
    val copiedFrom: PageId,
) {

    /** The node count targets are stated for. */
    val nodes: Int get() = document.nodes.size

    /** How many screens the document has, copied and original. */
    val pages: Int get() = document.pages.size

    /**
 * How many nodes one copy contributed, or zero when nothing was copied.
 *
 * This is the divisor [addedPages] hides behind. The composer grows the document by cloning
 * **one subtree** — the source page's tree, re-owned by a new page — so every iteration adds
 * exactly the same number of rows and this is exact division rather than an estimate.
 *
 * It exists because the relationship it encodes is the entire explanation of the shape, and
 * because nobody reads [addedPages] on its own and thinks "a thousand": a copied page is a
 * screen and whatever sits under it, which is a handful of nodes, so reaching
 * [BENCHMARK_TARGET_NODES] takes **a thousand pages or more** rather than the few hundred an
 * unstated assumption of a larger subtree would give. `LargeDocumentTest` asserts the
 * divisor, so the prose in `refusalOf` that depends on it cannot drift into a second guess —
 * it already made one, at three hundred, with nothing in the build able to contradict it.
 *
 * Division by [addedPages] is guarded rather than assumed: the count is zero when the base
 * document was already big enough, and there is no copy to divide by in that case.
 */
    val nodesPerCopy: Int get() = if (addedPages <= 0) 0 else (nodes - baseNodes) / addedPages

    /** One line for a failure message: what was built, without the ten thousand nodes in it. */
    fun describe(): String =
        "seed $BENCHMARK_BASE_SEED, ${nodes} node(s) over ${pages} page(s) from a $baseNodes-node " +
            "base, $addedPages copies of $nodesPerCopy node(s) from '$copiedFrom'"
}

/**
 * A generated document grown to at least [target] nodes by cloning one of its own pages.
 *
 * Pure and deterministic: same arguments, same document, byte for byte. The determinism comes
 * from three choices and each of them is load-bearing.
 *
 * * **One [IdRemapper] for the whole run.** `IdRemapper`'s own KDoc calls this the supported
 * pattern — "*a bulk paste remaps twice with the same instance and is guaranteed two
 * disjoint sets of ids*" — and it is also what makes the loop affordable. A remapper per
 * copy reserves every id in the document on construction (`NodeTable.ids` is an `O(n log
 * n)` sort), so a remapper per copy is quadratic over the run and a thousand copies is a
 * hundred million string comparisons before the first measurement.
 * * **[SequentialIdGenerator], not a random one.** Ids are counted, not drawn, so the
 * thousandth copy carries the id it carried yesterday. "never derived from
 * position" is about ids the *engine* assigns to a user's nodes; `SequentialIdGenerator`'s
 * own KDoc names test and fixture documents as what it is for, and a benchmark fixture is
 * one. `BENCHMARK_NODE_PREFIX` is what keeps the counted ids disjoint from the generator's
 * own, which are `n` plus six characters from an alphabet with no underscore in it.
 * * **The base document's page, copied, and nothing else.** See the file KDoc for why this
 * is not a merge of several generated documents.
 *
 * ### What the composition deliberately does not do
 *
 * It does not renumber, re-own, or rewrite anything the cloned rows reference. Each new page
 * therefore carries the source page's [Page.params] and [Page.state] **as the same records**,
 * state ids included, and that is legal rather than a shortcut: `AnalysisPass.stateOf` builds
 * its lookup as `document.appState.plus(owned)`, so a `StateDecl` is resolved inside its
 * owner's store and two pages holding the same one is two screens that both read the same
 * scope. Codegen is equally comfortable with it — a page's state class is named from the
 * *page* (`StateEmitter.classNameOf` is `page.name + PageStateSuffix`), and every page this
 * function adds is named uniquely, so each screen emits its own holder with no collision, and
 * component state is emitted as composable locals where no name is shared at all.
 *
 * @param target the node count to reach. Every call adds at least one row, so this terminates
 * for any value at or above the base document's own size.
 * @param seed the base document's seed. See [BENCHMARK_BASE_SEED].
 * @throws IllegalStateException if the generated document has no page to copy, or if
 * [CommandPlanner] refuses an [Command.AddPage]. Both are refusals this composition cannot
 * work around, and both are better as a failure than as a document nobody checked.
 */
internal fun composeLargeDocument(
    target: Int = BENCHMARK_TARGET_NODES,
    seed: Long = BENCHMARK_BASE_SEED,
): ComposedDocument {

    val view = codegenCorpusView

    var document: UiDocument = DocumentGenerator(view, seed).generate().document

    val baseNodes: Int = document.nodes.size

    val source: Page = document.pages.values.firstOrNull()
        ?: error("seed $seed produced a document with no page, so there is nothing to copy")
    val sourceRoot: NodeId = source.root

    val ids = SequentialIdGenerator(BENCHMARK_NODE_PREFIX)
    val remapper = IdRemapper(document, ids)

    var added: Int = 0
    while (document.nodes.size < target) {
        val template: NodeTemplate =
            remapper.remap(NodeTemplate.capture(document, listOf(sourceRoot)).nodes)
        val root: Node = template.root
            ?: error("copying '$sourceRoot' out of a document that holds it produced no rows")

        val page = Page(
            id = PageId(BENCHMARK_PAGE_PREFIX + added),
            name = "BenchScreen$added",
            route = "/benchmark/$added",
            params = source.params,
            state = source.state,
            root = root.id,
        )

        val command = Command.AddPage(page, template)
        val patch = when (val planned = CommandPlanner.plan(command, document, view, ids)) {
            is CommandResult.Ok -> planned.patch
            is CommandResult.Rejected -> error(
                "adding page '${page.id}' was refused: " +
                    planned.reasons.joinToString("; ") { it.code.value + " " + it.message },
            )
        }
        document = PatchApplier.apply(patch, document)
        added += 1
    }

    return ComposedDocument(document, baseNodes, added, source.id)
}