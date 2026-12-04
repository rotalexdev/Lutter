package dev.rotalex.lutter.builtins.compose

import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.runtime.LoadedResource
import dev.rotalex.lutter.runtime.ResourceProvider
import dev.rotalex.lutter.runtime.ResourceSelector

/**
 * The provider both hosts ship: strings answered from the document's own declarations.
 *
 * ### Why this is in `commonMain`
 *
 * §20 puts `stringFor` on the host's [ResourceProvider] because a string's bytes can live
 * anywhere — an asset, a classpath file, a URL. But the MVP case is a `Text` source: the
 * string is *in the document*, and reading it needs no platform at all. Answering that case
 * once, here, is what makes "a document with a `String` resource renders its text on Android
 * and Desktop" true by construction rather than by two implementations that can disagree.
 * The platform providers beside this one add the sources that do need a host — an asset, a
 * directory — and delegate the selection rule to [ResourceSelector] like this class does.
 *
 * ### What a miss means
 *
 * `null` is "this provider cannot answer", not an error. The declaration may be absent, may
 * be another kind, may have no variant that answers [stringFor]'s locale, or may hold a
 * source only a platform provider can read. The renderer and the analysis decide what a miss
 * looks like — a dangling id is analysis's `resource.unknown`, and a declared fallback is the
 * document's own `{}` variant, which answers every locale because its qualifier set is empty.
 *
 * ### Locale matching is exact, deliberately
 *
 * A variant answers when its qualifiers are a subset of `{locale=tag}`, so `locale=es` does
 * not answer `es-MX`. Language-prefix negotiation, plurals and direction are Phase 23's, and
 * a second rule here would be one more thing to keep in step with the platform's own
 * resolution. The document's unqualified variant is the fallback, and it is the document's
 * to write.
 */
public class DocumentResources(
    private val declarations: Map<ResourceId, ResourceDecl>,
) : ResourceProvider {

    /**
     * No bytes. `load` is the image, font and file path, and every one of those needs a
     * platform decoder this class deliberately does not have; a `Text` source is a string and
     * is answered by [stringFor] instead.
     */
    override suspend fun load(id: ResourceId): LoadedResource = LoadedResource.Missing

    override suspend fun stringFor(id: ResourceId, locale: String): String? = stringOrNull(id, locale)

    /**
     * The lookup itself, without the suspension.
     *
     * [stringFor] is `suspend` because a real provider reads an asset or a URL; this class
     * reads a map, so the whole rule is here and the override is the one line that wraps it.
     * Separated so the rule is tested directly instead of through a coroutine that would only
     * be ceremony around a pure function.
     */
    internal fun stringOrNull(id: ResourceId, locale: String): String? {
        val declaration: ResourceDecl = declarations[id] ?: return null
        if (declaration.kind != ResourceKind.String) return null
        val variant = ResourceSelector.select(declaration, setOf(Qualifier.Locale(locale))) ?: return null
        return (variant.source as? ResourceSource.Text)?.value
    }
}
