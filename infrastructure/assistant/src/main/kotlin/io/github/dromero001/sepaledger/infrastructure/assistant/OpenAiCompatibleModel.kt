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
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Duration

/**
 * A model behind the OpenAI Chat Completions API (`POST {baseUrl}/chat/completions`), which OpenAI, Mistral, Groq,
 * OpenRouter and local servers such as Ollama and LM Studio all offer. Only the model and the messages are sent, the
 * parameters every server accepts; the key, when there is one, goes as a bearer token.
 */
class OpenAiCompatibleModel(
    baseUrl: String,
    private val model: String,
    private val apiKey: String,
    timeout: Duration = DEFAULT_MODEL_TIMEOUT,
) : LanguageModel {
    private val endpoint = "${baseUrl.trimEnd('/')}/chat/completions"
    private val http = ModelHttp(timeout)

    override fun answer(prompt: Prompt): Outcome<ModelError, String> =
        http.post(endpoint, headers(), request(prompt)).flatMap(::text)

    override fun fill(
        prompt: Prompt,
        fields: List<String>,
    ): Outcome<ModelError, Map<String, String>> = answer(prompt).flatMap { FieldsAnswer.parse(it, fields) }

    private fun headers(): Map<String, String> =
        if (apiKey.isBlank()) {
            emptyMap()
        } else {
            mapOf("Authorization" to "Bearer $apiKey")
        }

    private fun request(prompt: Prompt): JsonObject =
        buildJsonObject {
            put("model", model)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "system")
                    put("content", prompt.instructions)
                }
                addJsonObject {
                    put("role", "user")
                    put("content", prompt.input)
                }
            }
        }

    /** The text of the first choice: `choices[0].message.content`. */
    private fun text(response: JsonObject): Outcome<ModelError, String> {
        val choice = (response["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
        val message = choice?.get("message") as? JsonObject
        val content = (message?.get("content") as? JsonPrimitive)?.takeIf { it.isString }?.content
        return content?.takeIf { it.isNotBlank() }?.let(::success)
            ?: failure(ModelError.MalformedAnswer("the response holds no text"))
    }
}
