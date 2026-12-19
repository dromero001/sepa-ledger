package io.github.dromero001.sepaledger.infrastructure.assistant

import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.application.port.Prompt
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import java.time.Duration

class OpenAiCompatibleModelTest {
    private val server = StubServer()
    private val prompt = Prompt(instructions = "Be brief.", input = "Why was AC04 rejected?")

    private fun model(
        apiKey: String = "sk-test",
        timeout: Duration = Duration.ofSeconds(5),
    ) = OpenAiCompatibleModel(baseUrl = "${server.url}/v1", model = "llama3.2", apiKey = apiKey, timeout = timeout)

    private fun reply(content: String) {
        server.body =
            """{"choices": [{"index": 0, "message": {"role": "assistant", "content": ${Json.encodeToString(
                content,
            )}}}]}"""
    }

    @AfterEach
    fun stop() = server.close()

    @Test
    fun `posts the instructions and the input as chat messages to the chat completions endpoint`() {
        reply("Closed account.")

        model().answer(prompt).shouldSucceed()

        val request = server.lastRequest
        request.method shouldBe "POST"
        request.path shouldBe "/v1/chat/completions"
        request.headers["content-type"] shouldBe "application/json"
        val body = Json.parseToJsonElement(request.body).jsonObject
        body["model"]?.jsonPrimitive?.content shouldBe "llama3.2"
        val messages = body.getValue("messages").jsonArray.map { it.jsonObject.texts() }
        messages shouldBe
            listOf(
                mapOf("role" to "system", "content" to "Be brief."),
                mapOf("role" to "user", "content" to "Why was AC04 rejected?"),
            )
    }

    @Test
    fun `sends the key as a bearer token, and no authorization at all without a key`() {
        reply("ok")

        model(apiKey = "sk-test").answer(prompt).shouldSucceed()
        server.lastRequest.headers["authorization"] shouldBe "Bearer sk-test"

        model(apiKey = "").answer(prompt).shouldSucceed()
        server.lastRequest.headers shouldNotContainKey "authorization"
    }

    @Test
    fun `returns the text of the first choice`() {
        reply("The account was closed.")

        model().answer(prompt).shouldSucceed() shouldBe "The account was closed."
    }

    @Test
    fun `reads the fields out of the answer`() {
        reply("""{"iban": "ES9121000418450200051332", "amount": "10.00"}""")

        model().fill(prompt, listOf("iban", "amount")).shouldSucceed() shouldBe
            mapOf("iban" to "ES9121000418450200051332", "amount" to "10.00")
    }

    @Test
    fun `turns the provider's refusals into typed errors`() {
        server.status = 401
        server.body = """{"error": {"message": "Incorrect API key provided", "type": "invalid_request_error"}}"""
        model().answer(prompt).shouldFail() shouldBe ModelError.Unauthorized

        server.status = 429
        server.headers = mapOf("Retry-After" to "7")
        model().answer(prompt).shouldFail() shouldBe ModelError.RateLimited(retryAfterSeconds = 7)

        server.status = 404
        server.headers = emptyMap()
        server.body = """{"error": {"message": "model 'llama9' not found"}}"""
        model().answer(prompt).shouldFail() shouldBe ModelError.ProviderFailed(404, "model 'llama9' not found")

        server.status = 502
        server.body = "Bad gateway"
        model().answer(prompt).shouldFail() shouldBe ModelError.ProviderFailed(502, "Bad gateway")
    }

    @Test
    fun `turns an answer it cannot read into a typed error`() {
        server.body = "<html>not json</html>"
        model().answer(prompt).shouldFail() shouldBe ModelError.MalformedAnswer("the response is not JSON")

        server.body = """{"choices": []}"""
        model().answer(prompt).shouldFail() shouldBe ModelError.MalformedAnswer("the response holds no text")

        server.body = """{"choices": [{"message": {"role": "assistant", "content": null}}]}"""
        model().answer(prompt).shouldFail() shouldBe ModelError.MalformedAnswer("the response holds no text")
    }

    @Test
    fun `gives up when the server takes longer than the timeout`() {
        server.delayMillis = 1_500
        reply("too late")

        model(timeout = Duration.ofMillis(300)).answer(prompt).shouldFail() shouldBe ModelError.TimedOut(seconds = 1)
    }

    @Test
    fun `says so when nothing is listening at the base URL`() {
        val url = server.url
        server.close()

        val error = OpenAiCompatibleModel("$url/v1", "llama3.2", "").answer(prompt).shouldFail()

        error shouldBe ModelError.Unreachable("nothing answered at $url/v1/chat/completions")
    }

    private fun JsonObject.texts() = mapValues { (_, value) -> value.jsonPrimitive.content }
}
