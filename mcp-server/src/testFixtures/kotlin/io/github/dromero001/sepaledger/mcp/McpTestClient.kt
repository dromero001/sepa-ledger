package io.github.dromero001.sepaledger.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.InputStream
import java.io.OutputStream

/**
 * A minimal MCP client for the tests: it writes JSON-RPC messages, one per line, to a server's standard input and
 * reads its answers from the server's standard output, exactly as an MCP client does over the stdio transport. It
 * deliberately does not use the SDK, so that the tests check the protocol on the wire and not the SDK against itself.
 */
class McpTestClient(
    private val toServer: OutputStream,
    fromServer: InputStream,
) : AutoCloseable {
    private val fromServer = fromServer.bufferedReader(Charsets.UTF_8)
    private var lastId = 0

    /** Every line the server wrote, so that a test can check that nothing but JSON-RPC reached standard output. */
    val linesRead = mutableListOf<String>()

    /** Connects as [clientName] [clientVersion]; returns the server's `initialize` result. */
    fun initialize(
        clientName: String = "test-client",
        clientVersion: String = "1.0",
    ): JsonObject {
        val result =
            request(
                "initialize",
                buildJsonObject {
                    put("protocolVersion", PROTOCOL_VERSION)
                    putJsonObject("capabilities") {}
                    putJsonObject("clientInfo") {
                        put("name", clientName)
                        put("version", clientVersion)
                    }
                },
            )
        notify("notifications/initialized")
        return result.getValue("result").jsonObject
    }

    /** Calls a tool with [arguments] written as JSON; returns the `CallToolResult`. */
    fun callTool(
        name: String,
        arguments: String = "{}",
    ): JsonObject =
        request(
            "tools/call",
            buildJsonObject {
                put("name", name)
                put("arguments", Json.parseToJsonElement(arguments))
            },
        ).getValue("result").jsonObject

    /** Sends a request and returns the whole response (with `result` or `error`), skipping any notification. */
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
            val line = fromServer.readLine() ?: error("The server closed its output before answering $method")
            linesRead += line
            val message = Json.parseToJsonElement(line).jsonObject
            if (message["id"]?.jsonPrimitive?.int == id) return message
        }
    }

    fun notify(method: String) {
        send(
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("method", method)
            },
        )
    }

    private fun send(message: JsonElement) {
        toServer.write((message.toString() + "\n").toByteArray(Charsets.UTF_8))
        toServer.flush()
    }

    /** Closes the server's input, which is how a client ends a stdio session. */
    override fun close() {
        toServer.close()
    }

    companion object {
        const val PROTOCOL_VERSION = "2025-06-18"
    }
}
