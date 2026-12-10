@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

// The opt-in above is for exactly one thing: `@JsonClassDiscriminator`, still experimental,
// which pins the wire key to `type` rather than leaving it to the library default. File scope,
// because the annotation must precede the package declaration to compile at all.

package dev.rotalex.lutter.schema.component

import dev.rotalex.lutter.model.ids.EventKey
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.SlotName
import kotlin.jvm.JvmInline
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

/**
 * How a component becomes Kotlin: a direct call, an escape hatch, or engine-owned.
 *
 * PLAN §7.2 record for record. Serializable, unlike the spec records: bindings travel with
 * synthesized specs and fixtures, so their tags are contract. Every variant spells its own.
 */
@Serializable
@JsonClassDiscriminator("type")
public sealed interface CodegenBinding {
    /**
     * A call into `function`, wiring properties, events and slots to its parameters.
     */
    @Serializable
    @SerialName("composeCall")
    public data class ComposeCall(
        /** The composable this component lowers to. */
        public val function: KotlinSymbol,
        /** The callee's modifier parameter name; null when it has none (`Dialog`). */
        public val modifierParam: String? = "modifier",
        /** Property-to-parameter wiring, in emission order. */
        public val params: List<ParamBinding> = emptyList(),
        /** Event handler wiring. */
        public val events: List<EventBinding> = emptyList(),
        /** Slot-to-lambda wiring. */
        public val slots: List<SlotBinding> = emptyList(),
        /**
         * The truthy property the whole call renders behind: a declarative window (`m3.Dialog`,
         * `m3.BottomSheet`) shows while its `visible` read holds. The slot position wraps the
         * call in an `if`; a page root renders always — a document never makes one the page.
         */
        public val guard: PropertyKey? = null,
        /**
         * The opt-in marker the generated function must carry: a callee marked
         * `@RequiresOptIn` refuses under warnings-as-errors, and the function that composes it
         * is where the opt-in is spelled. The marker itself is the annotation — applying a
         * `@RequiresOptIn` annotation is the opt-in — so a bare symbol is all the file needs.
         */
        public val requiresOptIn: KotlinSymbol? = null,
        /**
         * The callee's modifier parameter takes no default (Compose's `Spacer`), so an empty
         * chain still spells one.
         */
        public val modifierRequired: Boolean = false,
    ) : CodegenBinding

    /** Plugin-owned emission, looked up in `CodegenExtensions` by [emitterId]. */
    @Serializable
    @SerialName("custom")
    public data class Custom(public val emitterId: EmitterId) : CodegenBinding

    /** Handled by the generator itself (`SlotOutlet`, document instances). No payload. */
    @Serializable
    @SerialName("intrinsic")
    public data object Intrinsic : CodegenBinding
}

/**
 * One parameter of the call: which properties feed it, how the value emits, and whether a
 * lone property shortens to a positional argument (`Text("Continue")`).
 */
@Serializable
public data class ParamBinding(
    /** The callee parameter's name. */
    public val param: String,
    /** Properties that can feed it, in preference order. */
    public val from: List<PropertyKey>,
    /** How the value is spelled at the call site. */
    public val emit: ValueEmit = ValueEmit.Direct,
    /** Whether a lone property shortens to a positional argument. */
    public val positional: Positional = Positional.Never,
    /** Whether a parameter left at its default is omitted instead of spelled. */
    public val omitWhenDefault: Boolean = true,
)

/**
 * How a parameter's value emits. Direct delegates to the value kind; cases pick a template
 * by which properties are present (§7.2's arrangement-vs-spacing shape, D7); icon resolves
 * the (set, name) pair through the schema's icon registry (§10:796), because `Icons.Filled.Home`
 * is a case transformation no text pattern can spell; literal writes a constant, for a required
 * argument the spec has no property for (`Icon`'s `contentDescription` has no default).
 */
@Serializable
@JsonClassDiscriminator("type")
public sealed interface ValueEmit {
    @Serializable
    @SerialName("direct")
    public data object Direct : ValueEmit

    @Serializable
    @SerialName("cases")
    /** Emit the first case whose [EmitCase.whenPresent] holds. */
    public data class Cases(public val cases: List<EmitCase>) : ValueEmit

    /** The set names the icon set, the name key the icon inside it (§20:1599). */
    @Serializable
    @SerialName("icon")
    public data class Icon(
        /** The property holding the icon set name. */
        public val setKey: PropertyKey,
        /** The property holding the glyph name within the set. */
        public val nameKey: PropertyKey,
    ) : ValueEmit

    /** A constant, spelled as Kotlin source text. Kept even with no property behind it. */
    @Serializable
    @SerialName("literal")
    /** A constant written as Kotlin source text, kept even with no property behind it. */
    public data class Literal(public val text: String) : ValueEmit

    /**
     * A resource reference, spelled as a compose-resources `Res` lookup (§20:1598).
     *
     * The property's value is a `Value.Ref(kind=resource, id)`; the generator resolves the
     * id through the document's declarations and emits the vocabulary the kind names —
     * `painterResource(Res.drawable.<name>)` for an image, `stringResource(Res.string.<name>)`
     * for a string. A font resource spells `FontFamily(Font(Res.font.<name>))`. File resources
     * have no prop-position spelling: they are runtime-loaded data.
     */
    @Serializable
    @SerialName("resource")
    public data object Resource : ValueEmit
}

/**
 * One emission case: when [whenPresent] holds, fill [pattern]'s `{key}` placeholders.
 */
@Serializable
public data class EmitCase(
    /** The properties that must be present for this case to match. */
    public val whenPresent: Set<PropertyKey>,
    /** The emission pattern; `{key}` placeholders take rendered literals. */
    public val pattern: String,
    /** Symbols the filled pattern needs imported. */
    public val imports: List<KotlinSymbol> = emptyList(),
)

/** Where a slot's content goes: trailing lambda, or a named parameter, with an optional receiver. */
@Serializable
public data class SlotBinding(
    /** Which slot's content this wiring emits. */
    public val slot: SlotName,
    /** Where the content lambda goes. */
    public val target: LambdaTarget,
    /** Optional receiver type the lambda is emitted with. */
    public val receiver: KotlinSymbol? = null,
)

/** Which parameter an event handler becomes, and the lambda's own parameter names. */
@Serializable
public data class EventBinding(
    /** Which event this wiring serves. */
    public val event: EventKey,
    /** The callee parameter the handler becomes. */
    public val param: String,
    /** The handler lambda's own parameter names, in order. */
    public val lambdaParams: List<String> = emptyList(),
)

/** Trailing lambda syntax, or an explicitly named content parameter. */
@Serializable
@JsonClassDiscriminator("type")
public sealed interface LambdaTarget {
    @Serializable
    @SerialName("trailing")
    public data object Trailing : LambdaTarget

    @Serializable
    @SerialName("namedParam")
    /** The content goes to the named parameter. */
    public data class NamedParam(public val name: String) : LambdaTarget
}

/** Shortens to positional only when it is the sole property set. */
@Serializable
public enum class Positional {
    @SerialName("never")
    Never,

    @SerialName("whenSole")
    WhenSole,
}

/** A Kotlin reference: its package and its name. Two strings, because that is the whole fact. */
@Serializable
public data class KotlinSymbol(
    /** The symbol's package. */
    public val packageName: String,
    /** The symbol's simple name within it. */
    public val name: String,
)

/**
 * Names a plugin-owned emitter. Declared here, not in `:engine:model`: §33.2 gives this file
 * the binding records, and no document carries an emitter id, so the model has no claim on it.
 */
@JvmInline
@Serializable
public value class EmitterId(public val value: String) {
    init {
        require(value.isNotBlank()) { "Invalid EmitterId: '$value'" }
    }

    override fun toString(): String = value
}
