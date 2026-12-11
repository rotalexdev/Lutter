package dev.rotalex.lutter.editing.patch

import dev.rotalex.lutter.model.action.ActionSequence
import dev.rotalex.lutter.model.action.ActionStep
import dev.rotalex.lutter.model.doc.AppSpec
import dev.rotalex.lutter.model.doc.ComponentDecl
import dev.rotalex.lutter.model.doc.DataModelDecl
import dev.rotalex.lutter.model.doc.DocumentMeta
import dev.rotalex.lutter.model.doc.EnumEntryDecl
import dev.rotalex.lutter.model.doc.EnumTypeDecl
import dev.rotalex.lutter.model.doc.HostFunctionDecl
import dev.rotalex.lutter.model.doc.ModifierEntry
import dev.rotalex.lutter.model.doc.Node
import dev.rotalex.lutter.model.doc.NodeTable
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.doc.ThemeDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ActionId
import dev.rotalex.lutter.model.ids.ComponentDeclId
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.DataModelId
import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.ModifierType
import dev.rotalex.lutter.model.ids.NodeId
import dev.rotalex.lutter.model.ids.PageId
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.ids.SlotName
import dev.rotalex.lutter.model.ids.StateId
import dev.rotalex.lutter.model.ids.ThemeId
import dev.rotalex.lutter.model.ids.TypeId
import dev.rotalex.lutter.model.type.TypeRef
import dev.rotalex.lutter.model.value.Value
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The table form of property.
 *
 * The property, verbatim: *for any valid document `d` and patch `p` produced by a command,
 * applying `p`'s inverse to the result of applying `p` to `d` gives `d` back.* Plus the second
 * half of the same sentence — applying `p` to `d` is deterministic.
 *
 * ### Why this is a table and not a generator, and what would replace it
 *
 * **No property-testing library is wired into this repository.** `gradle/libs.versions.toml`
 * carries JUnit and `kotlinx-collections-immutable` and nothing else, `settings.gradle.kts`
 * takes every other coordinate from the org-wide `rootLibs` catalog, and no module's build
 * file mentions kotest, jqwik or quickcheck. testing row for this module says
 * "patch/inverse property tests" without naming a library, and adding one would be a
 * dependency the whole build would carry for eight cases that can be written out in full.
 *
 * So this is the table: **one row per op, in both directions where an op has two**, and each
 * row states the document before, the op, and the document after. The rows do not go through
 * the applier to produce the "after" — they are written out — because a property test whose
 * oracle is the code under test is a test of nothing. Writing the expected document by hand
 * is also what makes the table legible as a specification of what each op *means*, which is
 * worth more here than a few hundred generated samples would be.
 *
 * **What would replace it:** a generator producing random documents and random well-formed op
 * sequences over them, asserting the same identity, with the generators shrunk to a failing
 * case. The two properties the table cannot reach are the ones that need breadth rather than
 * depth — long op sequences where the round trip depends on an interaction nobody thought of,
 * and documents large enough for `NodeTable`'s structural sharing or the position rules in
 * `PatchApplier.applyMove` to matter. The third test in this file is the small version of the
 * first: three ops that interact on one tree, undone in reverse order, where every position
 * has to come back. A generator would generate that case; this file writes it down so that a
 * reviewer can see why it is there.
 *
 * ### What the fixtures are
 *
 * Hand-built, for the reason `UiDocumentTest` builds its own rather than using the DSL: an
 * expected document that is derived from the same helpers the base document came from is
 * legible, and a helper with seventeen parameters would not be. Five nodes, every declaration
 * container, and one node in each position a move can start or end at.
 */
class PatchRoundTripTest {

    @Test
    fun `every op applies forwards and its inverse applies backwards`() {
        for (case in CASES) {
            val patch = Patch(listOf(case.op))

            val applied = PatchApplier.apply(patch, case.before)
            val restored = PatchApplier.apply(patch.inverse(), applied)

            assertEquals(treeOf(case.after), treeOf(applied), "forward, ${case.name}: node tree")
            assertEquals(case.after, applied, "forward, ${case.name}: whole document")
            assertEquals(treeOf(case.before), treeOf(restored), "inverse, ${case.name}: node tree")
            assertEquals(case.before, restored, "inverse, ${case.name}: whole document")
        }
    }

    /**
 * The table is only worth what it covers, and a row that was forgotten leaves no trace.
 *
 * Eleven distinct op classes is the whole of the set — eight, plus D30's `PutNodes`,
 * D31's `SetTheme` and `SetComponentVersion` — so anything less than eleven means an
 * op nobody round-tripped and the test above passed anyway.
 *
 * **This count is a floor, not a ceiling, and it did not catch the twelfth op on its own.**
 * `SetComponentVersion` was added to [PatchOp] with no row here, and this test kept passing:
 * `covered.size` was still ten, because the table was still covering ten ops — the same ten.
 * A count answers "is the table as big as the set", never "does the table hold the set", and
 * those are different questions whenever the new op is one the table has not heard of. The
 * rows below are the real coverage; this number is the thing that notices when one is
 * dropped again.
 *
 * Counting classes and not ops is deliberate: [PatchOp.PutRecord] is one class with eight
 * payloads, and a table could satisfy a count of eleven while every one of its eight
 * references went untested. The rows for the two list containers and for the selection are
 * therefore checked by name as well — see the next test.
 */
    @Test
    fun `the table names every op in the closed set`() {
        val covered = CASES.mapTo(mutableSetOf()) { it.op::class }

        assertEquals(11, covered.size, "the table covers ${covered.size} of the set's eleven ops")
    }

    /**
 * Every `RecordRef` variant the table reaches, named rather than counted.
 *
 * [RecordRef] is sealed and `PatchApplier.applyPutRecord` switches on it, so a variant with
 * no row here is a container this table has never written or removed — and the count above
 * cannot see it, because every one of those ops is a `PutRecord` and they all share a class.
 *
 * The list is written out rather than derived from the hierarchy on purpose. A row is the
 * only thing that proves a container round-trips, and a list derived from the hierarchy would
 * grow by itself whenever `RecordRef` did — which is the opposite of what this test is for.
 * [RecordRef.HostFunction] is the variant D31 added, and it is why the table needed more
 * than the count to change: it is the second list container, so it is the second
 * implementation of a position protocol.
 */
    @Test
    fun `the table writes every declaration container, including the two lists`() {
        val covered: Set<RecordRef> = CASES.mapNotNullTo(mutableSetOf<RecordRef>()) { case ->
            (case.op as? PatchOp.PutRecord)?.ref
        }

        assertEquals(
            setOf(
                RecordRef.Page(DETAIL),
                RecordRef.Component(CARD_COMPONENT),
                RecordRef.Theme(BASE_THEME),
                RecordRef.Resource(LOGO),
                RecordRef.DataModel(USER),
                RecordRef.EnumType(ROLE),
                RecordRef.State(USER_NAME.id, 1),
                RecordRef.HostFunction(SUBMIT, 0),
            ),
            covered,
            "the table writes only these containers",
        )
    }

    /**
 * Insert, then remove, then move, on one tree — undone in reverse.
 *
 * Every position here is a position in the document *as the op before it left it*, and that
 * is the only reason this works. `n_f` goes in at index 0, which pushes `n_a` from 0 to 1 —
 * and the removal says 1, and is only correct because the insert ran first. Removing `n_a`
 * then pushes `n_c` from 3 to 2, and the move says 2. Nothing recomputes anything, and
 * nothing could: every index was fixed when its op was planned, against a document state
 * that exists only as the result of the ops before it.
 *
 * The trace is asserted step by step because the end state alone cannot say *why* the
 * removal says 1 or the move says 2, and those two numbers are the whole subject.
 */
    @Test
    fun `the ops interact on one tree and the inverse undoes them in reverse order`() {
        val before = document()

        val insert = PatchOp.InsertNodes(ROOT, CHILDREN, 0, listOf(falconRow()), slotExisted = true)
        val remove = PatchOp.RemoveSubtree(
            ALPHA,
            RemovedSubtree(ROOT, CHILDREN, 1, listOf(alphaRow())),
            slotExisted = true,
        )
        val move = PatchOp.MoveNode(GAMMA, Placement(ROOT, CHILDREN, 2), Placement(ROOT, CHILDREN, 0))
        val patch = Patch(listOf(insert, remove, move))

        assertEquals(
            listOf(FALCON, ALPHA, BETA, GAMMA),
            PatchApplier.apply(Patch(listOf(insert)), before).nodes.require(ROOT).slots[CHILDREN],
            "the insert did not push n_a to the index the removal names",
        )
        assertEquals(
            listOf(FALCON, BETA, GAMMA),
            PatchApplier.apply(Patch(listOf(insert, remove)), before).nodes.require(ROOT).slots[CHILDREN],
            "the removal did not close the gap that moved n_c to index 2",
        )

        val after = PatchApplier.apply(patch, before)

        assertEquals(listOf(GAMMA, FALCON, BETA), after.nodes.require(ROOT).slots.getValue(CHILDREN))
        assertNull(after.nodes[ALPHA], "the removed node is still in the table")

        assertEquals(before, PatchApplier.apply(patch.inverse(), after), "the inverse did not restore it")
    }

    /**
 * Inverting each op is not enough — the list has to be reversed as well.
 *
 * The two lists below hold the same three ops and differ by nothing but their order. One is
 * what [Patch.inverse] returns and it restores the document. The other is what a plausible
 * implementation produces by inverting op by op and leaving the list alone, and the
 * applier refuses its very first op: the insertion's inverse says `n_f` was at index 0 of
 * `n_root`'s `children`, and index 0 now holds `n_c`, which the move put there.
 *
 * That refusal is the point of [PatchApplier]'s position checks. normalized
 * document is built so that a wrong-order result is *invisible* to every existence check in
 * the engine — every row is still present and every slot still names real nodes — so the
 * applier comparing the id it expects against the id it finds is the only place in the
 * engine that can catch a patch applied to the wrong moment.
 *
 * The in-place list is written out by hand rather than derived from `patch.inverse.ops`,
 * and that is deliberate. `inverse.ops` is *already* reversed, so reading both lists off
 * the same call is how an earlier draft of this file came to assert that the correct order
 * fails. The two lists here are the claim: they differ only by order, and only one of them
 * applies.
 */
    @Test
    fun `inverting each op without reversing the list is refused`() {
        val before = document()
        val patch = Patch(
            listOf(
                PatchOp.InsertNodes(ROOT, CHILDREN, 0, listOf(falconRow()), slotExisted = true),
                PatchOp.RemoveSubtree(ALPHA, RemovedSubtree(ROOT, CHILDREN, 1, listOf(alphaRow())), slotExisted = true),
                PatchOp.MoveNode(GAMMA, Placement(ROOT, CHILDREN, 2), Placement(ROOT, CHILDREN, 0)),
            ),
        )
        val after = PatchApplier.apply(patch, before)

        val reversed = patch.inverse().ops
        val inPlace = listOf(
            PatchOp.RemoveSubtree(FALCON, RemovedSubtree(ROOT, CHILDREN, 0, listOf(falconRow())), slotExisted = true),
            PatchOp.InsertNodes(ROOT, CHILDREN, 1, listOf(alphaRow()), slotExisted = true),
            PatchOp.MoveNode(GAMMA, Placement(ROOT, CHILDREN, 0), Placement(ROOT, CHILDREN, 2)),
        )

        assertEquals(reversed.toSet(), inPlace.toSet(), "the two lists hold different ops")
        assertEquals(listOf(GAMMA, FALCON, BETA), after.nodes.require(ROOT).slots.getValue(CHILDREN))

        assertEquals(before, PatchApplier.apply(Patch(reversed), after))

        assertFailsWith<IllegalArgumentException>(message = "order is part of the inverse, not a detail") {
            PatchApplier.apply(Patch(inPlace), after)
        }
    }

    /** The reversal itself, op by op, written out rather than derived from the patch. */
    @Test
    fun `the inverse of each op is its own negation and the list is reversed`() {
        val patch = Patch(
            listOf(
                PatchOp.InsertNodes(ROOT, CHILDREN, 0, listOf(falconRow()), slotExisted = true),
                PatchOp.RemoveSubtree(ALPHA, RemovedSubtree(ROOT, CHILDREN, 1, listOf(alphaRow())), slotExisted = true),
                PatchOp.MoveNode(GAMMA, Placement(ROOT, CHILDREN, 2), Placement(ROOT, CHILDREN, 0)),
            ),
        )

        assertEquals(
            listOf(

                PatchOp.MoveNode(GAMMA, Placement(ROOT, CHILDREN, 0), Placement(ROOT, CHILDREN, 2)),

                PatchOp.InsertNodes(ROOT, CHILDREN, 1, listOf(alphaRow()), slotExisted = true),

                PatchOp.RemoveSubtree(
                    FALCON,
                    RemovedSubtree(ROOT, CHILDREN, 0, listOf(falconRow())),
                    slotExisted = true,
                ),
            ),
            patch.inverse().ops,
        )

        assertEquals(patch, patch.inverse().inverse())
    }

    /**
 * The set is the ids the ops name, in op order, and nothing else.
 *
 * Three claims, and each of them can be wrong in a way that matters. The **order** is
 * asserted as a list as well as a set, because two equal patches must iterate in the same
 * order on every target — that is determinism reaching a collection whose equality
 * ignores order. The **absence of the parents** is asserted too: `n_root`'s slot changed
 * three times and `n_f` went into it, and the parent is still not in the set, because this
 * is the set of nodes an op names and an op names a parent only when it is writing to it.
 * And [PatchOp.PutRecord] contributes nothing, because it addresses a declaration and a
 * declaration is not a `NodeId`.
 */
    @Test
    fun `touched nodes are the ids the ops name, in op order`() {
        val patch = Patch(
            listOf(
                PatchOp.InsertNodes(ROOT, CHILDREN, 0, listOf(falconRow()), slotExisted = true),
                PatchOp.RemoveSubtree(ALPHA, RemovedSubtree(ROOT, CHILDREN, 1, listOf(alphaRow())), slotExisted = true),
                PatchOp.MoveNode(GAMMA, Placement(ROOT, CHILDREN, 2), Placement(ROOT, CHILDREN, 0)),
            ),
        )

        val touched = patch.touchedNodes

        assertEquals(setOf(FALCON, ALPHA, GAMMA), touched)
        assertEquals(listOf(FALCON, ALPHA, GAMMA), touched.toList(), "iteration is not deterministic")
        assertFalse(touched.contains(ROOT), "a parent whose slot changed is not a node an op names")
        assertFalse(touched.contains(BETA), "nor is one an op merely left alone")

        assertEquals(
            setOf(DELTA, ECHO),
            Patch(listOf(PatchOp.InsertNodes(ROOT, CHILDREN, 0, listOf(deltaRow(), echoRow()), slotExisted = true)))
                .touchedNodes,
        )

        assertTrue(Patch(emptyList()).touchedNodes.isEmpty(), "an empty patch touches nothing")
        assertTrue(
            Patch(listOf(PatchOp.PutRecord(RecordRef.Theme(BASE_THEME), null, null))).touchedNodes.isEmpty(),
            "a record op addresses a declaration, not a node",
        )

        assertTrue(
            Patch(listOf(PatchOp.SetTheme(BASE_THEME, DARK_THEME))).touchedNodes.isEmpty(),
            "the theme selection is a field of the document, not a node",
        )

        assertTrue(
            Patch(listOf(PatchOp.SetComponentVersion(TEXT_TYPE, old = 1, new = 2))).touchedNodes.isEmpty(),
            "a recorded contract version is a field of the document, not a node",
        )

        assertEquals(
            setOf(DELTA, ECHO),
            Patch(listOf(PatchOp.PutNodes(listOf(deltaRow(), echoRow())))).touchedNodes,
        )
        assertEquals(
            setOf(FALCON),
            Patch(
                listOf(
                    PatchOp.RemoveSubtree(FALCON, RemovedSubtree.unplaced(listOf(falconRow())), slotExisted = true),
                ),
            )
                .touchedNodes,
        )
    }

    /**
 * An insert is undone into the spelling the parent used, and which spelling that is belongs
 * to the op rather than to the applier.
 *
 * Both halves of D33 in one test, because the two halves are what make it work: the same
 * insertion into `n_c`'s `content` slot, planned against a document that spelled the key and
 * one that did not, and each undo has to return the document it was planned against.
 * `Node.slots` is a map with an empty-map default, every reader treats a missing key and an
 * empty list identically, and no pass reports a difference — so before this field the
 * two cases could not both hold, and an applier that pruned every emptied slot lost the
 * second one silently. A thousand generated documents found it at seed 7.
 *
 * **The third assertion is why the field is not a default.** The same op carrying the wrong
 * answer comes back as a document that is not the one it was planned against, and the whole
 * difference is one key of one row. Whoever plans the insertion is the only thing that met
 * the document, so that is where the answer is read.
 */
    @Test
    fun `an insert is undone into the spelling the parent used`() {
        val absent = document()
        val spelled = document(gamma = spelledEmptyContent())
        val row = listOf(falconRow())

        val intoAbsent = Patch(listOf(PatchOp.InsertNodes(GAMMA, CONTENT, 0, row, slotExisted = false)))
        val intoSpelled = Patch(listOf(PatchOp.InsertNodes(GAMMA, CONTENT, 0, row, slotExisted = true)))

        val undoneAbsent = PatchApplier.apply(intoAbsent.inverse(), PatchApplier.apply(intoAbsent, absent))
        val undoneSpelled = PatchApplier.apply(intoSpelled.inverse(), PatchApplier.apply(intoSpelled, spelled))

        assertEquals(absent, undoneAbsent, "undoing an insert into an absent slot kept the key it created")
        assertEquals(emptyMap(), undoneAbsent.nodes.require(GAMMA).slots, "an emptied slot key survived")
        assertEquals(spelled, undoneSpelled, "undoing an insert into a spelled-empty slot dropped the key")
        assertEquals(
            mapOf(CONTENT to emptyList<NodeId>()),
            undoneSpelled.nodes.require(GAMMA).slots,
            "the slot the document had spelled came back without it",
        )

        val mislabelled = PatchApplier.apply(intoSpelled.inverse(), PatchApplier.apply(intoSpelled, absent))

        assertEquals(
            spelled,
            mislabelled,
            "the right op against the other spelling restores that spelling instead, which is why " +
                "slotExisted is read from the document rather than defaulted",
        )
    }

    /**
 * A move's own limit, which the test above cannot reach because its subject is an insertion,
 * and which **D33 did not close**.
 *
 * `PatchApplier` canonicalises insertions and removals and deliberately does **not**
 * canonicalise a move — a move writes each slot key back rather than choosing between the
 * two spellings, because choosing on one half and writing on the other is not an
 * involution. That fixes a move into a slot the parent spells, which is what the two move
 * rows above are about, and it cannot fix a move into a slot the parent **never had**.
 *
 * The missing field is the same one, and the reason it is still missing is a shape rather
 * than an oversight: `InsertNodes` and `RemoveSubtree` each gained a `slotExisted` because
 * each is *one* operation with *one* slot, while a move has two and they are each other's
 * negation, so the field would have to be duplicated onto both halves of a record whose
 * whole property is that its two placements swap. row records the decision as it
 * stands; nothing here claims the alternative was not available.
 *
 * **This asserts the limit, and the last assertion is what keeps it honest.** A test that
 * documents a defect by passing is easy to leave behind after the defect is fixed, so if
 * this ever holds the round trip fails and the message says what to do about it.
 */
    @Test
    fun `a move into a slot the parent never had is the one spelling a move cannot restore`() {
        val absent = document()
        val patch = Patch(listOf(PatchOp.MoveNode(BETA, Placement(ROOT, CHILDREN, 1), Placement(GAMMA, CONTENT, 0))))
        val undone = PatchApplier.apply(patch.inverse(), PatchApplier.apply(patch, absent))

        assertEquals(
            listOf(ALPHA, BETA, GAMMA),
            undone.nodes.require(ROOT).slots[CHILDREN],
            "the node itself did not come back to where it was",
        )
        assertEquals(
            mapOf(CONTENT to emptyList<NodeId>()),
            undone.nodes.require(GAMMA).slots,
            "the destination slot came back spelled rather than absent, which is the documented " +
                "limit for a move into a slot the parent never had",
        )
        assertTrue(
            absent != undone,
            "a move into an absent slot is still the one case §26.2's fields cannot express: D33 " +
                "gave the field to the insertion and its removal, and a Placement did not get one. " +
                "If this now holds then the move has found its missing field, and this test and " +
                "the limit it names are both out of date.",
        )
    }

    /**
 * The guards, one at a time.
 *
 * These are not defensive programming. Each of them is a patch that was planned against a
 * document this one is not, and applying it "successfully" would leave a document whose
 * nodes are all still present and whose *order* is wrong — which normalization makes
 * invisible to every existence check in the engine. The order check is the interesting one:
 * nothing is missing, so only the applier can catch it.
 */
    @Test
    fun `an op that does not fit the document is refused`() {
        assertFailsWith<IllegalArgumentException> {
            appliedTo(PatchOp.InsertNodes(ROOT, CHILDREN, 9, listOf(falconRow()), slotExisted = true))
        }
        assertFailsWith<IllegalArgumentException> {
            appliedTo(PatchOp.InsertNodes(ROOT, CHILDREN, 0, emptyList(), slotExisted = true))
        }

        assertFailsWith<IllegalArgumentException> {
            appliedTo(
                PatchOp.RemoveSubtree(
                    BETA,
                    RemovedSubtree(ROOT, CHILDREN, 0, listOf(betaRow(emptyList()))),
                    slotExisted = true,
                ),
            )
        }

        assertFailsWith<IllegalArgumentException> {
            appliedTo(PatchOp.MoveNode(GAMMA, Placement(ROOT, CHILDREN, 0), Placement(ROOT, CHILDREN, 1)))
        }

        assertFailsWith<IllegalArgumentException> {
            appliedTo(PatchOp.PutRecord(RecordRef.Theme(DARK_THEME), null, Record.Theme(ThemeDecl(BASE_THEME, "Base"))))
        }

        assertFailsWith<IllegalArgumentException> {
            appliedTo(PatchOp.PutRecord(RecordRef.Page(DETAIL), null, Record.Theme(ThemeDecl(BASE_THEME, "Base"))))
        }

        assertFailsWith<IllegalArgumentException> {
            appliedTo(PatchOp.PutRecord(RecordRef.State(StateId("s_count"), 1), null, null))
        }

        val withFunctions = document(hostFunctions = listOf(SUBMIT_DECL))
        assertFailsWith<IllegalArgumentException>(message = "a removal one past the end") {
            appliedTo(PatchOp.PutRecord(RecordRef.HostFunction(SUBMIT, 1), null, null), base = withFunctions)
        }
        assertFailsWith<IllegalArgumentException>(message = "a removal at another declaration's position") {
            appliedTo(
                PatchOp.PutRecord(RecordRef.HostFunction("refresh", 0), null, null),
                base = withFunctions,
            )
        }
        assertFailsWith<IllegalArgumentException>(message = "a reference and a record that disagree") {
            appliedTo(
                PatchOp.PutRecord(
                    RecordRef.HostFunction(SUBMIT, 0),
                    null,
                    Record.HostFunction(HostFunctionDecl("refresh", emptyList(), TypeRef.Str)),
                ),
            )
        }
        assertFailsWith<IllegalArgumentException>(message = "a reference and a record of two kinds") {
            appliedTo(PatchOp.PutRecord(RecordRef.HostFunction(SUBMIT, 0), null, Record.State(COUNT)))
        }

        assertFailsWith<IllegalArgumentException>(message = "PutNodes replaces rather than refuses") {
            appliedTo(PatchOp.PutNodes(listOf(alphaRow())))
        }
        assertFailsWith<IllegalArgumentException>(message = "the same id twice in one op") {
            appliedTo(PatchOp.PutNodes(listOf(falconRow(), falconRow())))
        }

        assertFailsWith<IllegalArgumentException>(message = "an empty PutNodes has no inverse") {
            appliedTo(PatchOp.PutNodes(emptyList()))
        }

        assertFailsWith<IllegalStateException> {
            appliedTo(PatchOp.SetNodeName(NodeId("n_absent"), null, "x"))
        }
    }

    /**
 * A selection naming a theme the document does not declare is applied, not refused.
 *
 * **The absence of a check, asserted**, because an absent check is the one thing this file
 * cannot leave to a comment: every other op in the set is guarded by something, and a
 * well-meaning "fix" that made this one refuse would look like tightening rather than like a
 * change of meaning. It would break the ordinary case too — a document that adds a theme and
 * selects it in one patch — and it would make whether the patch applied depend on the order
 * the caller chose, which is the one property of a patch this file refuses to give up.
 *
 * makes the resolution a total function of the id and `themes` together, and
 * passes are where "this pairing is nonsense" is reported. An applier that reported it would
 * be a validator, and this object is not one.
 */
    @Test
    fun `a selection naming an undeclared theme is applied rather than refused`() {
        val before = document(themes = mapOf(BASE_THEME to BASE_THEME_DECL), theme = BASE_THEME)
        val op = PatchOp.SetTheme(BASE_THEME, ThemeId("t_absent"))
        val applied = PatchApplier.apply(Patch(listOf(op)), before)

        assertEquals(BASE_THEME, before.theme, "the fixture starts on the theme it declares")
        assertEquals(ThemeId("t_absent"), applied.theme, "the selection was not applied")

        assertEquals(
            PatchOp.SetTheme(ThemeId("t_absent"), BASE_THEME),
            Patch(listOf(op)).inverse().ops.single(),
            "the inverse did not swap the two selections",
        )
        assertEquals(before.theme, PatchApplier.apply(Patch(listOf(op)).inverse(), applied).theme)
    }

    /**
 * [op] applied to [base], for the refusal assertions above.
 *
 * The parameter is `base` rather than `document` because the default has to name the
 * top-level `document` fixture, and a parameter called `document` would shadow it — in its
 * own default expression, of all places, where a reader cannot see which one resolved.
 */
    private fun appliedTo(op: PatchOp, base: UiDocument = document()): UiDocument =
        PatchApplier.apply(Patch(listOf(op)), base)
}

/**
 * One row of the table: the document, the edit, and the document the edit produces.
 *
 * `after` is written out rather than computed, which is the whole discipline of the table. A
 * row whose `after` was `apply(op, before)` would assert that the applier agrees with itself.
 */
private class PatchCase(
    val name: String,
    val before: UiDocument,
    val op: PatchOp,
    val after: UiDocument,
)

/**
 * The document's node table as `id(type) slot:[children]` lines, one per row, ascending by id.
 *
 * `NodeTable.toString` is `NodeTable(size=5)` — the size and nothing else — so an assertion
 * about a whole [UiDocument] reports a difference inside the table as two documents that print
 * identically. That is not a small annoyance: it is how a broken row here survived two rounds
 * of review, because the message carried no evidence at all.
 *
 * Every row is printed, not only the ones reachable from a slot, because the failures worth
 * catching are the ones where a row came back when it should have gone, or did not come back
 * at all — and both of those are invisible in a reachable-only view.
 *
 * The order is the document's, not this function's: [dev.rotalex.lutter.model.doc.NodeTable.ids]
 * is ascending by id by contract, and slots are sorted by name for the same reason, so
 * two runs on two targets produce the same string and a diff of two failures is readable.
 */
private fun treeOf(document: UiDocument): String = buildString {
    for (id in document.nodes.ids()) {
        val node = document.nodes.require(id)
        val slots = node.slots.entries
            .sortedBy { it.key.value }
            .joinToString(" ") { (slot, children) ->
                "$slot:" + children.joinToString(",", "[", "]") { it.value }
            }
        append(id.value).append('(').append(node.type.value).append(')').append(' ').append(slots).append('\n')
    }
}

private val ROOT = NodeId("n_root")
private val ALPHA = NodeId("n_a")
private val BETA = NodeId("n_b")
private val GAMMA = NodeId("n_c")
private val LEAF = NodeId("n_leaf")
private val FALCON = NodeId("n_f")
private val DELTA = NodeId("n_d")
private val ECHO = NodeId("n_e")

private val CHILDREN = SlotName("children")
private val CONTENT = SlotName("content")

private val TEXT = PropertyKey("text")
private val ON_CLICK = EventKey("onClick")

private val PADDING = ModifierEntry(ModifierType("layout.padding"))
private val BACKGROUND = ModifierEntry(ModifierType("layout.background"))
private val CLICK = ActionSequence(listOf(ActionStep(ActionId("nav.back"))))
private val ALPHA_TEXT = PropertyValue.Const(Value.Str("Alpha"))

private val HOME = PageId("p_home")
private val DETAIL = PageId("p_detail")
private val BASE_THEME = ThemeId("t_base")
private val DARK_THEME = ThemeId("t_dark")

/** The component the twelfth op's rows move a version for. Named so the rows can say `component`. */
private val TEXT_TYPE: ComponentType = ComponentType("m3.Text")

private val COUNT = StateDecl(id = StateId("s_count"), name = "count", type = TypeRef.Str)
private val USER_NAME = StateDecl(id = StateId("s_name"), name = "userName", type = TypeRef.Str)

/** The same declaration, renamed. A rename is not an id change, which is the point. */
private val DISPLAY_NAME = StateDecl(id = StateId("s_name"), name = "displayName", type = TypeRef.Str)

private fun alphaRow(
    text: String? = "Alpha",
    name: String? = "Alpha",
    modifiers: List<ModifierEntry> = listOf(PADDING),
    events: Map<EventKey, ActionSequence> = mapOf(ON_CLICK to CLICK),
): Node = Node(
    id = ALPHA,
    type = ComponentType("m3.Text"),
    name = name,
    props = if (text == null) emptyMap() else mapOf(TEXT to PropertyValue.Const(Value.Str(text))),
    modifiers = modifiers,
    events = events,
)

private fun betaRow(content: List<NodeId>): Node = Node(
    id = BETA,
    type = ComponentType("m3.Text"),
    slots = mapOf(CONTENT to content),
)

private fun gammaRow(): Node = Node(id = GAMMA, type = ComponentType("m3.Text"))
private fun leafRow(): Node = Node(id = LEAF, type = ComponentType("m3.Text"))
private fun falconRow(): Node = Node(id = FALCON, type = ComponentType("m3.Text"))

/** A two-node subtree, so "whole subtree, root first" is exercised rather than asserted. */
private fun deltaRow(): Node = Node(
    id = DELTA,
    type = ComponentType("core.Column"),
    slots = mapOf(CHILDREN to listOf(ECHO)),
)

private fun echoRow(): Node = Node(id = ECHO, type = ComponentType("m3.Text"))

/**
 * `n_c` with a `content` slot that **exists and holds [children]** — empty by default.
 *
 * The point is the key, not the list. `gammaRow` above is a row with no slots at all, and
 * the difference between the two is the whole of what the two move rows are about: a document
 * may spell a slot it has never filled, and a move into it has to come back with that key
 * still spelled. gives `Node.slots` an empty-map default rather than a map of empty
 * lists, so both spellings are legal documents and only one of them round-trips through a move.
 */
private fun spelledEmptyContent(children: List<NodeId> = emptyList()): Node = Node(
    id = GAMMA,
    type = ComponentType("m3.Text"),
    slots = mapOf(CONTENT to children),
)

/**
 * `n_c` as a two-slot host whose slots differ in fullness: `children` holds two, `content` none.
 *
 * gives every node one parent, so the row that uses this also takes `n_a` and `n_b` out of
 * `n_root`'s own `children`. A host that claimed them as well would be a document with two
 * parents for one row, and a row here is not worth what that would cost.
 */
private fun twoSlotHost(): Node = Node(
    id = GAMMA,
    type = ComponentType("core.Box"),
    slots = mapOf(CHILDREN to listOf(ALPHA, BETA), CONTENT to emptyList()),
)

private fun homePage(): Page = Page(id = HOME, name = "HomeScreen", route = "/home", root = ROOT)
private fun detailPage(): Page = Page(id = DETAIL, name = "DetailScreen", route = "/detail", root = ROOT)

/**
 * The base document, and the only place the table's "before" and "after" states come from.
 *
 * Every defaulted parameter is a field one of the eleven ops writes, so a row of the table names
 * the one thing it changes and nothing else has to be repeated. A `null` node removes a row
 * from the table rather than blanking a field, because `RemoveSubtree` is about rows and a row
 * that is present but unreferenced would not be testing the same thing.
 *
 * **The parameter order is load bearing.** `beta`'s default reads `betaContent`, which Kotlin
 * only permits for a parameter declared *earlier* — so `betaContent` comes first here and the
 * two cannot be swapped. They were, and `beta`'s default was a literal instead, which left
 * `betaContent` a parameter that was declared, was passed by a row, and was read by nothing:
 * the "move between two parents" row silently expressed an expectation the fixture then threw
 * away. A fixture parameter that no row can affect is worse than no parameter, because the row
 * reads as though it said something.
 *
 * The declaration containers were added for the same reason in the same order: D31 grew the
 * hierarchy by a container and a selection, and a table that cannot name them would keep
 * reporting eleven ops covered while three of the arms below were never executed.
 */
private fun document(
    alpha: Node? = alphaRow(),
    betaContent: List<NodeId> = listOf(LEAF),
    beta: Node? = betaRow(betaContent),
    gamma: Node? = gammaRow(),
    leaf: Node? = leafRow(),
    rootChildren: List<NodeId> = listOf(ALPHA, BETA, GAMMA),
    extra: List<Node> = emptyList(),
    pages: Map<PageId, Page> = mapOf(HOME to homePage()),
    components: Map<ComponentDeclId, ComponentDecl> = emptyMap(),
    themes: Map<ThemeId, ThemeDecl> = emptyMap(),
    theme: ThemeId? = null,
    resources: Map<ResourceId, ResourceDecl> = emptyMap(),
    dataModels: Map<DataModelId, DataModelDecl> = emptyMap(),
    enums: Map<TypeId, EnumTypeDecl> = emptyMap(),
    appState: List<StateDecl> = listOf(COUNT, USER_NAME),
    hostFunctions: List<HostFunctionDecl> = emptyList(),
    componentVersions: Map<ComponentType, Int> = emptyMap(),
): UiDocument {
    var table = NodeTable.EMPTY.with(
        Node(id = ROOT, type = ComponentType("core.Column"), slots = mapOf(CHILDREN to rootChildren)),
    )
    for (node in listOfNotNull(alpha, beta, gamma, leaf) + extra) {
        table = table.with(node)
    }

    return UiDocument(
        meta = DocumentMeta("Demo", componentVersions = componentVersions),
        app = AppSpec("com.example.demo", HOME),
        pages = pages,
        components = components,
        nodes = table,
        appState = appState,
        dataModels = dataModels,
        enums = enums,
        hostFunctions = hostFunctions,
        themes = themes,
        theme = theme,
        resources = resources,
    )
}

private val BASE_THEME_DECL = ThemeDecl(BASE_THEME, "Base")

/** A second theme, so "select one of two" is a choice and single-theme rule is not. */
private val DARK_THEME_DECL = ThemeDecl(DARK_THEME, "Dark")

private val CARD_COMPONENT = ComponentDeclId("c_card")

/** A component whose body starts at [ROOT], which the table already holds. */
private val CARD_COMPONENT_DECL = ComponentDecl(
    id = CARD_COMPONENT,
    name = "Card",
    params = emptyList(),
    slots = emptyList(),
    root = ROOT,
)

private val LOGO = ResourceId("r_logo")
private val LOGO_DECL = ResourceDecl(id = LOGO, name = "Logo", kind = ResourceKind.Image, variants = emptyList())

private val USER = DataModelId("d_user")
private val USER_DECL = DataModelDecl(id = USER, name = "User")

private val ROLE = TypeId("t_role")
private val ROLE_DECL = EnumTypeDecl(id = ROLE, name = "Role", entries = listOf(EnumEntryDecl("Admin")))

/** unit, as a table row would declare it: a name, no parameters, and a return. */
private val SUBMIT = "submit"
private val SUBMIT_DECL = HostFunctionDecl(name = SUBMIT, params = emptyList(), returns = TypeRef.Str)

private val CASES: List<PatchCase> = listOf(
    PatchCase(
        name = "insert a leaf at the front",
        before = document(),
        op = PatchOp.InsertNodes(ROOT, CHILDREN, 0, listOf(falconRow()), slotExisted = true),
        after = document(rootChildren = listOf(FALCON, ALPHA, BETA, GAMMA), extra = listOf(falconRow())),
    ),
    PatchCase(

        name = "put rows in the table with no parent",
        before = document(),
        op = PatchOp.PutNodes(listOf(falconRow())),
        after = document(extra = listOf(falconRow())),
    ),
    PatchCase(
        name = "insert a whole subtree, root first",
        before = document(),
        op = PatchOp.InsertNodes(ROOT, CHILDREN, 1, listOf(deltaRow(), echoRow()), slotExisted = true),
        after = document(
            rootChildren = listOf(ALPHA, DELTA, BETA, GAMMA),
            extra = listOf(deltaRow(), echoRow()),
        ),
    ),
    PatchCase(

        name = "insert into a slot that does not exist yet",
        before = document(),
        op = PatchOp.InsertNodes(GAMMA, CONTENT, 0, listOf(falconRow()), slotExisted = false),
        after = document(gamma = spelledEmptyContent(listOf(FALCON)), extra = listOf(falconRow())),
    ),
    PatchCase(

        name = "insert into a slot the parent already spelled empty",
        before = document(gamma = spelledEmptyContent()),
        op = PatchOp.InsertNodes(GAMMA, CONTENT, 0, listOf(falconRow()), slotExisted = true),
        after = document(
            gamma = spelledEmptyContent(listOf(FALCON)),
            extra = listOf(falconRow()),
        ),
    ),
    PatchCase(
        name = "remove a subtree and the position it held",
        before = document(),
        op = PatchOp.RemoveSubtree(
            BETA,
            RemovedSubtree(ROOT, CHILDREN, 1, listOf(betaRow(listOf(LEAF)), leafRow())),
            slotExisted = true,
        ),
        after = document(beta = null, leaf = null, rootChildren = listOf(ALPHA, GAMMA)),
    ),
    PatchCase(
        name = "remove rows that were in no slot",
        before = document(extra = listOf(falconRow())),
        op = PatchOp.RemoveSubtree(FALCON, RemovedSubtree.unplaced(listOf(falconRow())), slotExisted = true),
        after = document(),
    ),
    PatchCase(
        name = "move within one slot",
        before = document(),
        op = PatchOp.MoveNode(GAMMA, Placement(ROOT, CHILDREN, 2), Placement(ROOT, CHILDREN, 0)),
        after = document(rootChildren = listOf(GAMMA, ALPHA, BETA)),
    ),
    PatchCase(
        name = "move between two parents",
        before = document(),
        op = PatchOp.MoveNode(ALPHA, Placement(ROOT, CHILDREN, 0), Placement(BETA, CONTENT, 1)),
        after = document(rootChildren = listOf(BETA, GAMMA), betaContent = listOf(LEAF, ALPHA)),
    ),
    PatchCase(

        name = "move into a slot the parent has and holds nothing in",
        before = document(gamma = spelledEmptyContent()),
        op = PatchOp.MoveNode(BETA, Placement(ROOT, CHILDREN, 1), Placement(GAMMA, CONTENT, 0)),
        after = document(
            rootChildren = listOf(ALPHA, GAMMA),
            gamma = spelledEmptyContent(listOf(BETA)),
        ),
    ),
    PatchCase(

        name = "move between two slots of one parent, into the empty one",
        before = document(rootChildren = listOf(GAMMA), gamma = twoSlotHost()),
        op = PatchOp.MoveNode(ALPHA, Placement(GAMMA, CHILDREN, 0), Placement(GAMMA, CONTENT, 0)),
        after = document(
            rootChildren = listOf(GAMMA),
            gamma = Node(
                id = GAMMA,
                type = ComponentType("core.Box"),
                slots = mapOf(CHILDREN to listOf(BETA), CONTENT to listOf(ALPHA)),
            ),
        ),
    ),
    PatchCase(
        name = "set a property",
        before = document(),
        op = PatchOp.SetProp(ALPHA, TEXT, ALPHA_TEXT, PropertyValue.Const(Value.Str("Zeta"))),
        after = document(alpha = alphaRow(text = "Zeta")),
    ),
    PatchCase(
        name = "clear a property",
        before = document(),
        op = PatchOp.SetProp(ALPHA, TEXT, ALPHA_TEXT, null),
        after = document(alpha = alphaRow(text = null)),
    ),
    PatchCase(
        name = "replace a modifier chain, order and all",
        before = document(),
        op = PatchOp.SetModifiers(ALPHA, listOf(PADDING), listOf(PADDING, BACKGROUND)),
        after = document(alpha = alphaRow(modifiers = listOf(PADDING, BACKGROUND))),
    ),
    PatchCase(
        name = "clear a handler",
        before = document(),
        op = PatchOp.SetHandler(ALPHA, ON_CLICK, CLICK, null),
        after = document(alpha = alphaRow(events = emptyMap())),
    ),
    PatchCase(
        name = "rename a node",
        before = document(),
        op = PatchOp.SetNodeName(ALPHA, "Alpha", "Renamed"),
        after = document(alpha = alphaRow(name = "Renamed")),
    ),
    PatchCase(
        name = "declare a theme",
        before = document(),
        op = PatchOp.PutRecord(RecordRef.Theme(BASE_THEME), null, Record.Theme(BASE_THEME_DECL)),
        after = document(themes = mapOf(BASE_THEME to BASE_THEME_DECL)),
    ),
    PatchCase(
        name = "remove a theme",
        before = document(themes = mapOf(BASE_THEME to BASE_THEME_DECL)),
        op = PatchOp.PutRecord(RecordRef.Theme(BASE_THEME), Record.Theme(BASE_THEME_DECL), null),
        after = document(),
    ),
    PatchCase(
        name = "rename a state declaration in place",
        before = document(),
        op = PatchOp.PutRecord(
            RecordRef.State(USER_NAME.id, 1),
            Record.State(USER_NAME),
            Record.State(DISPLAY_NAME),
        ),
        after = document(appState = listOf(COUNT, DISPLAY_NAME)),
    ),
    PatchCase(
        name = "add a page",
        before = document(),
        op = PatchOp.PutRecord(RecordRef.Page(DETAIL), null, Record.Page(detailPage())),
        after = document(pages = mapOf(HOME to homePage(), DETAIL to detailPage())),
    ),
    PatchCase(
        name = "declare a document component",
        before = document(),
        op = PatchOp.PutRecord(
            RecordRef.Component(CARD_COMPONENT),
            null,
            Record.Component(CARD_COMPONENT_DECL),
        ),
        after = document(components = mapOf(CARD_COMPONENT to CARD_COMPONENT_DECL)),
    ),
    PatchCase(
        name = "declare a resource",
        before = document(),
        op = PatchOp.PutRecord(RecordRef.Resource(LOGO), null, Record.Resource(LOGO_DECL)),
        after = document(resources = mapOf(LOGO to LOGO_DECL)),
    ),
    PatchCase(
        name = "declare a data model",
        before = document(),
        op = PatchOp.PutRecord(RecordRef.DataModel(USER), null, Record.DataModel(USER_DECL)),
        after = document(dataModels = mapOf(USER to USER_DECL)),
    ),
    PatchCase(
        name = "declare an enum type",
        before = document(),
        op = PatchOp.PutRecord(RecordRef.EnumType(ROLE), null, Record.EnumType(ROLE_DECL)),
        after = document(enums = mapOf(ROLE to ROLE_DECL)),
    ),
    PatchCase(

        name = "declare a host function at the front of the list",
        before = document(),
        op = PatchOp.PutRecord(RecordRef.HostFunction(SUBMIT, 0), null, Record.HostFunction(SUBMIT_DECL)),
        after = document(hostFunctions = listOf(SUBMIT_DECL)),
    ),

    PatchCase(

        name = "select one of the document's themes",
        before = document(themes = mapOf(BASE_THEME to BASE_THEME_DECL, DARK_THEME to DARK_THEME_DECL)),
        op = PatchOp.SetTheme(null, DARK_THEME),
        after = document(
            themes = mapOf(BASE_THEME to BASE_THEME_DECL, DARK_THEME to DARK_THEME_DECL),
            theme = DARK_THEME,
        ),
    ),
    PatchCase(
        name = "stop selecting a theme",
        before = document(themes = mapOf(BASE_THEME to BASE_THEME_DECL), theme = BASE_THEME),
        op = PatchOp.SetTheme(BASE_THEME, null),
        after = document(themes = mapOf(BASE_THEME to BASE_THEME_DECL)),
    ),

    PatchCase(

        name = "record a component's contract version as advanced",
        before = document(componentVersions = mapOf(TEXT_TYPE to 1)),
        op = PatchOp.SetComponentVersion(TEXT_TYPE, old = 1, new = 2),
        after = document(componentVersions = mapOf(TEXT_TYPE to 2)),
    ),
    PatchCase(

        name = "stop recording a component's contract version",
        before = document(componentVersions = mapOf(TEXT_TYPE to 2)),
        op = PatchOp.SetComponentVersion(TEXT_TYPE, old = 2, new = null),
        after = document(),
    ),
)