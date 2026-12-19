package io.github.dromero001.sepaledger.infrastructure.assistant

import io.github.dromero001.sepaledger.application.port.LanguageModel
import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.application.port.Prompt
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.flatMap
import io.github.dromero001.sepaledger.domain.success
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Duration

/**
 * A model behind the Anthropic Messages API (`POST {baseUrl}/v1/messages`). The instructions go as the system prompt
 * and the input as the user's message; the key goes in the `x-api-key` header.
 */
class AnthropicModel(
    baseUrl: String,
    private val model: String,
    private val apiKey: String,
    timeout: Duration = DEFAULT_MODEL_TIMEOUT,
) : LanguageModel {
    private val endpoint =
        baseUrl.trimEnd('/').let { if (it.endsWith("/v1")) "$it/messages" else "$it/v1/messages" }
    private val http = ModelHttp(timeout)

    override fun answer(prompt: Prompt): Outcome<ModelError, String> =
        http.post(endpoint, headers(), request(prompt)).flatMap(::text)

    override fun fill(
        prompt: Prompt,
        fields: List<String>,
    ): Outcome<ModelError, Map<String, String>> = answer(prompt).flatMap { FieldsAnswer.parse(it, fields) }

    private fun headers(): Map<String, String> = mapOf("x-api-key" to apiKey, "anthropic-version" to API_VERSION)

    private fun request(prompt: Prompt): JsonObject =
        buildJsonObject {
            put("model", model)
            put("max_tokens", MAX_TOKENS)
            put("system", prompt.instructions)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "user")
                    put("content", prompt.input)
                }
            }
        }

    /** The text blocks of the answer, joined; other blocks (such as thinking) are skipped. */
    private fun text(response: JsonObject): Outcome<ModelError, String> {
        val texts =
            (response["content"] as? JsonArray)
                .orEmpty()
                .mapNotNull { it as? JsonObject }
                .filter { (it["type"] as? JsonPrimitive)?.content == "text" }
                .mapNotNull { (it["text"] as? JsonPrimitive)?.content }
        val text = texts.joinToString("")
        return if (text.isBlank()) failure(ModelError.MalformedAnswer("the response holds no text")) else success(text)
    }

    private companion object {
        const val API_VERSION = "2023-06-01"
        const val MAX_TOKENS = 1024
    }
}
