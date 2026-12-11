package dev.rotalex.lutter.builtins.compose

/** Lowercase hex SHA-256 of these bytes. */
internal expect fun ByteArray.sha256Hex(): String
