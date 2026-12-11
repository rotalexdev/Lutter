package dev.rotalex.lutter.codegen

import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.schema.SchemaView
import dev.rotalex.lutter.schema.action.ActionEmit
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.CodegenBinding
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.component.SpecOrigin
import dev.rotalex.lutter.schema.component.ValueEmit
import dev.rotalex.lutter.schema.modifier.ModifierSpec

/**
 * The fail-fast for generation: every spec emits, or construction refuses.
 *
 * Each refusal mirrors a generator diagnostic lifted to build time, so a gap
 * fails when the generator is created rather than when a document arrives.
 */
public object CodegenCoverage {
    /** Every component in [schema] must emit through [extensions]; otherwise throws. */
    public fun check(
        schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>,
        extensions: CodegenExtensions = CodegenExtensions.None,
    ): Unit {
        val missing = schema.components.all().mapNotNull { spec -> problem(spec, extensions) } +
            actionProblems(schema)
        if (missing.isNotEmpty()) {
            throw IllegalStateException(
                "Codegen has no binding for " + missing.joinToString { "'${it.first}': ${it.second}" },
            )
        }
    }

    /**
 * An action that claims engine-owned emission must find an emitter for its id.
 *
 * The same lift to build time the component rules make, over the one gap they cannot: the
 * generator throws for an intrinsic action nothing emits, so a schema carrying one would fail
 * on its first document instead of on its construction.
 */
    private fun actionProblems(schema: SchemaView<ComponentSpec, ModifierSpec, *, *, *>): List<Pair<String, String>> {
        val missing = mutableListOf<Pair<String, String>>()
        for (registered in schema.actions.all()) {

            val spec = registered as? ActionSpec ?: continue
            if (spec.emit !is ActionEmit.Intrinsic) continue
            if (IntrinsicActions.kindOf(spec.id) != null) continue
            missing += spec.id.value to "emits nothing yet"
        }
        return missing
    }

    private fun problem(
        spec: ComponentSpec,
        extensions: CodegenExtensions,
    ): Pair<String, String>? {
        val binding = spec.codegen
        if (binding is CodegenBinding.ComposeCall) {
            val reason = callProblem(spec, binding) ?: return null
            return spec.type.value to reason
        }
        if (binding is CodegenBinding.Custom) {
            if (extensions.emitters.containsKey(binding.emitterId)) return null
            return spec.type.value to "custom emitter '${binding.emitterId}' is not registered"
        }
        val reason = intrinsicProblem(spec) ?: return null
        return spec.type.value to reason
    }

    private fun intrinsicProblem(spec: ComponentSpec): String? {
        if (spec.origin is SpecOrigin.Document) return null
        spec.slots.firstOrNull()?.let { return "slot '${it.name.value}' emits nothing yet" }
        spec.events.firstOrNull()?.let { return "event '${it.key.value}' emits nothing yet" }
        return null
    }

    private fun callProblem(spec: ComponentSpec, binding: CodegenBinding.ComposeCall): String? {
        for (param in binding.params) {
            paramProblem(spec, param.param, param.from, param.emit)?.let { return it }
            when (val emit = param.emit) {
                is ValueEmit.Cases -> {
                    if (emit.cases.isEmpty()) return "param '${param.param}' has no emission case"
                    for (cased in emit.cases) {
                        for (key in cased.whenPresent) {
                            if (spec.properties.none { it.key == key }) {
                                return "param '${param.param}' matches on undeclared '${key.value}'"
                            }
                        }
                        patternProblem(spec, param.param, cased.pattern)?.let { return it }
                    }
                }
                is ValueEmit.Icon -> {

                    for (key in listOf(emit.setKey, emit.nameKey)) {
                        if (spec.properties.none { it.key == key }) {
                            return "param '${param.param}' resolves undeclared '${key.value}'"
                        }
                    }
                }
                is ValueEmit.Literal -> {
                    if (emit.text.isBlank()) return "param '${param.param}' emits a blank literal"
                }
                is ValueEmit.Resource -> {

                    if (param.from.size != 1) {
                        return "param '${param.param}' emits a resource reference from " +
                            "${param.from.size} properties"
                    }
                    val bound = spec.properties.firstOrNull { it.key == param.from.single() }
                    if (bound?.resourceKind == null) {
                        return "param '${param.param}' emits a resource reference from a property " +
                            "that declares no resource kind"
                    }
                }
                is ValueEmit.Direct -> {}
            }
        }
        for (slot in binding.slots) {
            if (spec.slots.none { it.name == slot.slot }) {
                return "slot '${slot.slot}' is not declared"
            }
            if (slot.receiver != null) return "scoped slots emit nothing yet"
        }

        for (event in binding.events) {
            if (spec.events.none { it.key == event.event }) {
                return "event '${event.event}' is not declared"
            }
        }
        return null
    }

    private fun paramProblem(
        spec: ComponentSpec,
        param: String,
        from: List<PropertyKey>,
        emit: ValueEmit? = null,
    ): String? {

        if (from.isEmpty() && emit !is ValueEmit.Literal) return "param '$param' binds no property"
        for (key in from) {
            if (spec.properties.none { it.key == key }) {
                return "param '$param' reads undeclared '${key.value}'"
            }
        }
        return null
    }

    private fun patternProblem(spec: ComponentSpec, param: String, pattern: String): String? {
        var index = 0
        while (index < pattern.length) {
            val open = pattern.indexOf('{', index)
            if (open < 0) return null
            val close = pattern.indexOf('}', open)
            if (close < 0) return null
            val raw = pattern.substring(open + 1, close)
            val key = try {
                PropertyKey(raw)
            } catch (_: IllegalArgumentException) {
                return "param '$param' has a bad pattern key '{$raw}'"
            }
            if (spec.properties.none { it.key == key }) {
                return "param '$param' fills undeclared '{$raw}'"
            }
            index = close + 1
        }
        return null
    }
}
