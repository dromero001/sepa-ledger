package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.CreateTransferError
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.kotest.matchers.shouldBe
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test

class ToolResultsTest {
    private val answer = Json.parseToJsonElement("""{"accounts": []}""").jsonObject

    private fun tool(handler: Arguments.() -> Outcome<DomainError, JsonObject>) =
        LedgerTool("tool", "Tool", "A tool", emptyList(), handler = handler)

    @Test
    fun `answers with the JSON both as structured content and as text, for clients that only read text`() {
        tool { success(answer) }.answer(JsonObject(emptyMap())) shouldBe
            CallToolResult(content = listOf(TextContent("""{"accounts":[]}""")), structuredContent = answer)
    }

    @Test
    fun `turns a broken rule into a tool error that names it, so the client can correct the call`() {
        val key = IdempotencyKey.parse("key-1").shouldSucceed()
        val error = CreateTransferError.IdempotencyKeyReused(key)

        tool { failure(error) }.answer(JsonObject(emptyMap())) shouldBe
            CallToolResult(
                content = listOf(TextContent(error.message)),
                isError = true,
                structuredContent =
                    Json
                        .parseToJsonElement("""{"error": "IdempotencyKeyReused", "message": "${error.message}"}""")
                        .jsonObject,
            )
    }

    @Test
    fun `turns an unexpected failure into a tool error with its message, never a stack trace`() {
        tool { error("The database is locked") }.answer(null) shouldBe
            CallToolResult(
                content = listOf(TextContent("The operation could not be completed: The database is locked")),
                isError = true,
                structuredContent =
                    Json
                        .parseToJsonElement(
                            """{"error": "Failed",
                               "message": "The operation could not be completed: The database is locked"}""",
                        ).jsonObject,
            )
    }
}
