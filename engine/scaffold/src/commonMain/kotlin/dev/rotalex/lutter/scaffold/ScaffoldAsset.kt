package dev.rotalex.lutter.scaffold

import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.ids.ResourceId

/**
 * One bundled payload read from disk, awaiting its composeResources directory.
 * [qualifiers] pick the directory: empty for the base folder, a lone density for its bucket.
 */
public class ScaffoldAsset(
    /** The resource declaration this payload belongs to. */
    public val resource: ResourceId,
    /** The directory qualifiers: empty for base, a lone density for its bucket. */
    public val qualifiers: Set<Qualifier>,
    /** The file extension, without the dot. */
    public val extension: String,
    /** The payload bytes, read from disk. */
    public val bytes: ByteArray,
)
