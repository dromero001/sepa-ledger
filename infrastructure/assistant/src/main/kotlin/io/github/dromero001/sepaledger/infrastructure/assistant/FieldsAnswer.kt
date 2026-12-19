package io.github.dromero001.sepaledger.infrastructure.assistant

import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.success
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Reads the fields a model was asked for out of its answer. Models often wrap the JSON object in a code block or a
 * sentence, so the object is taken from the first `{` to the last `}`; the object itself is read strictly: valid JSON,
 * and each field a string, a number (kept as written) or null.
 */
internal object FieldsAnswer {
    fun parse(
        answer: String,
        fields: List<String>,
    ): Outcome<ModelError, Map<String, String>> {
        val start = answer.indexOf('{')
        val end = answer.lastIndexOf('}')
        if (start < 0 || end < start) return failure(ModelError.MalformedAnswer("it holds no JSON object"))
        val json =
            try {
                Json.parseToJsonElement(answer.substring(start, end + 1)) as JsonObject
            } catch (_: SerializationException) {
                return failure(ModelError.MalformedAnswer("it is not valid JSON"))
            }
        val texts = linkedMapOf<String, String>()
        for (field in fields) {
            when (val value = json[field]) {
                null, JsonNull -> Unit
                is JsonPrimitive if value.isString || value.booleanOrNull == null -> texts[field] = value.content
                else -> return failure(ModelError.MalformedAnswer("'$field' is not a text"))
            }
        }
        return success(texts)
    }
}
