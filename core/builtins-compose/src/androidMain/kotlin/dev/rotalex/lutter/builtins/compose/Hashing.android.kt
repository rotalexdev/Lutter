package dev.rotalex.lutter.builtins.compose

import java.security.MessageDigest

internal actual fun ByteArray.sha256Hex(): String =
    MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }
