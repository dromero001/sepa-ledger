package io.github.dromero001.sepaledger.infrastructure.assistant

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.net.InetSocketAddress

/** What the stub server received. */
data class ReceivedRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    val body: String,
)

/**
 * A local HTTP server for the adapter tests, so that they need neither the network nor an API key: it answers every
 * request with the [status], [body] and [headers] the test sets, after [delayMillis], and remembers what it received.
 */
class StubServer : AutoCloseable {
    var status = 200
    var body = "{}"
    var headers: Map<String, String> = emptyMap()
    var delayMillis = 0L
    val requests = mutableListOf<ReceivedRequest>()

    private val server =
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/") { exchange ->
                exchange.use {
                    requests +=
                        ReceivedRequest(
                            method = it.requestMethod,
                            path = it.requestURI.path,
                            headers =
                                it.requestHeaders
                                    .mapKeys { (name, _) ->
                                        name.lowercase()
                                    }.mapValues { (_, v) -> v.joinToString() },
                            body = it.requestBody.readAllBytes().decodeToString(),
                        )
                    Thread.sleep(delayMillis)
                    headers.forEach { (name, value) -> it.responseHeaders.add(name, value) }
                    it.responseHeaders.add("Content-Type", "application/json")
                    val bytes = body.toByteArray()
                    it.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                    if (bytes.isNotEmpty()) it.responseBody.write(bytes)
                }
            }
            start()
        }

    /** The base URL of the server, such as `http://127.0.0.1:53211`. */
    val url: String get() = "http://127.0.0.1:${server.address.port}"

    val lastRequest: ReceivedRequest get() = requests.last()

    override fun close() = server.stop(0)
}
