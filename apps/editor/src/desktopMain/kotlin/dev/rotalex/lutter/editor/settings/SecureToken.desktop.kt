package dev.rotalex.lutter.editor.settings

import java.security.SecureRandom

internal actual fun secureRandomBytes(count: Int): ByteArray =
    ByteArray(count).also { SecureRandom().nextBytes(it) }
