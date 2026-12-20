package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** A parameter of a tool, as its input schema describes it to the client. */
data class Parameter(
    val name: String,
    val type: ParameterType,
    val description: String,
    val required: Boolean = false,
    /** The only values accepted, when the parameter is a choice. */
    val choices: List<String> = emptyList(),
)

enum class ParameterType(
    val jsonType: String,
) {
    TEXT("string"),
    INTEGER("integer"),
}

/**
 * One tool of the MCP server: its name and description for the client, its parameters, and what it does with the
 * arguments, which is always to call one query or use case of the application and describe the result as JSON.
 */
class LedgerTool(
    val name: String,
    val title: String,
    val description: String,
    val parameters: List<Parameter>,
    /** Whether the tool records anything (creating a draft); the others only read. */
    val changesLedger: Boolean = false,
    private val handler: Arguments.() -> Outcome<DomainError, JsonObject>,
) {
    /** Runs the tool. Arguments that are missing, unknown or invalid are a typed [ArgumentError], never a guess. */
    fun call(arguments: JsonObject): Outcome<DomainError, JsonObject> = Arguments.read(arguments, parameters, handler)

    /** The JSON schema of the arguments, as the client sees it. */
    fun inputProperties(): JsonObject =
        buildJsonObject {
            parameters.forEach { parameter ->
                putJsonObject(parameter.name) {
                    put("type", parameter.type.jsonType)
                    put("description", parameter.description)
                    if (parameter.choices.isNotEmpty()) {
                        putJsonArray("enum") { parameter.choices.forEach { add(it) } }
                    }
                }
            }
        }

    val requiredParameters: List<String> get() = parameters.filter { it.required }.map { it.name }
}
