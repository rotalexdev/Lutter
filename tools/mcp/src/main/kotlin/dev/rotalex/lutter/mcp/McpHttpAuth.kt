package dev.rotalex.lutter.mcp

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.request.header
import io.ktor.server.response.respond
import java.security.MessageDigest

/**
 * Requires `Authorization: Bearer <token>` on every HTTP request this server receives.
 *
 * The editor's HTTP host is loopback, but on Android loopback is reachable by any app
 * holding the network permission — and the tools edit documents. So the port is gated by the
 * token the settings screen mints: no header, a malformed header, or a wrong token all answer
 * `401`, and the comparison is constant-time so the answer does not leak how much of the
 * presented token was right.
 *
 * [expectedToken] is read per request, which is what makes regeneration immediate: the host
 * hands in a provider over its current settings, and the previous token stops working the
 * moment the provider's answer changes. An empty expected token fails every request closed
 * rather than open.
 */
public fun Application.installMcpBearerAuth(expectedToken: () -> String) {
    intercept(ApplicationCallPipeline.Call) {
        val presented: String? = call.request.header("Authorization")
            ?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
            ?.substringAfter(' ')
            ?.trim()
        val expected: String = expectedToken()
        if (
            presented.isNullOrEmpty() ||
            expected.isEmpty() ||
            !MessageDigest.isEqual(presented.toByteArray(Charsets.UTF_8), expected.toByteArray(Charsets.UTF_8))
        ) {
            call.respond(HttpStatusCode.Unauthorized)
            finish()
        }
    }
}
