package dev.rotalex.lutter.serialization

import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.Cardinality
import dev.rotalex.lutter.schema.component.ChildFilter
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import dev.rotalex.lutter.testsupport.generator.DocumentGenerator
import dev.rotalex.lutter.testsupport.generator.GeneratedDocument
import dev.rotalex.lutter.testsupport.generator.ThemeSelection
import dev.rotalex.lutter.testsupport.generator.describe
import dev.rotalex.lutter.testsupport.generator.generatorSchema
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.SerializationException

/**
 * Generated round trips as a Kotest spec, mirroring
 * `RoundTripPropertyTest` assertion for assertion over a thousand
 * generated documents rather than a fixture.
 *
 * Tenth file of the T2 migration inside `:core:serialization`
 * (odd/tasks/test-stack-modernization.md): the kotlin.test original stays
 * until this spec has proven parity on the desktop target, then it is
 * deleted in its own commit.
 */
class RoundTripPropertyKotestTest :
    FunSpec({

        test("a generated document decodes back to the same document") {
            val failures = mutableListOf<String>()

            for (seed in specSeeds(SPEC_SEED_COUNT)) {
                val generated = DocumentGenerator(specPropertySchema, seed).generate()
                val encoded = JsonDocumentCodec.encode(generated.document)

                val decoded: UiDocument? =
                    try {
                        JsonDocumentCodec.decode(encoded).document
                    } catch (failure: SerializationException) {
                        failures += "seed $seed: decoding the codec's own encoding failed: ${failure.message}\n" +
                            specRenderGenerated(generated)
                        null
                    }

                if (decoded != null) {
                    val difference = specFirstDifference(generated.document, decoded)
                    if (difference != null) {
                        failures += "seed $seed: decode(encode(d)) is not d:\n$difference\n" +
                            specRenderGenerated(generated)
                    }
                }

                if (failures.size >= SPEC_REPORT_LIMIT) break
            }

            failures shouldBe emptyList<String>()
        }

        test("encoding a document through the codec twice gives the same bytes") {
            val failures = mutableListOf<String>()

            for (seed in specSeeds(SPEC_SEED_COUNT)) {
                val generated = DocumentGenerator(specPropertySchema, seed).generate()
                val first = JsonDocumentCodec.encode(generated.document)

                val reEncoded: ByteArray? =
                    try {
                        val once = JsonDocumentCodec.decode(first).document
                        val second = JsonDocumentCodec.encode(once)
                        JsonDocumentCodec.encode(JsonDocumentCodec.decode(second).document)
                    } catch (failure: SerializationException) {
                        failures += "seed $seed: a second pass through the codec failed: ${failure.message}\n" +
                            specRenderGenerated(generated)
                        null
                    }

                if (reEncoded != null && !first.contentEquals(reEncoded)) {
                    failures += "seed $seed: encode(decode(encode(d))) is not encode(d): " +
                        "${first.size} bytes against ${reEncoded.size}.\n" +
                        "${specFirstByteDifference(first, reEncoded)}\n" +
                        specRenderGenerated(generated)
                }

                if (failures.size >= SPEC_REPORT_LIMIT) break
            }

            failures shouldBe emptyList<String>()
        }

        test("the corpus reaches every shape the schema declares") {
            val placed = mutableSetOf<ComponentType>()
            val cardinalities = mutableSetOf<Cardinality>()
            val filters = mutableSetOf<ChildFilter>()
            val themes = mutableSetOf<ThemeSelection>()
            var withInstances = 0
            var smallest = Int.MAX_VALUE
            var largest = 0
            var total = 0

            for (seed in specSeeds(SPEC_SEED_COUNT)) {
                val generated = DocumentGenerator(specPropertySchema, seed).generate()
                placed += generated.plan.componentUsage.keys
                cardinalities += generated.plan.slotShapes.map { it.cardinality }
                filters += generated.plan.slotShapes.map { it.filter }
                themes += generated.plan.theme
                if (generated.plan.instantiatedComponents.isNotEmpty()) withInstances += 1
                val size = generated.document.nodes.size
                smallest = minOf(smallest, size)
                largest = maxOf(largest, size)
                total += size
            }

            val census =
                "seeds 0 until $SPEC_SEED_COUNT; " +
                    "nodes $smallest to $largest, ${total / SPEC_SEED_COUNT} on average; " +
                    "$withInstances documents carrying a document-component instance"

            val registered: Set<ComponentType> =
                specPropertySchema.components
                    .all()
                    .map { it.type }
                    .toSet()
            val neverPlaced: List<ComponentType> = registered.filterNot { it in placed }

            neverPlaced shouldBe emptyList()
            val expectedCardinalities =
                specPropertySchema.components
                    .all()
                    .flatMap { it.slots }
                    .map { it.cardinality }
                    .toSet()

            cardinalities shouldBe expectedCardinalities

            val expectedFilters =
                specPropertySchema.components
                    .all()
                    .flatMap { it.slots }
                    .map { it.accepts }
                    .toSet()

            filters shouldBe expectedFilters
            themes shouldBe ThemeSelection.entries.toSet()
            (withInstances > 0) shouldBe true
            (largest > smallest) shouldBe true
        }
    })

/** The schema the corpus is generated against and read back against, cached for the run. */
private val specPropertySchema: Schema<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> =
    generatorSchema()

/** How many seeds the corpus has: `0L` up to but not including this many. */
private const val SPEC_SEED_COUNT: Int = 1_000

/** Enough failures to show every distinct cause, few enough to stay readable. */
private const val SPEC_REPORT_LIMIT: Int = 5

private fun specSeeds(count: Int): List<Long> = (0L until count.toLong()).toList()

/** The first place two documents differ, as an address, or `null` when they are equal. */
private fun specFirstDifference(
    left: UiDocument,
    right: UiDocument,
): String? {
    if (left.meta != right.meta) return "meta:\n  left  = ${left.meta}\n  right = ${right.meta}"
    if (left.app.packageName != right.app.packageName) {
        return "app.packageName:\n  left  = '${left.app.packageName}'" +
            "\n  right = '${right.app.packageName}'"
    }
    if (left.app.startPage != right.app.startPage) {
        return "app.startPage:\n  left  = '${left.app.startPage}'\n  right = '${right.app.startPage}'"
    }
    if (left.appState != right.appState) {
        return "appState:\n  left  = ${left.appState}\n  right = ${right.appState}"
    }
    if (left.dataModels != right.dataModels) {
        return "dataModels:\n  left  = ${left.dataModels}\n  right = ${right.dataModels}"
    }
    if (left.enums != right.enums) return "enums:\n  left  = ${left.enums}\n  right = ${right.enums}"
    if (left.hostFunctions != right.hostFunctions) {
        return "hostFunctions:\n  left  = ${left.hostFunctions}\n  right = ${right.hostFunctions}"
    }
    if (left.themes != right.themes) return "themes:\n  left  = ${left.themes}\n  right = ${right.themes}"
    if (left.theme != right.theme) return "theme:\n  left  = ${left.theme}\n  right = ${right.theme}"
    if (left.resources != right.resources) {
        return "resources:\n  left  = ${left.resources}\n  right = ${right.resources}"
    }

    for (key in left.pages.keys + right.pages.keys) {
        val found = left.pages[key]
        val other = right.pages[key]
        if (found == other) continue
        return "pages['$key']:\n  left  = $found\n  right = $other"
    }
    for (key in left.components.keys + right.components.keys) {
        val found = left.components[key]
        val other = right.components[key]
        if (found == other) continue
        return "components['$key']:\n  left  = $found\n  right = $other"
    }

    val leftIds = left.nodes.ids().toList()
    val rightIds = right.nodes.ids().toList()
    if (leftIds != rightIds) {
        val onlyLeft = leftIds.filterNot { it in rightIds }
        val onlyRight = rightIds.filterNot { it in leftIds }
        return "node ids differ:\n  only in left  = $onlyLeft\n  only in right = $onlyRight" +
            "\n  left order  = $leftIds\n  right order = $rightIds"
    }
    for (id in leftIds) {
        val found = left.nodes[id]
        val other = right.nodes[id]
        if (found == other) continue
        return "nodes['$id']:\n  left  = $found\n  right = $other"
    }
    return null
}

/** Where two byte arrays first differ, as an offset and the two runs around it. */
private fun specFirstByteDifference(
    left: ByteArray,
    right: ByteArray,
): String {
    val shared = minOf(left.size, right.size)
    var at = 0
    while (at < shared && left[at] == right[at]) at += 1
    if (at == shared && left.size == right.size) {
        return "the two byte strings are equal, which this message should never be reached from"
    }

    val from = maxOf(0, at - SPEC_CONTEXT_BYTES)
    val leftRun = left.copyOfRange(from, minOf(left.size, at + SPEC_CONTEXT_BYTES)).decodeToString()
    val rightRun = right.copyOfRange(from, minOf(right.size, at + SPEC_CONTEXT_BYTES)).decodeToString()
    return "first difference at offset $at, from $from:\n" +
        "  left  = $leftRun\n" +
        "  right = $rightRun"
}

/** Bytes of context either side of the first difference. */
private const val SPEC_CONTEXT_BYTES: Int = 16

/** The whole document and the plan that produced it, as text. */
private fun specRenderGenerated(generated: GeneratedDocument): String =
    buildString {
        val document = generated.document
        append("seed          ").append(generated.seed).append('\n')
        append("plan          ").append(generated.plan.describe()).append('\n')
        append("meta          ").append(document.meta).append('\n')
        append("app           ").append(document.app.packageName)
        append(" startPage=").append(document.app.startPage).append('\n')
        append("pages         ")
        append(
            document.pages.values
                .sortedBy { it.id.value }
                .joinToString(" | "),
        ).append('\n')
        append("components    ")
        append(
            document.components.values
                .sortedBy { it.id.value }
                .joinToString(" | "),
        ).append('\n')
        append("appState      ").append(document.appState).append('\n')
        append("dataModels    ").append(document.dataModels).append('\n')
        append("enums         ").append(document.enums).append('\n')
        append("hostFunctions ").append(document.hostFunctions).append('\n')
        append("themes        ").append(document.themes).append('\n')
        append("theme         ").append(document.theme).append('\n')
        append("nodes\n")
        for (id in document.nodes.ids()) {
            append("  ").append(document.nodes.require(id)).append('\n')
        }
    }
