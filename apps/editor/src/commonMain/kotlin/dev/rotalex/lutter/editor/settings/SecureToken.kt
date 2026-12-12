package dev.rotalex.lutter.editor.settings

/**
 * Random bytes from the platform's secure generator.
 *
 * The MCP token is the only secret this module mints, and it gates document editing over
 * HTTP, so its entropy comes from the platform generator rather than from `kotlin.random`:
 * both hosts are JVMs, and `SecureRandom` is the same one-liner on each.
 */
internal expect fun secureRandomBytes(count: Int): ByteArray

/** A fresh MCP token: 256 bits of entropy as lowercase hex. */
public fun newMcpToken(): String =
    secureRandomBytes(32).joinToString("") { byte ->
        byte.toInt().and(0xff).toString(16).padStart(2, '0')
    }
