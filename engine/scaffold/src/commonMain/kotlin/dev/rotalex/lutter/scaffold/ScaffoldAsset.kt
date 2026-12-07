package dev.rotalex.lutter.scaffold

import dev.rotalex.lutter.model.doc.Qualifier
import dev.rotalex.lutter.model.ids.ResourceId

/**
 * One bundled payload read from disk, awaiting its composeResources directory.
 * [qualifiers] pick the directory: empty for the base folder, a lone density for its bucket.
 */
public class ScaffoldAsset(
    public val resource: ResourceId,
    public val qualifiers: Set<Qualifier>,
    public val extension: String,
    public val bytes: ByteArray,
)
