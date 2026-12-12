package dev.rotalex.lutter.mcp

import io.ktor.server.application.call
import io.ktor.server.application.Application
import io.ktor.server.netty.Netty
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.engine.resolvedConnectors
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import java.net.HttpURLConnection
import java.net.URL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

/**
 * The bearer gate on the HTTP host: no token, a wrong token and a rotated token are refused
 * before routing, and the current token is answered. The probe route stands in for the MCP
 * endpoints — the gate is transport-wide, so what it does to a plain route is what it does
 * to the server.
 */
class McpHttpAuthTest {

    private fun probe(port: Int, authorization: String?): Int {
        val connection = URL("http://127.0.0.1:$port/probe").openConnection() as HttpURLConnection
        if (authorization != null) connection.setRequestProperty("Authorization", authorization)
        return try {
            connection.responseCode
        } finally {
            connection.disconnect()
        }
    }

    @Test
    fun `missing and wrong tokens are 401, the saved token is answered, rotation cuts the old one`() = runBlocking {
        var token = "first-token"
        val server: EmbeddedServer<*, *> = embeddedServer(Netty, host = "127.0.0.1", port = 0) {
            installMcpBearerAuth { token }
            routing {
                get("/probe") { call.respondText("ok") }
            }
        }.start(wait = false)
        try {
            val port: Int = server.engine.resolvedConnectors().first().port

            assertEquals(401, probe(port, null))
            assertEquals(401, probe(port, "Bearer wrong-token"))
            assertEquals(401, probe(port, "Token first-token"))
            assertEquals(200, probe(port, "Bearer first-token"))

            token = "rotated-token"

            assertEquals(401, probe(port, "Bearer first-token"))
            assertEquals(200, probe(port, "Bearer rotated-token"))
        } finally {
            server.stop(0, 0)
        }
    }

    @Test
    fun `an empty expected token fails closed`() = runBlocking {
        val server: EmbeddedServer<*, *> = embeddedServer(Netty, host = "127.0.0.1", port = 0) {
            installMcpBearerAuth { "" }
            routing {
                get("/probe") { call.respondText("ok") }
            }
        }.start(wait = false)
        try {
            val port: Int = server.engine.resolvedConnectors().first().port

            assertEquals(401, probe(port, "Bearer anything"))
        } finally {
            server.stop(0, 0)
        }
    }
}
