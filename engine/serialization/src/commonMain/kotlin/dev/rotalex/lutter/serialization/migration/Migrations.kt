package dev.rotalex.lutter.serialization

import kotlinx.serialization.json.JsonObject

/**
 * The registered document chain (PLAN §19.2, §32 Phase 25).
 *
 * ### One step, and why it changes nothing
 *
 * `1 → 2` is the first real entry: Phases 18–24 added records and lists, embedded resources,
 * breakpoints, plurals, accessibility properties, platform hosts and bound async calls, and
 * every one of them arrived as a field with a default (the `StateDecl.external` and
 * `ResourceSource.Embedded.data` precedents). A v1 payload is therefore already a valid v2
 * payload, and the step returns it untouched. **The version moved so a document can claim
 * the vocabulary, not because its bytes changed** — which is why the frozen corpus's
 * `v1.migrated.json` and `v2.json` are byte-identical.
 *
 * The step is real machinery rather than a version bump hidden in the decoder: it goes
 * through [MigrationChain], it is contiguous, it is checked by `MigrationChainTest`, and the
 * next persisted-shape change that is *not* additive appends a step here instead of
 * rewriting the one already released. Released entries are immutable (§19.5).
 */
public val Migrations: MigrationChain = MigrationChain(listOf(Schema1To2))

/**
 * `1 → 2`: the v1 payload, unchanged.
 *
 * Every model addition between the two versions was an additive default (D44, D46), so
 * there is nothing to rewrite. The step exists so the chain is the only path a version
 * change can take: a decoder that special-cased "1 is close enough to 2" would be a second
 * migration mechanism, and the one that runs would depend on which file was being read.
 */
private object Schema1To2 : Migration {
    override val from: Int = 1
    override val to: Int = 2
    override fun apply(payload: JsonObject): JsonObject = payload
}
