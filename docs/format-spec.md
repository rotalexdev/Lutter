# Lutter format specification — envelope, canonical JSON, and the `@SerialName` catalog

Status: the wire contract as implemented. Where this document and the code disagree,
fix the code first and then mirror it here — never the reverse. Anchors are file names
(line numbers drift); the serializer code lives in `core/serialization` and the
annotated model lives in `core/model`.

Applies to `formatVersion = 1`, frozen with the MVP envelope layout, and
`schemaVersion = 2`, the current payload contract. A version 1 document is read through
the `1 → 2` chain in Versions, migrations, and the future; version 2
is what an engine writes.

## 1. Envelope

Every encoded document is one JSON object with exactly four required fields
(`Envelope.kt`):

```json
{
  "format": "lutter.ui-document",
  "formatVersion": 1,
  "payload": { "…": "UiDocument" },
  "schemaVersion": 2
}
```

| Field | Type | Meaning |
|---|---|---|
| `format` | `String`, the literal `"lutter.ui-document"` (`FORMAT_ID`) | Format family id. Anything else is a decode error; additional formats arriving later speak through their own `DocumentCodec.formatId` on the same interface. |
| `formatVersion` | `Int`, must equal `1` (`FORMAT_VERSION`) | Envelope-layout version. Strict equality — no acceptance of larger values and no migration on it. |
| `schemaVersion` | `Int`, current `2` (`SchemaVersion.kt`) | Payload-contract version. Lower values run the registration chain (`1 → 2` today); a value above the supported one throws `UnsupportedFutureVersion` (a `SerializationException`); `0` refuses — the format has never had a v0. |
| `payload` | `UiDocument`, required | The document; the canonical rules and the discriminator rules below apply inside it and nowhere else. |

Decode semantics (`Envelope.kt`, `JsonDocumentCodec.kt`):

- The header is validated before the payload. Unknown envelope keys, a wrong `format`,
  or a missing field is a decode error — unknown keys are never silently ignored.
- The one escape hatch is `DecodeOptions(lenient = true)`, tools-only: it strips unknown
  header keys and re-decodes strictly. The payload below the header stays strict either
  way: the tools-door exists so a tool may tolerate a hand-edited header without
  relaxing anything else.
- A successful decode returns `DecodeResult`; `migratedFrom` is the `schemaVersion` the
  envelope named when the chain carried it forward, and `null` when the document arrived
  at the current version (the migrations section below).

## 2. Canonical JSON rules

Canonical bytes come from one writer (`CanonicalJsonWriter.kt`) and one serializer
configuration (`LutterJson.kt`); nothing canonicalizes ad hoc at call sites.

| # | Rule |
|---|---|
| 1 | Object keys are sorted recursively, by UTF-16 code-unit order. Node ids in the `nodes` table are object keys, so the nodes table is sorted through this same rule. |
| 2 | Arrays keep model order — order is data and the writer never sorts it. |
| 3 | Pretty-printed with a two-space indent, LF line endings, one trailing newline; empty containers stay inline (`{}`, `[]`). |
| 4 | Scalars are written verbatim; the writer applies no second number formatter. Number spelling is owned by the serializers — the canonical-numbers section below. |
| 5 | `encodeDefaults = false`: a model default is not written. Changing a model's default value is therefore a persisted-shape change — the kind of change a schema migration must own. |
| 6 | `explicitNulls = false`: absent equals null on the wire; a null is never spelled. |
| 7 | Set-typed values get no ordering rule from the writer today — only object keys are sorted. The open-items section at the end records this. |

The absence and defaults rules together are the format's own contract: a key omitted
because of rule 5 reads as the model default of the property that declares one, and a
key omitted because of rule 6 reads as null only for a defaultless nullable, which is
why omitting a nullable was safe to make legal at all.

## 3. Canonical numbers

Floats and doubles serialize through `CanonicalFloat`/`CanonicalDouble` and
`CanonicalNumbers.kt` (core/model), not through the platform's own number wording:

- Text is produced from a scaled integer (`value × 10⁴`), rounded to the *nearest with
  ties away from zero*; at most four fractional digits, trailing zeros trimmed.
- The text is written as an unquoted JSON literal — never via `Double.toString()` or
  locale printf — so the bytes are JVM-independent and carry no `E`/exponent spelling.
  A binary encoder receives the same value through `encodeFloat`/`encodeDouble` instead;
  the canonical text is still computed first, so non-finite and out-of-range values are
  refused identically under both arms (see the CBOR section below).
- Negative zero is written as positive `0`; a value that underflows to zero becomes `0`.
- NaN and ±Infinity are refused, and absolute magnitudes above `MAX_CANONICAL_MAGNITUDE`
  (2.0e11) are refused: encoding throws rather than emitting a lossy number.
- `num.format`'s companion spelling (`fixedDecimalText`) is a rendering helper, kept
  width-clamped to 9 digits; it is not the wire rule.
- Decoders re-canonicalize, so a document read back and re-encoded is byte-identical to
  the original canonical bytes — the round-trip property the format rests on.

## 4. Polymorphism on the wire

One discriminator spelling: `"type"`. Every polymorphic union in the model carries its
own `@JsonClassDiscriminator("type")`; the `LutterJson` configuration's
`classDiscriminator = "k"` is overridden by each union, so `"k"` does not appear on the
wire for any of them. Non-polymorphic classes serialize as flat members with no
discriminator at all. Tag values are the catalog below. The CBOR arm ignores the JSON
annotation and writes the same tags in kotlinx's binary framing (see the CBOR section below).

## 5. The `@SerialName` catalog

90 tags across 13 type families, extracted mechanically from the annotation uses in
`core/model` (comment mentions of `@SerialName` excluded). The union's declaration
file is named because a tag is only meaningful within its union's scope.

| Union (file in core/model) | Tags |
|---|---|
| `Value` (value/Value.kt) | `null, bool, i32, i64, f32, f64, str, color, dp, sp, enum, url, ref, icon, token, plural, list, obj, map` |
| `TypeRef` (type/TypeRef.kt) | `bool, i32, i64, f32, f64, str, color, dp, sp, url, nullable, list, map, enum, object, ref, token, icon, dimension` |
| `TokenKind` (type/TokenKind.kt) | `color, typography, shape, dimension` |
| `RefKind` (type/RefKind.kt) | `page, component, resource, dataModel` |
| `Expr` (expr/Expr.kt) | `const, ref, member, call, unary, binary, if, list, template` · scope-reference union: `state, param, event, item` |
| `Operators` (expr/Operators.kt) | `not, neg, add, sub, mul, eq, neq, lt, le, gt, ge, and, or` |
| `PropertyValue` (expr/PropertyValue.kt) | `const, expr` |
| `Persistence` (doc/StateDecl.kt) | `none, saveable` |
| Resources (doc/ResourceDecl.kt) | source: `text, bundled, remote, embedded` · kind: `string, image, font, icon, file, plural` · qualifier: `locale, density, theme` · plural category: `zero, one, two, few, many, other` |
| Theme (doc/ThemeDecl.kt) | `material3` |
| Node ownership (index/DocumentIndex.kt) | `page, component` |

One field is additive without a tag: `StateDecl.external` (doc/ExternalStateDecl.kt) is a nullable
object carrying only an adapter name, so a document that never mentions it writes no key and every
document written before it existed re-encodes to the same bytes. It adds no member to any tagged
union — the element type is `StateDecl.type`, and `Flow<T>` is not spellable here by design.

Two facts a reader of the catalog must hold at once:

- Tags are deliberately *reused* across unions (`bool`, `list`, `icon`, `page`,
  `const`, …). That is safe: each union serializes through its own set of serializers,
  so no kotlinx conflict and no cross-union meaning bleed — but a tag is only
  interpretable together with its union.
- Within one union the set of tags is the discriminated alphabet: an unknown tag there
  is a decode error, and a renamed one is a data migration. Adding or renaming a tag
  never silently changes the wire — the catalog documents the change, and the schema
  version carries it. `@SerialName` names are the persistence contract: renaming a
  Kotlin class is safe, renaming its serial name is not.

### Embedded payloads

An `embedded` resource source carries its bytes inside the document (D44):

```json
{"type": "embedded", "hash": "<64 lowercase hex chars>", "data": "<base64>"}
```

- `data` is the payload in standard Base64 (with padding, on one line). `hash` is the
  full lowercase hex SHA-256 of the decoded bytes.
- `data` defaults to empty for documents written before the field existed: they still
  decode, and the resource simply never resolves. No envelope key and no sidecar file
  exists, so a document with an embedded payload is one self-contained JSON value.
- Verification is not the codec's job. The resource provider checks the hash when the
  resource is loaded (and the CLI checks again when scaffolding); undecodable data, an
  empty payload or a hash mismatch answers as an ordinary miss, never as a decode error.

### Qualifier selection

Variants are selected by subset matching: every qualifier a variant declares must be
present in the environment, the most specific answering variant wins, and ties break
canonically (D45). The environment is fixed when the resource provider is constructed:
density (dpi = round(density × 160)) and the theme variant come from the host at that
point, while locale still arrives per `stringFor` call. Matching is exact, so a density
variant answers only at its own dpi; documents that need other densities declare the
unqualified fallback, which always answers.

Locale matching ladders (D46): the exact tag first, then its language subtag, then the
locale-less default variant — `es-MX` reads the document's `es` before its default.
Analysis requires that default variant on every String and Plural declaration, so the
ladder always has a floor. A Plural declaration's variants carry `plurals`, a map from
CLDR category (`zero`, `one`, `two`, `few`, `many`, `other`) to form; `other` is
required on every variant. A counted use is a `plural` value naming the declaration and
a constant count: `{"type": "plural", "id": "r_items", "count": 2}`. Forms print the
count through the `%1$d` placeholder compose-resources substitutes. Analysis rejects
plural forms on non-plural declarations and malformed locale tags.

## 6. Versions, migrations, and the future

The migration machinery (`Migrations.kt`, `Migration.kt`, core/serialization):

- The registry holds one step, `1 → 2`. Phases 18–24 added only defaulted fields
  (D44/D46), so a v1 payload is already a valid v2 payload and the step returns it
  unchanged. The version moved so a document can claim the vocabulary; the bytes did
  not move.
- The v1 surface is frozen at MVP release, so any persisted-shape change after the
  freeze goes through a new schema version and a chain entry.
- The chain routes sequentially: versions sorted ascending, contiguous, no gaps; each
  entry is a pure `JsonObject → JsonObject` function; released entries are immutable
  forever after they ship.
- `lutter migrate` reads a document at any version the chain can reach the current one
  from and writes canonical current bytes (see `docs/cli.md`).
- Migrations run on JSON only (ADR-006): the binary arm carries the current schema, and
  an older binary document is refused with a message naming `lutter migrate`.

The envelope gates this from the outside: `formatVersion` mismatches are envelope
errors, and the payload only ever sees chains for its own `schemaVersion`.

## 7. CBOR — the binary arm

`CborDocumentCodec` (`CborDocumentCodec.kt`, ADR-019) writes the same `Envelope` with
the same `UiDocument` payload through kotlinx-serialization-cbor:

- `formatId` is still `"lutter.ui-document"`; the four envelope fields and the model's
  `@SerialName` tags are the same contract in both encodings.
- The encoder is deterministic: definite-length maps and arrays
  (`useDefiniteLengthEncoding = true`), defaults omitted, map keys in canonical
  (UTF-16 lexicographic, sorted) order at every level, and the node table written in
  sorted id order. Equal documents therefore write equal bytes no matter how their
  maps were built; the order is the JSON writer's, applied once and reused.
- Polymorphic unions use kotlinx's non-JSON form — a two-element array of serial name
  and body — rather than the JSON `"type"` discriminator. The tags are the same; only
  their framing differs.
- Canonical numerics store the IEEE value (`dp`, `sp`, `f32`, `f64`), not the canonical
  text, because a binary number has no text to keep. Decoding canonicalizes, so a
  document read from CBOR re-encodes to the same canonical JSON bytes.
- CBOR carries the **current** schema only. An older `schemaVersion` is refused with a
  message naming `lutter migrate`; a newer one throws `UnsupportedFutureVersion`.
- `DecodeOptions(lenient = true)` is the JSON tools-door and is refused by this arm
  rather than silently relaxing unknown keys below the header.

## 8. A real wire sample

Reference fixtures, real bytes as committed:

- `core/serialization/src/commonTest/resources/migrations/v1.json` — a canonical v1
  document, kept forever and never edited,
- `…/migrations/v1.migrated.json` — what the `1 → 2` chain produces from it; it differs
  from `v1.json` only in `schemaVersion`,
- `…/migrations/v2.json` and `…/migrations/v2.migrated.json` — the same document
  authored at the current version and its pass-through golden; both are byte-identical
  to `v1.migrated.json`, which is the identity step stated as bytes,
- and the conformance bundle under `integration/generated-compile/fixtures/` — every one
  stays at `schemaVersion 1` on disk, decodes through the `1 → 2` path, analyses clean
  and generates the pinned bytes in CI.

The sample's envelope excerpt, verbatim from `v1.json`:

```json
{
  "format": "lutter.ui-document",
  "formatVersion": 1,
  "payload": {
    "app": { "packageName": "com.example.counter", "startPage": "p_home" },
    "components": {},
    "meta": { "name": "Counter" }
```

The excerpt is the file's opening lines, verbatim, stopping inside the payload. The canonical
rules work unaided: `format` and `formatVersion` open the envelope, the payload's keys are
sorted (`app` < `components` < `meta`), values use two-space indent, and no null is spelled.
`schemaVersion` sorts after `payload`, so it closes the object on line 86, just before the
final brace.

## 9. Promised by the plan, not on the wire

Recorded here so the spec never teaches a fiction — each bullet holds on today's tree:

- The const envelope is not collapsed today: the wire carries the full
  `{"type":"const","value":…}` shape and `PropertyValueTest` asserts it. A collapsed
  bare-value spelling would be bytes a v1 decoder refuses; it can only belong to a
  future version with its own migration.
- Set-typed values have no ordering rule — only object keys are sorted.
  `ResourceVariant.qualifiers` is the current field that notices the difference.
- The version constants live in `core/model`'s `SchemaVersion.kt`
  (`dev.rotalex.lutter.model.CURRENT_SCHEMA_VERSION` and `FORMAT_VERSION`) and are
  imported by the serializer; which module owns them is a cosmetic choice and not part
  of the wire contract.
