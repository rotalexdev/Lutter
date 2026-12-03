package dev.rotalex.lutter.editing.command.planners

import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.command.EditCodes
import dev.rotalex.lutter.editing.patch.PatchOp
import dev.rotalex.lutter.editing.patch.Record
import dev.rotalex.lutter.editing.patch.RecordRef
import dev.rotalex.lutter.model.doc.Page
import dev.rotalex.lutter.model.doc.StateDecl
import dev.rotalex.lutter.model.doc.UiDocument
import dev.rotalex.lutter.model.ids.ComponentType
import dev.rotalex.lutter.model.ids.IdGenerator
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.registry.Registry

/**
 * [Command.PutState].
 *
 * ### One op, because the declaration lives inside the page
 *
 * §12.1 puts page state in a list the `Page` record owns, so there is nothing a
 * `RecordRef.State` could name — that reference addresses `appState` and its KDoc says why it
 * cannot be widened. The edit is therefore a `PutRecord` of the page with both versions of it,
 * and undo is a field copy rather than a second computation, exactly like every other record
 * edit.
 *
 * ### Three refusals, each for a fact no analysis can repair
 *
 * **The page is missing** (`edit.unknown_page`): the declaration would have to be dropped, and
 * a command reported as applied that wrote nothing is the failure mode §26.1's whole design
 * avoids.
 *
 * **The name is not an identifier, or a sibling already has it** (`edit.state_name`): §12.1
 * emits `name` unchanged as the generated property's identifier, so neither can be generated.
 * The sibling check ignores the declaration being replaced, because that one's name is being
 * edited rather than duplicated — a rule that compared every name would make renaming a
 * declaration to its own name a refusal.
 *
 * **The id is an app state's** (`edit.duplicate_id`): the analysis pass resolves app state
 * first and page state second into one map, so the page declaration would *shadow* the app one
 * rather than collide with it, and every reference to the app state would silently resolve to
 * a different value. A shadow is worse than a clash because nothing reports it.
 *
 * ### What is deliberately not checked
 *
 * Whether `initial` matches `type`, and whether `derived` parses: those are pass 6's and pass
 * 5's questions about a *document*, and a planner that answered them would be a second copy of
 * a rule the engine already states. A declaration with both `initial` and `derived` is the
 * model's own invariant, enforced where the type is built.
 */
internal fun planPutState(
    command: Command.PutState,
    document: UiDocument,
    components: Registry<ComponentType, ComponentSpec>,
    ids: IdGenerator,
): CommandResult {
    val reasons = Rejections()
    val page: Page? = document.pages[command.page]
    if (page == null) {
        reasons.add(
            EditCodes.UnknownPage,
            null,
            "no page '${command.page}' to declare state '${command.state.name}' on",
            mapOf("page" to command.page.value),
        )
        return reasons.result(emptyList())
    }

    val decl: StateDecl = command.state
    if (!KOTLIN_IDENTIFIER.matches(decl.name)) {
        reasons.add(
            EditCodes.StateName,
            null,
            "'${decl.name}' is not a Kotlin identifier, and a state's name is emitted as one",
            mapOf("page" to page.id.value, "state" to decl.name),
        )
        return reasons.result(emptyList())
    }

    val sibling: StateDecl? = page.state.firstOrNull { it.name == decl.name && it.id != decl.id }
    if (sibling != null) {
        reasons.add(
            EditCodes.StateName,
            null,
            "the page already declares '${decl.name}' as '${sibling.id}'",
            mapOf("page" to page.id.value, "state" to decl.name, "taken" to sibling.id.value),
        )
        return reasons.result(emptyList())
    }

    val shadowed: StateDecl? = document.appState.firstOrNull { it.id == decl.id }
    if (shadowed != null) {
        reasons.add(
            EditCodes.DuplicateId,
            null,
            "'${decl.id}' is an app state, and a page declaration with the same id would shadow it",
            mapOf("state" to decl.id.value, "app" to shadowed.name),
        )
        return reasons.result(emptyList())
    }

    val replaced: Boolean = page.state.any { it.id == decl.id }
    val states: List<StateDecl> = if (replaced) {
        page.state.map { if (it.id == decl.id) decl else it }
    } else {
        page.state + decl
    }

    return reasons.result(
        listOf(
            PatchOp.PutRecord(
                RecordRef.Page(page.id),
                Record.Page(page),
                Record.Page(page.copy(state = states)),
            ),
        ),
    )
}

/**
 * [Command.RemoveState].
 *
 * Two refusals and one op. The page has to exist and the declaration has to be in *its* list —
 * removing an app state through a page command is not this command, and `edit.state_unknown`
 * says so rather than quietly editing a different container.
 */
internal fun planRemoveState(
    command: Command.RemoveState,
    document: UiDocument,
    components: Registry<ComponentType, ComponentSpec>,
    ids: IdGenerator,
): CommandResult {
    val reasons = Rejections()
    val page: Page? = document.pages[command.page]
    if (page == null) {
        reasons.add(
            EditCodes.UnknownPage,
            null,
            "no page '${command.page}' to remove state '${command.id}' from",
            mapOf("page" to command.page.value),
        )
        return reasons.result(emptyList())
    }

    if (page.state.none { it.id == command.id }) {
        reasons.add(
            EditCodes.UnknownState,
            null,
            "the page '${page.id}' declares no state '${command.id}'",
            mapOf("page" to page.id.value, "state" to command.id.value),
        )
        return reasons.result(emptyList())
    }

    return reasons.result(
        listOf(
            PatchOp.PutRecord(
                RecordRef.Page(page.id),
                Record.Page(page),
                Record.Page(page.copy(state = page.state.filterNot { it.id == command.id })),
            ),
        ),
    )
}
