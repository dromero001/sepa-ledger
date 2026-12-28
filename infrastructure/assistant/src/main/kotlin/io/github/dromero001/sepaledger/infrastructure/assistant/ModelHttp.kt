package io.github.dromero001.sepaledger.infrastructure.assistant

import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.success
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.ConnectException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.time.Duration

/** How long the assistant may take to answer before the request is abandoned. */
val DEFAULT_MODEL_TIMEOUT: Duration = Duration.ofSeconds(60)

/**
 * Posts a JSON request to a model's HTTP API and turns everything that can go wrong into a typed [ModelError]: no
 * server, a timeout, a refused key, a rate limit, another HTTP error, or a response that is not JSON.
 */
internal class ModelHttp(
    private val timeout: Duration,
) {
    fun post(
        url: String,
        headers: Map<String, String>,
        body: JsonObject,
    ): Outcome<ModelError, JsonObject> {
        val request =
            try {
                HttpRequest
                    .newBuilder(URI.create(url))
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .apply { headers.forEach(::header) }
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build()
            } catch (_: IllegalArgumentException) {
                return failure(ModelError.Unreachable("'$url' is not a valid address"))
            }
        val response = send(request, url).getOrElse { return failure(it) }
        val status = response.statusCode()
        return when {
            status in SUCCESS -> parseObject(response.body())
            status == UNAUTHORIZED || status == FORBIDDEN -> failure(ModelError.Unauthorized)
            status == TOO_MANY_REQUESTS -> failure(ModelError.RateLimited(retryAfter(response)))
            else -> failure(ModelError.ProviderFailed(status, errorDetail(response.body())))
        }
    }

    private fun send(
        request: HttpRequest,
        url: String,
    ): Outcome<ModelError, HttpResponse<String>> =
        try {
            success(client.send(request, HttpResponse.BodyHandlers.ofString()))
        } catch (_: HttpTimeoutException) {
            failure(ModelError.TimedOut(seconds = (timeout.toMillis() + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND))
        } catch (_: ConnectException) {
            failure(ModelError.Unreachable("nothing answered at $url"))
        } catch (exception: IOException) {
            failure(ModelError.Unreachable(exception.message ?: exception::class.java.simpleName))
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            failure(ModelError.Unreachable("the request was interrupted"))
        }

    private fun parseObject(body: String): Outcome<ModelError, JsonObject> =
        (parseOrNull(body) as? JsonObject)?.let(::success)
            ?: failure(ModelError.MalformedAnswer("the response is not JSON"))

    private fun retryAfter(response: HttpResponse<String>): Long? =
        response
            .headers()
            .firstValue("Retry-After")
            .orElse(null)
            ?.trim()
            ?.toLongOrNull()

    /** The provider's own error message, when it sent one in the usual `{"error": {"message": ...}}` shape. */
    private fun errorDetail(body: String): String {
        val error = (parseOrNull(body) as? JsonObject)?.get("error")
        val message =
            ((error as? JsonObject)?.get("message") as? JsonPrimitive)?.content
                ?: (error as? JsonPrimitive)?.content
        return (message ?: body).trim().take(MAX_DETAIL_LENGTH).ifEmpty { "no details" }
    }

    private fun parseOrNull(text: String): JsonElement? =
        try {
            Json.parseToJsonElement(text)
        } catch (_: SerializationException) {
            null
        }

    private companion object {
        val SUCCESS = 200..299
        const val UNAUTHORIZED = 401
        const val FORBIDDEN = 403
        const val TOO_MANY_REQUESTS = 429
        const val MAX_DETAIL_LENGTH = 200
        const val MILLIS_PER_SECOND = 1000L

        /** One client for every request; HTTP/1.1, which every local model server speaks. */
        val client: HttpClient =
            HttpClient
                .newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build()
    }
}
