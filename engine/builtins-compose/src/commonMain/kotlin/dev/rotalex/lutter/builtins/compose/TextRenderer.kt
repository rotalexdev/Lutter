package dev.rotalex.lutter.builtins.compose

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.builtins.TextSpec
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.PropertyKey
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.LoadedResource
import dev.rotalex.lutter.runtime.RenderScope
import dev.rotalex.lutter.runtime.toCompose
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * PLAN §7.4's renderer transcribed: reads, colour fallback, style fallback, modifiers.
 *
 * The `text` property has two shapes. A literal is read through the typed reader as before.
 * A `Value.Ref(kind = Resource)` is read raw off the resolved node — the reader's decode would
 * be the wrong question, because a reference is not a string — and answered through
 * `ResourceProvider.stringFor` for the environment's locale. That is the first production
 * caller `stringFor` has, and it is why the resolution runs in `produceState`: the provider is
 * allowed to suspend, and a renderer does not own the coroutine that awaits it.
 *
 * A miss draws the empty string rather than inventing one. Analysis has already refused a
 * reference to a resource the document does not declare (`resource.unknown`), so a miss here
 * means the declaration exists but has no variant answering the locale and no unqualified
 * fallback — nothing the document declared, which is nothing this renderer may spell.
 *
 * A `fontFamily` ref loads the same way; while it is unresolved the text draws in the
 * style's family and carries the loading tag, so a dump can tell settled from pending.
 */
internal object TextRenderer : ComponentRenderer {
    @Composable
    override fun Render(node: ResolvedNode, scope: RenderScope): Unit {
        val props = scope.props(node)
        val reference = resourceRef(node, TextSpec.text.key)
        val plural = pluralValue(node, TextSpec.text.key)
        val fontReference = resourceRef(node, TextSpec.fontFamily.key)
        val fontFamily: FontFamily? = fontReference?.let { resolvedFont(scope, it) }
        Text(
            text = when {
                reference != null -> resolvedString(scope, reference)
                plural != null -> resolvedPlural(scope, plural)
                else -> props[TextSpec.text] ?: ""
            },
            color = props[TextSpec.color]?.toCompose() ?: Color.Unspecified,
            style = props[TextSpec.style]?.let { scope.theme.textStyle(it) } ?: LocalTextStyle.current,
            fontFamily = fontFamily,
            modifier = scope.modifierFor(node).let { modifier ->
                if (fontReference != null && fontFamily == null) modifier.testTag(ImageLoadingTag) else modifier
            },
        )
    }

    /** The string [id] answers for the environment's locale, or null while it is unresolved. */
    @Composable
    private fun resolvedString(scope: RenderScope, id: ResourceId): String {
        val locale = scope.environment.locale
        val resolved = produceState<String?>(null, id, locale) {
            value = withContext(Dispatchers.Default) {
                scope.environment.resources.stringFor(id, locale)
            }
        }.value
        return resolved ?: ""
    }

    /** The counted plural [plural] answers for the environment's locale, `%d` substituted. */
    @Composable
    private fun resolvedPlural(scope: RenderScope, plural: Value.Plural): String {
        val locale = scope.environment.locale
        val resolved = produceState<String?>(null, plural.id, locale, plural.count) {
            value = withContext(Dispatchers.Default) {
                scope.environment.resources.pluralFor(ResourceId(plural.id), locale, plural.count)
            }
        }.value
        return resolved?.replace("%1\$d", plural.count.toString()) ?: ""
    }

    /** The plural value [key] carries on [node], or null when the text is not counted. */
    private fun pluralValue(node: ResolvedNode, key: PropertyKey): Value.Plural? {
        val prop = node.props[key] ?: return null
        val const = (prop.value as? PropertyValue.Const)?.value ?: return null
        return const as? Value.Plural
    }

    /** The family [id] loads to, or null while it is unresolved or misses. */
    @Composable
    private fun resolvedFont(scope: RenderScope, id: ResourceId): FontFamily? {
        val loaded = produceState<LoadedResource?>(null, id) {
            value = withContext(Dispatchers.Default) { scope.environment.resources.load(id) }
        }.value
        return (loaded as? LoadedResource.Font)?.family
    }

    /** The raw `Value.Ref` prop [key] holds, as a [ResourceId]. */
    private fun resourceRef(node: ResolvedNode, key: PropertyKey): ResourceId? {
        val prop = node.props[key] ?: return null
        val const = (prop.value as? PropertyValue.Const)?.value ?: return null
        val ref = const as? Value.Ref ?: return null
        if (ref.kind != RefKind.Resource) return null
        return ResourceId(ref.id)
    }
}
