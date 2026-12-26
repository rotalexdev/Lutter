package dev.rotalex.lutter.editor

import androidx.compose.ui.input.key.Key

/**
 * A key plus the modifiers it requires, as a value (D41).
 *
 * Modifiers are **required exactly**, not "at least": a shortcut declared without shift does not
 * fire while shift is held, because otherwise the fine and the coarse nudge would both answer the
 * same press and the registry's "a shortcut is bound once" test would be a lie. That is also why
 * [matches] takes the five facts instead of a `KeyEvent`: a `KeyEvent` cannot be constructed in
 * shared test code, and the binding table is exactly the part that has to be provable headlessly.
 *
 * A shortcut is data, so the palette can print it, the keymap can look it up and a test can
 * enumerate it. The platform's command key is [meta] and its control key is [ctrl]; a command that
 * means "the usual modifier" declares both as two shortcuts rather than one flag, which keeps the
 * match exact on every host.
 */
internal data class Shortcut(
    val key: Key,
    val shift: Boolean = false,
    val alt: Boolean = false,
    val ctrl: Boolean = false,
    val meta: Boolean = false,
) {
    /** Whether this shortcut is exactly the press described by the five facts. */
    fun matches(
        key: Key,
        shift: Boolean,
        alt: Boolean,
        ctrl: Boolean,
        meta: Boolean,
    ): Boolean =
        this.key == key &&
            this.shift == shift &&
            this.alt == alt &&
            this.ctrl == ctrl &&
            this.meta == meta

    /** How the palette and the menu print it: `Ctrl+Shift+Z`, `Alt+→`, `Tab`. */
    val label: String
        get() =
            buildString {
                if (ctrl) append("Ctrl+")
                if (meta) append("Cmd+")
                if (alt) append("Alt+")
                if (shift) append("Shift+")
                append(nameOf(key))
            }

    private companion object {
        /** The keys the editor binds, spelled the way a person reads them. */
        fun nameOf(key: Key): String =
            when (key) {
                Key.DirectionLeft -> "←"
                Key.DirectionRight -> "→"
                Key.DirectionUp -> "↑"
                Key.DirectionDown -> "↓"
                Key.Escape -> "Esc"
                Key.Enter -> "Enter"
                Key.Tab -> "Tab"
                Key.Delete -> "Del"
                Key.Backspace -> "Backspace"
                Key.Z -> "Z"
                Key.D -> "D"
                Key.K -> "K"
                Key.C -> "C"
                Key.E -> "E"
                Key.F -> "F"
                Key.F2 -> "F2"
                Key.U -> "U"
                Key.V -> "V"
                Key.W -> "W"
                Key.X -> "X"
                else -> key.keyCode.toString()
            }
    }
}
