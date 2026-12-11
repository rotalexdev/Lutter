package dev.rotalex.lutter.editing.command.planners

import dev.rotalex.lutter.editing.command.Command
import dev.rotalex.lutter.editing.command.CommandResult
import dev.rotalex.lutter.editing.command.EditCodes
import dev.rotalex.lutter.editing.patch.PatchOp
import dev.rotalex.lutter.editing.patch.Record
import dev.rotalex.lutter.editing.patch.RecordRef
import dev.rotalex.lutter.model.doc.HostFunctionDecl
import dev.rotalex.lutter.model.doc.UiDocument

/** Writes one host-function declaration, replacing the entry of the same name where it stands. */
internal fun planPutHostFunction(
    command: Command.PutHostFunction,
    document: UiDocument,
): CommandResult {
    val reasons = Rejections()
    val decl: HostFunctionDecl = command.function
    if (!KOTLIN_IDENTIFIER.matches(decl.name)) {
        reasons.add(
            EditCodes.FunctionName,
            null,
            "'${decl.name}' is not a Kotlin identifier, and a function's name is emitted as one",
            mapOf("function" to decl.name),
        )
        return reasons.result(emptyList())
    }

    val index: Int = document.hostFunctions.indexOfFirst { it.name == decl.name }
    val old: HostFunctionDecl? = document.hostFunctions.getOrNull(index)
    val ref = RecordRef.HostFunction(decl.name, if (index < 0) document.hostFunctions.size else index)

    return reasons.result(
        listOf(
            PatchOp.PutRecord(
                ref,
                old?.let { Record.HostFunction(it) },
                Record.HostFunction(decl),
            ),
        ),
    )
}

/** Removes one host-function declaration by name. */
internal fun planRemoveHostFunction(
    command: Command.RemoveHostFunction,
    document: UiDocument,
): CommandResult {
    val reasons = Rejections()
    val index: Int = document.hostFunctions.indexOfFirst { it.name == command.name }
    if (index < 0) {
        reasons.add(
            EditCodes.UnknownFunction,
            null,
            "the document declares no host function '${command.name}'",
            mapOf("function" to command.name),
        )
        return reasons.result(emptyList())
    }

    return reasons.result(
        listOf(
            PatchOp.PutRecord(
                RecordRef.HostFunction(command.name, index),
                Record.HostFunction(document.hostFunctions[index]),
                null,
            ),
        ),
    )
}
