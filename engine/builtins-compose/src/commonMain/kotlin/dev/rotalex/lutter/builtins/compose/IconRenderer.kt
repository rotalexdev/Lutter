package dev.rotalex.lutter.builtins.compose

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.vector.ImageVector
import dev.rotalex.lutter.analysis.resolved.ResolvedNode
import dev.rotalex.lutter.builtins.IconSpec
import dev.rotalex.lutter.model.expr.PropertyValue
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.model.type.RefKind
import dev.rotalex.lutter.model.value.Value
import dev.rotalex.lutter.runtime.ComponentRenderer
import dev.rotalex.lutter.runtime.RenderScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The icon renderer: the (set, name) the document writes resolves to the vector the
 * schema's set declared. Unresolvable names never get here — pass 3 refused them with the
 * same registry — so the map read is total over what validation allowed.
 *
 * A `name` reference resolves its alias text through the provider and reads the name part;
 * while unresolved it draws nothing, like an unregistered name.
 */
internal object IconRenderer : ComponentRenderer {
    @Composable
    override fun Render(node: ResolvedNode, scope: RenderScope): Unit {
        val name: String = resolveName(node, scope) ?: return
        val vector: ImageVector = MaterialIconImages.images[name] ?: return
        Icon(imageVector = vector, contentDescription = null, modifier = scope.modifierFor(node))
    }

    /** The icon name [node] carries: a literal, or the name part of a resource alias. */
    @Composable
    private fun resolveName(node: ResolvedNode, scope: RenderScope): String? {
        val ref: ResourceId? = resourceRef(node)
        if (ref == null) return scope.props(node).get(IconSpec.name)
        val locale: String = scope.environment.locale
        val alias: String? = produceState<String?>(null, ref, locale) {
            value = withContext(Dispatchers.Default) {
                scope.environment.resources.stringFor(ref, locale)
            }
        }.value ?: return null
        return alias.substringAfter('/', "").takeIf { it.isNotBlank() }
    }

    /** The raw `Value.Ref` the `name` prop holds, as a [ResourceId]. */
    private fun resourceRef(node: ResolvedNode): ResourceId? {
        val prop = node.props[IconSpec.name.key] ?: return null
        val const = (prop.value as? PropertyValue.Const)?.value ?: return null
        val ref = const as? Value.Ref ?: return null
        if (ref.kind != RefKind.Resource) return null
        return ResourceId(ref.id)
    }
}
