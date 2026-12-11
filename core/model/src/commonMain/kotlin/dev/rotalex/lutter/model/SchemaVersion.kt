package dev.rotalex.lutter.model

/**
 * Version of the schema itself: the shape of the component, modifier and action vocabulary.
 *
 * Separate from [FORMAT_VERSION] because the two move for different reasons. A schema change
 * means a document can mean something new; a format change means the same document is
 * written or read differently. A migration that bumps one does not have to bump the other,
 * and conflating them turns every format tweak into a schema migration.
 *
 * ### Why this is 2 while [FORMAT_VERSION] stays 1
 *
 * Phases 18–24 added vocabulary a v1 document did not have — records and lists, embedded
 * resources, breakpoints, plurals, accessibility properties, platform hosts and bound async
 * calls — and every one of them arrived as a field with a default (the `StateDecl.external`
 * and `ResourceSource.Embedded.data` precedents). A v1 payload is therefore a valid v2
 * payload byte for byte, which is exactly what the registered `1→2` step says; the version
 * moved so a document can *claim* the vocabulary, not because its bytes changed. The JSON
 * envelope layout did not move at all, so [FORMAT_VERSION] remains 1.
 */
public const val CURRENT_SCHEMA_VERSION: Int = 2

/**
 * Version of the on-disk representation: envelope layout, encoding of values, key ordering.
 *
 * Bumped whenever a document written by an older version cannot be read by this one without
 * a migration.
 */
public const val FORMAT_VERSION: Int = 1
