package dev.rotalex.lutter.builtins.compose

/**
 * Where a host's bundled files live: assets on Android, a classpath and a directory on Desktop.
 *
 * It is the one platform-shaped question a bundled lookup asks, and it is an interface rather
 * than a pair of implementations so the selection rule stays in common code and stays testable
 * without a platform. A `null` answer is a miss, never an exception: a missing file is a
 * document fact, and a renderer already draws nothing for one.
 *
 * The bytes are read synchronously. A caller that must not block — the renderers resolve
 * resources in `produceState` off the main thread — is what makes that safe, and it keeps the
 * contract free of a coroutine type the platform adapters would only have to wrap.
 */
public fun interface BundleRoot {
    /** The bytes at [path], or null when this root has none. */
    public fun bytes(path: String): ByteArray?
}
