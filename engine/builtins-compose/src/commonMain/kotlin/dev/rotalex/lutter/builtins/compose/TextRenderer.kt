package dev.rotalex.lutter.builtins.compose

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.builtins.TextSpec
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.ComponentRenderer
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
 */
internal object TextRenderer : ComponentRenderer {
    @Composable
    override fun Render(node: ResolvedNode, scope: RenderScope): Unit {
        val props = scope.props(node)
        val reference = resourceRef(node)
        Text(
            text = if (reference != null) resolvedString(scope, reference) else props[TextSpec.text] ?: "",
            color = props[TextSpec.color]?.toCompose() ?: Color.Unspecified,
            style = props[TextSpec.style]?.let { scope.theme.textStyle(it) } ?: LocalTextStyle.current,
            modifier = scope.modifierFor(node),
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

    /** The raw `Value.Ref` the `text` prop holds, as a [ResourceId]. */
    private fun resourceRef(node: ResolvedNode): ResourceId? {
        val prop = node.props[TextSpec.text.key] ?: return null
        val const = (prop.value as? PropertyValue.Const)?.value ?: return null
        val ref = const as? Value.Ref ?: return null
        if (ref.kind != RefKind.Resource) return null
        return ResourceId(ref.id)
    }
}
