package dev.rotalex.lutter.plugin.container

import dev.rotalex.lutter.model.plugin.PluginContainerLayout
import dev.rotalex.lutter.model.plugin.PluginManifest
import dev.rotalex.lutter.model.plugin.PluginManifestProblem
import dev.rotalex.lutter.model.plugin.PluginPayload
import dev.rotalex.lutter.model.plugin.problems
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * The codes a container can fail with that are not about the manifest itself (ADR-018).
 *
 * `plugin.manifest_invalid` is shared with [PluginManifestProblem.EntryPointMissing] on purpose:
 * both mean "this manifest cannot be used", and a host that switched on the code would treat them
 * identically. The detail string is what tells a person which one happened.
 */
public object PluginContainerProblemCodes {
    /** The file cannot be read as a ZIP at all. */
    public const val Unreadable: String = "plugin.container_unreadable"

    /** The ZIP has no entry at [PluginContainerLayout.ManifestPath]. */
    public const val ManifestMissing: String = "plugin.manifest_missing"

    /** The manifest entry exists and is not a valid manifest. */
    public const val ManifestInvalid: String = "plugin.manifest_invalid"

    /** The container exceeds a size or count limit ([PluginContainerLimits]). */
    public const val TooLarge: String = "plugin.container_too_large"
}

/** One reason a container cannot be opened, with enough detail to fix it without a debugger. */
public class PluginContainerProblem(

    /** The diagnostic code, in the dotted shape every other code uses. */
    public val code: String,

    /** What exactly was wrong. Prose, for a person; no machine reads it. */
    public val detail: String,
)

/**
 * A container that is present but not loadable (ADR-018).
 *
 * Carries **every** problem found rather than the first: a manifest can declare a build its
 * payloads do not back *and* an API version this engine does not implement, and a host that
 * reported one would make the other a discovery for the next run.
 */
public class PluginContainerException(
    /** Everything wrong, in the order the reader found it. */
    public val problems: List<PluginContainerProblem>,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {

    /** The codes, for a host that reports rather than prints. */
    public val codes: List<String> get() = problems.map { it.code }

    public companion object {
        private fun of(problem: PluginContainerProblem, cause: Throwable? = null): PluginContainerException =
            PluginContainerException(listOf(problem), "${problem.code}: ${problem.detail}", cause)

        internal fun unreadable(detail: String, cause: Throwable? = null): PluginContainerException =
            of(PluginContainerProblem(PluginContainerProblemCodes.Unreadable, detail), cause)

        internal fun manifestMissing(detail: String): PluginContainerException =
            of(PluginContainerProblem(PluginContainerProblemCodes.ManifestMissing, detail))

        internal fun manifestInvalid(detail: String): PluginContainerException =
            of(PluginContainerProblem(PluginContainerProblemCodes.ManifestInvalid, detail))

        internal fun tooLarge(detail: String): PluginContainerException =
            of(PluginContainerProblem(PluginContainerProblemCodes.TooLarge, detail))
    }
}

/**
 * An opened container: its manifest and the payload entries it actually carries (ADR-018).
 *
 * Deliberately *not* holding open resources — a ZIP that stayed open would be a file handle a
 * caller has to remember to close, and a plugin read is a short operation whose result is data.
 */
public class PluginContainer(
    /** The manifest, already verified against [PluginPayload]. */
    public val manifest: PluginManifest,

    /** Entry names under `classes/jvm/`, sorted. Empty for a dex-only build. */
    public val jvmPayloads: List<String>,

    /** Entry names under `classes/android/`, sorted. Empty for a jar-only build. */
    public val androidPayloads: List<String>,
) {
    /** Whether this container carries a payload of the given kind. */
    public fun has(payload: PluginPayload): Boolean = payloadsFor(payload).isNotEmpty()

    /** The payload entry names of the given kind, sorted; empty when there are none. */
    public fun payloadsFor(payload: PluginPayload): List<String> =
        when (payload) {
            PluginPayload.JvmJar -> jvmPayloads
            PluginPayload.AndroidDex -> androidPayloads
        }
}

/**
 * How much of a container the reader will believe before refusing it.
 *
 * The caps are checked against the ZIP's declared sizes before anything is decompressed, and
 * the manifest — the only entry read into memory — is additionally capped while streaming, so
 * a header that understates an entry cannot smuggle more past the reader than [maxEntryBytes].
 */
public class PluginContainerLimits(
    /** The most entries (files, not directories) a container may carry. */
    public val maxEntries: Int = DEFAULT_MAX_ENTRIES,

    /** The most uncompressed bytes one entry may declare. */
    public val maxEntryBytes: Long = DEFAULT_MAX_ENTRY_BYTES,

    /** The most uncompressed bytes the entries together may declare. */
    public val maxTotalBytes: Long = DEFAULT_MAX_TOTAL_BYTES,
) {
    public companion object {
        /** The limits [PluginContainerReader.read] applies unless told otherwise. */
        public val Default: PluginContainerLimits = PluginContainerLimits()

        public const val DEFAULT_MAX_ENTRIES: Int = 1_000
        public const val DEFAULT_MAX_ENTRY_BYTES: Long = 128L * 1024 * 1024
        public const val DEFAULT_MAX_TOTAL_BYTES: Long = 256L * 1024 * 1024
    }
}

/**
 * Reads a `.lutterplugin` (ADR-018).
 *
 * The order of the checks is the order of the consequences: an unreadable file, then a missing
 * manifest, then a manifest that does not decode, and only then the semantic checks
 * [PluginManifest.problems] performs. Nothing is loaded here — this module never names a
 * `ClassLoader`, and the host that owns one does the loading.
 */
public object PluginContainerReader {

    /**
 * The codec. `ignoreUnknownKeys` is the format's forward compatibility: a container written
 * by a newer packager that adds a field must stay readable, because the alternative is every
 * plugin in the wild breaking on an engine upgrade.
 */
    private val json: Json = Json { ignoreUnknownKeys = true }

    /** Opens [file] and returns its manifest and payloads, or throws [PluginContainerException]. */
    public fun read(file: File, limits: PluginContainerLimits = PluginContainerLimits.Default): PluginContainer {
        if (!file.isFile) {
            throw PluginContainerException.unreadable("'${file.path}' is not a file")
        }
        try {
            ZipFile(file).use { archive ->
                val names: Set<String> = boundedNames(archive, file, limits)
                val manifestEntry = archive.getEntry(PluginContainerLayout.ManifestPath)
                    ?: throw PluginContainerException.manifestMissing(
                        "'${file.name}' has no ${PluginContainerLayout.ManifestPath}",
                    )
                val manifestBytes: ByteArray = readCapped(
                    archive.getInputStream(manifestEntry),
                    file,
                    limits,
                )
                val manifest: PluginManifest = decode(manifestBytes, file)
                return verify(manifest, names, file)
            }
        } catch (error: IOException) {
            throw PluginContainerException.unreadable("'${file.name}' is not a readable ZIP: ${error.message}", error)
        }
    }

    /**
     * The entry names [archive] holds, refusing the container first if it is over any limit.
     *
     * Sizes come from the ZIP's own directory, so nothing is decompressed to be counted; an
     * entry with no declared size cannot be bounded that way and is refused as too large
     * rather than trusted.
     */
    private fun boundedNames(
        archive: ZipFile,
        file: File,
        limits: PluginContainerLimits,
    ): Set<String> {
        val names: MutableSet<String> = linkedSetOf()
        var total: Long = 0
        for (entry in archive.entries()) {
            if (entry.isDirectory) continue
            if (names.size >= limits.maxEntries) {
                throw PluginContainerException.tooLarge(
                    "'${file.name}' has more than ${limits.maxEntries} entries",
                )
            }
            val size: Long = entry.size
            if (size < 0) {
                throw PluginContainerException.tooLarge(
                    "'${file.name}' entry '${entry.name}' declares no size to bound it by",
                )
            }
            if (size > limits.maxEntryBytes) {
                throw PluginContainerException.tooLarge(
                    "'${file.name}' entry '${entry.name}' is $size bytes, over the ${limits.maxEntryBytes} limit",
                )
            }
            total += size
            if (total > limits.maxTotalBytes) {
                throw PluginContainerException.tooLarge(
                    "'${file.name}' declares more than ${limits.maxTotalBytes} bytes across its entries",
                )
            }
            names.add(entry.name)
        }
        return names
    }

    /** The manifest's bytes, refusing mid-stream the moment they pass the per-entry limit. */
    private fun readCapped(
        stream: java.io.InputStream,
        file: File,
        limits: PluginContainerLimits,
    ): ByteArray = stream.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total: Long = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limits.maxEntryBytes) {
                throw PluginContainerException.tooLarge(
                    "'${file.name}' manifest is over the ${limits.maxEntryBytes} byte entry limit",
                )
            }
            out.write(buffer, 0, read)
        }
        out.toByteArray()
    }

    private fun decode(bytes: ByteArray, file: File): PluginManifest =
        try {

            json.decodeFromString(PluginManifest.serializer(), bytes.decodeToString())
        } catch (error: SerializationException) {
            throw PluginContainerException.manifestInvalid(
                "'${file.name}' carries a manifest that does not decode: ${error.message}",
            )
        } catch (error: IllegalArgumentException) {

            throw PluginContainerException.manifestInvalid(
                "'${file.name}' carries a manifest with an invalid value: ${error.message}",
            )
        }

    private fun verify(
        manifest: PluginManifest,
        entryNames: Set<String>,
        file: File,
    ): PluginContainer {
        val jvm: List<String> = payloadNames(entryNames, PluginContainerLayout.JvmPayloadPrefix)
        val android: List<String> = payloadNames(entryNames, PluginContainerLayout.AndroidPayloadPrefix)
        val present: Set<PluginPayload> = buildSet {
            if (jvm.isNotEmpty()) add(PluginPayload.JvmJar)
            if (android.isNotEmpty()) add(PluginPayload.AndroidDex)
        }
        val problems: List<PluginManifestProblem> = manifest.problems(present)
        if (problems.isNotEmpty()) {
            throw PluginContainerException(
                problems.map { problem ->
                    PluginContainerProblem(
                        problem.code,
                        "plugin '${manifest.id}' declares build '${manifest.build}' and " +
                            "apiVersion ${manifest.apiVersion}; present payloads: " +
                            present.joinToString(", ") { it.name.lowercase() }.ifEmpty { "none" },
                    )
                },
                "'${file.name}' is not loadable: ${problems.joinToString(", ") { it.code }}",
            )
        }
        return PluginContainer(manifest, jvm, android)
    }

    private fun payloadNames(entryNames: Set<String>, prefix: String): List<String> =
        entryNames
            .filter { it.startsWith(prefix) }
            .map { it.removePrefix(prefix) }
            .filter { it.isNotEmpty() }
            .sorted()
}
