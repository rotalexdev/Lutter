package dev.rotalex.lutter.mcp

import dev.rotalex.lutter.builtins.registerBuiltinActions
import dev.rotalex.lutter.builtins.registerBuiltinEnums
import dev.rotalex.lutter.builtins.registerBuiltinFunctions
import dev.rotalex.lutter.builtins.registerBuiltinIconSets
import dev.rotalex.lutter.builtins.registerBuiltinModifiers
import dev.rotalex.lutter.builtins.registerBuiltinSpecs
import dev.rotalex.lutter.schema.Schema
import dev.rotalex.lutter.schema.action.ActionSpec
import dev.rotalex.lutter.schema.component.ComponentSpec
import dev.rotalex.lutter.schema.function.FunctionSpec
import dev.rotalex.lutter.schema.modifier.ModifierSpec
import dev.rotalex.lutter.schema.types.TypeSpec
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.modelcontextprotocol.kotlin.sdk.server.StdioServerTransport
import io.modelcontextprotocol.kotlin.sdk.server.mcpStreamableHttp
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered

/**
 * The Lutter MCP server's entry point: one process, two transports.
 *
 * Default is stdio — a client spawns this process and speaks newline-delimited JSON-RPC
 * on its stdin/stdout, the shape every MCP host (editors, agents) drives. `--http [port]`
 * serves the same tools over Streamable HTTP on loopback instead, for clients that
 * attach rather than spawn; the port defaults to 8321 and `--port=N` overrides it.
 *
 * The schema is the builtin registry, built exactly as the CLI builds it: the server
 * validates and generates against the same specs the CLI ships, so a document an agent
 * opens here is the document `lutter check` would judge. Plugin contributions are a
 * follow-up: the CLI's loader is deliberately not copied into a second host.
 */
public fun main(args: Array<String>): Unit {
    val schema = Schema.build<ComponentSpec, ModifierSpec, ActionSpec, FunctionSpec, TypeSpec> {
        registerBuiltinSpecs()
        registerBuiltinModifiers()
        registerBuiltinEnums()
        registerBuiltinIconSets()
        registerBuiltinFunctions()
        registerBuiltinActions()
    }
    val httpRequested: Boolean = "--http" in args
    if (httpRequested) {
        val port: Int = args.firstOrNull { it.startsWith("--port=") }
            ?.removePrefix("--port=")?.toIntOrNull()
            ?: args.firstOrNull { it != "--http" && it.toIntOrNull() != null }?.toIntOrNull()
            ?: DEFAULT_HTTP_PORT
        embeddedServer(Netty, host = "127.0.0.1", port = port) {
            mcpStreamableHttp {
                LutterMcp.createServer(schema)
            }
        }.start(wait = true)
        return
    }

    val server = LutterMcp.createServer(schema)
    val transport = StdioServerTransport(
        input = System.`in`.asSource().buffered(),
        output = System.out.asSink().buffered(),
    )
    runBlocking {
        val session = server.createSession(transport)
        val done = Job()
        session.onClose { done.complete() }
        done.join()
    }
}

private const val DEFAULT_HTTP_PORT: Int = 8321
