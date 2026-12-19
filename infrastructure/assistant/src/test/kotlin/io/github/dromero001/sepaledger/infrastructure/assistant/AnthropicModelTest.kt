package io.github.dromero001.sepaledger.infrastructure.assistant

import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.application.port.Prompt
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

class AnthropicModelTest {
    private val server = StubServer()
    private val prompt = Prompt(instructions = "Be brief.", input = "Why was AC04 rejected?")

    private fun model(baseUrl: String = server.url) = AnthropicModel(baseUrl, model = "a-model", apiKey = "sk-ant-test")

    private fun reply(vararg texts: String) {
        server.body =
            """{"type": "message", "role": "assistant", "content": [""" +
            texts.joinToString { """{"type": "text", "text": ${Json.encodeToString(it)}}""" } +
            """], "stop_reason": "end_turn"}"""
    }

    @AfterEach
    fun stop() = server.close()

    @Test
    fun `posts the instructions as the system prompt and the input as the user's message`() {
        reply("Closed account.")

        model().answer(prompt).shouldSucceed()

        val request = server.lastRequest
        request.path shouldBe "/v1/messages"
        request.headers["x-api-key"] shouldBe "sk-ant-test"
        request.headers["anthropic-version"] shouldBe "2023-06-01"
        request.headers["content-type"] shouldBe "application/json"
        val body = Json.parseToJsonElement(request.body).jsonObject
        body["model"]?.jsonPrimitive?.content shouldBe "a-model"
        body["system"]?.jsonPrimitive?.content shouldBe "Be brief."
        body["max_tokens"]?.jsonPrimitive?.int shouldBe 1024
        val message =
            body
                .getValue("messages")
                .jsonArray
                .single()
                .jsonObject
        message["role"]?.jsonPrimitive?.content shouldBe "user"
        message["content"]?.jsonPrimitive?.content shouldBe "Why was AC04 rejected?"
    }

    @Test
    fun `accepts a base URL that already ends in v1`() {
        reply("ok")

        model(baseUrl = "${server.url}/v1").answer(prompt).shouldSucceed()

        server.lastRequest.path shouldBe "/v1/messages"
    }

    @Test
    fun `returns the text blocks of the answer, joined`() {
        reply("The account ", "was closed.")

        model().answer(prompt).shouldSucceed() shouldBe "The account was closed."
    }

    @Test
    fun `reads the fields out of the answer`() {
        reply("""{"iban": "ES9121000418450200051332"}""")

        model().fill(prompt, listOf("iban")).shouldSucceed() shouldBe mapOf("iban" to "ES9121000418450200051332")
    }

    @Test
    fun `turns the provider's errors into typed errors`() {
        server.status = 401
        server.body = """{"type": "error", "error": {"type": "authentication_error", "message": "invalid x-api-key"}}"""
        model().answer(prompt).shouldFail() shouldBe ModelError.Unauthorized

        server.status = 529
        server.body = """{"type": "error", "error": {"type": "overloaded_error", "message": "Overloaded"}}"""
        model().answer(prompt).shouldFail() shouldBe ModelError.ProviderFailed(529, "Overloaded")

        server.status = 200
        server.body = """{"type": "message", "content": [{"type": "tool_use", "id": "x"}]}"""
        model().answer(prompt).shouldFail() shouldBe ModelError.MalformedAnswer("the response holds no text")
    }
}
