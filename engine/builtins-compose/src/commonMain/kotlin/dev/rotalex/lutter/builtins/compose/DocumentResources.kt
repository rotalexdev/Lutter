package dev.rotalex.lutter.builtins.compose

import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.doc.PluralCategory
import dev.rotalex.lutter.model.doc.ResourceDecl
import dev.rotalex.lutter.model.doc.ResourceKind
import dev.rotalex.lutter.model.doc.ResourceSource
import dev.rotalex.lutter.model.doc.ResourceVariant
import dev.rotalex.lutter.model.ids.ResourceId
import dev.rotalex.lutter.runtime.LoadedResource
import dev.rotalex.lutter.runtime.ResourceProvider
import dev.rotalex.lutter.runtime.ResourceSelector
import androidx.compose.ui.text.font.FontFamily
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import org.jetbrains.compose.resources.decodeToImageBitmap

/**
 * The provider both hosts ship: resources answered from the document's own declarations.
 *
 * ### Why this is in `commonMain`
 *
 * §20 puts `stringFor` on the host's [ResourceProvider] because a string's bytes can live
 * anywhere — an asset, a classpath file, a URL. But the MVP case is a `Text` source: the
 * string is *in the document*, and reading it needs no platform at all. Answering that case
 * once, here, is what makes "a document with a `String` resource renders its text on Android
 * and Desktop" true by construction rather than by two implementations that can disagree.
 *
 * A `Bundled` source adds exactly one platform-shaped question — where the bytes are — and
 * [root] is the answer, so the *selection* rule stays here: which variant answers a locale,
 * and what each kind does with the bytes it finds. The platform adapters beside this class
 * are only [BundleRoot] implementations, and they delegate the rule to [ResourceSelector] by
 * going through this class.
 *
 * ### What a miss means
 *
 * `null` is "this provider cannot answer", not an error. The declaration may be absent, may
 * be another kind, may have no variant that answers [stringFor]'s locale, may hold a source
 * only another provider can read, or may name a path [root] does not carry. The renderer and
 * the analysis decide what a miss looks like — a dangling id is analysis's `resource.unknown`,
 * and a declared fallback is the document's own `{}` variant, which answers every locale
 * because its qualifier set is empty.
 *
 * ### Locale matching ladders (D46)
 *
 * Exact tag first, then its language subtag, then the locale-less default variant: a device
 * asking `es-MX` reads the document's `es` before its default, which is the order platform
 * resource resolution has always used. Density and theme still subset-match exactly (D45).
 *
 * Density and theme qualifiers arrive the same way, fixed at construction (D45): a
 * variant answers only when every qualifier it declares is in that set, so the
 * unqualified variant remains the fallback at every density and theme.
 *
 * ### What each kind answers
 *
 * A `String` answers [stringFor], from a `Text` source or from a bundled file decoded as
 * UTF-8. A `File` answers [load] with its raw bytes. An `Image` answers [load] with its
 * bundled bytes decoded to a bitmap; undecodable bytes are a miss, never raw bytes handed
 * to an arm that promises a decoded bitmap. A `Font` answers [load] with its bundled bytes
 * decoded to a family by the platform actual; undecodable bytes are a miss there too. An
 * `Icon` answers [stringFor] with its alias text, which the icon renderer resolves through
 * its registry. An `Embedded` source answers from its verified payload on every kind (D44);
 * a payload that fails verification is a miss.
 */
public class DocumentResources(
    private val declarations: Map<ResourceId, ResourceDecl>,
    private val root: BundleRoot? = null,
    private val environmentQualifiers: Set<Qualifier> = emptySet(),
) : ResourceProvider {

    /**
     * The decoded `Image`/`Font` or raw `File` resource, when a [root] can supply its bytes.
     * Every other kind is [LoadedResource.Missing]: a `Text` source is a string and is
     * answered by [stringFor] instead.
     */
    override suspend fun load(id: ResourceId): LoadedResource = loadOrMissing(id)

    override suspend fun stringFor(id: ResourceId, locale: String): String? = stringOrNull(id, locale)

    override suspend fun pluralFor(id: ResourceId, locale: String, count: Int): String? =
        pluralOrNull(id, locale, count)

    /**
     * The lookup itself, without the suspension.
     *
     * [load] receives no locale, density or theme — its contract is one id — so variants
     * are selected from the construction-time [environmentQualifiers] this provider was
     * built with (D45). With none supplied, only unqualified variants answer.
     */
    internal fun loadOrMissing(id: ResourceId): LoadedResource {
        val declaration: ResourceDecl = declarations[id] ?: return LoadedResource.Missing
        val bytes = sourceBytes(declaration, environmentQualifiers) ?: return LoadedResource.Missing
        return when (declaration.kind) {
            ResourceKind.File -> LoadedResource.File(bytes)
            ResourceKind.Image -> decodeImage(bytes)
            ResourceKind.Font -> decodeFont(declaration.id, bytes)
            else -> LoadedResource.Missing
        }
    }

    /** The bitmap [bytes] decode to, or a miss when they are not a decodable image. */
    private fun decodeImage(bytes: ByteArray): LoadedResource =
        try {
            LoadedResource.Image(bytes.decodeToImageBitmap())
        } catch (failure: Throwable) {
            LoadedResource.Missing
        }

    /** The family [bytes] decode to under [id]'s identity, or a miss when they do not decode. */
    private fun decodeFont(id: ResourceId, bytes: ByteArray): LoadedResource {
        val identity: String = "${id.value}:${bytes.size}:${bytes.lastOrNull()}"
        val family: FontFamily = bytes.toFontFamily(identity) ?: return LoadedResource.Missing
        return LoadedResource.Font(family)
    }

    /**
     * The lookup itself, without the suspension.
     *
     * [stringFor] is `suspend` because a real provider reads an asset or a URL; this class
     * reads a map and, at most, one file through [root], so the whole rule is here and the
     * override is the one line that wraps it. Separated so the rule is tested directly
     * instead of through a coroutine that would only be ceremony around a pure function.
     */
    internal fun stringOrNull(id: ResourceId, locale: String): String? {
        val declaration: ResourceDecl = declarations[id] ?: return null
        if (declaration.kind != ResourceKind.String && declaration.kind != ResourceKind.Icon) return null
        val variant = selectByLocaleLadder(declaration, locale) ?: return null
        return when (val source = variant.source) {
            is ResourceSource.Text -> source.value
            is ResourceSource.Bundled -> root?.bytes(source.path)?.decodeToString()
            is ResourceSource.Remote -> null
            is ResourceSource.Embedded -> decodeEmbedded(source)?.decodeToString()
        }
    }

    /**
     * The counted lookup itself, without the suspension, shaped like [stringOrNull].
     *
     * The variant answers by the same locale ladder; the form then answers by count, with
     * `other` as the floor when the selected category is undeclared — CLDR guarantees the
     * category exists for the language, the document may simply not have written it.
     */
    internal fun pluralOrNull(id: ResourceId, locale: String, count: Int): String? {
        val declaration: ResourceDecl = declarations[id] ?: return null
        if (declaration.kind != ResourceKind.Plural) return null
        val variant = selectByLocaleLadder(declaration, locale) ?: return null
        val category = pluralCategory(languageOf(locale), count)
        return variant.plurals[category] ?: variant.plurals[PluralCategory.Other]
    }

    /**
     * The winning variant for [locale] down the ladder: exact tag, language subtag, default.
     *
     * The construction-time qualifiers ride every rung, so density and theme still subset-
     * match exactly (D45); only the locale qualifier ladders (D46). A rung with no answering
     * variant falls through; analysis requires the locale-less default, so the last rung
     * answers whenever the document is valid.
     */
    private fun selectByLocaleLadder(declaration: ResourceDecl, locale: String): ResourceVariant? {
        val language: String = languageOf(locale)
        val rungs: List<String?> = buildList {
            add(locale)
            if (language != locale) add(language)
            add(null)
        }
        for (rung in rungs) {
            val eligible: List<ResourceVariant> = declaration.variants.filter { variant ->
                val locales: List<Qualifier.Locale> =
                    variant.qualifiers.filterIsInstance<Qualifier.Locale>()
                if (rung == null) {
                    locales.isEmpty()
                } else {
                    locales.singleOrNull()?.tag == rung
                }
            }
            if (eligible.isEmpty()) continue
            val environment: Set<Qualifier> = if (rung == null) {
                environmentQualifiers
            } else {
                environmentQualifiers + Qualifier.Locale(rung)
            }
            ResourceSelector.select(declaration.copy(variants = eligible), environment)?.let { return it }
        }
        return null
    }

    /** The bytes the declaration's answering variant names, when `Bundled`, or its verified `Embedded` payload. */
    private fun sourceBytes(declaration: ResourceDecl, qualifiers: Set<Qualifier>): ByteArray? {
        val variant: ResourceVariant = ResourceSelector.select(declaration, qualifiers) ?: return null
        return when (val source = variant.source) {
            is ResourceSource.Bundled -> root?.bytes(source.path)
            is ResourceSource.Embedded -> decodeEmbedded(source)
            else -> null
        }
    }

/** The language subtag of a BCP-47 [locale] tag (`es-ES` -> `es`), underscores read as dashes. */
private fun languageOf(locale: String): String = locale.replace('_', '-').substringBefore('-').lowercase()

    /** The payload [source] carries when it decodes Base64 and hashes to its declared hash. */
    @OptIn(ExperimentalEncodingApi::class)
    private fun decodeEmbedded(source: ResourceSource.Embedded): ByteArray? {
        if (source.data.isEmpty()) return null
        val bytes: ByteArray = try {
            Base64.decode(source.data)
        } catch (failure: IllegalArgumentException) {
            return null
        }
        return if (bytes.sha256Hex() == source.hash.lowercase()) bytes else null
    }
}
