package io.github.dromero001.sepaledger.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlin.concurrent.thread

/**
 * The MCP part of the installed application's self-check: it connects to a server over a pair of pipes, as a client
 * would over stdio, lists the tools and calls `list_accounts`. It proves that the packaged runtime has everything the
 * server needs, without a client installed on the build machine.
 */
object McpSelfCheck {
    private const val PIPE_SIZE = 1 shl 20
    private const val STOP_MILLIS = 5_000L

    /** Runs [serve] on a thread and talks to it; returns what went wrong, if anything. */
    @Suppress("TooGenericExceptionCaught") // Whatever fails is the answer.
    fun run(serve: (InputStream, OutputStream) -> Unit): List<String> {
        val toServer = PipedOutputStream()
        val serverInput = PipedInputStream(toServer, PIPE_SIZE)
        val serverOutput = PipedOutputStream()
        val fromServer = PipedInputStream(serverOutput, PIPE_SIZE).bufferedReader()
        val server = thread(name = "mcp-self-check") { serverOutput.use { serve(serverInput, it) } }
        return try {
            check(Exchange(toServer, fromServer))
        } catch (exception: Exception) {
            listOf("MCP server: ${exception.message ?: exception::class.simpleName}")
        } finally {
            toServer.close()
            server.join(STOP_MILLIS)
        }
    }

    private fun check(exchange: Exchange): List<String> {
        exchange.request(
            "initialize",
            buildJsonObject {
                put("protocolVersion", "2025-06-18")
                putJsonObject("capabilities") {}
                putJsonObject("clientInfo") {
                    put("name", "sepa-ledger-self-check")
                    put("version", "1")
                }
            },
        )
        exchange.notify("notifications/initialized")
        val tools =
            exchange
                .request("tools/list")
                .getValue("tools")
                .jsonArray
                .map {
                    it.jsonObject
                        .getValue("name")
                        .jsonPrimitive.content
                }
        val accounts =
            exchange.request(
                "tools/call",
                buildJsonObject {
                    put("name", "list_accounts")
                    putJsonObject("arguments") {}
                },
            )
        return listOfNotNull(
            "MCP server: list_accounts is not offered".takeUnless { "list_accounts" in tools },
            "MCP server: list_accounts failed".takeIf { accounts["isError"]?.jsonPrimitive?.booleanOrNull == true },
        )
    }

    /** JSON-RPC over the pipes: one message per line. */
    private class Exchange(
        private val toServer: OutputStream,
        private val fromServer: BufferedReader,
    ) {
        private var lastId = 0

        fun request(
            method: String,
            params: JsonObject = JsonObject(emptyMap()),
        ): JsonObject {
            val id = ++lastId
            send(
                buildJsonObject {
                    put("jsonrpc", "2.0")
                    put("id", id)
                    put("method", method)
                    put("params", params)
                },
            )
            while (true) {
                val line = fromServer.readLine() ?: error("it closed its output without answering")
                val message = Json.parseToJsonElement(line).jsonObject
                if (message["id"]?.jsonPrimitive?.intOrNull != id) continue
                message["error"]?.let { error("$method failed: $it") }
                return message.getValue("result").jsonObject
            }
        }

        fun notify(method: String) =
            send(
                buildJsonObject {
                    put("jsonrpc", "2.0")
                    put("method", method)
                },
            )

        private fun send(message: JsonObject) {
            toServer.write((message.toString() + "\n").toByteArray(Charsets.UTF_8))
            toServer.flush()
        }
    }
}
