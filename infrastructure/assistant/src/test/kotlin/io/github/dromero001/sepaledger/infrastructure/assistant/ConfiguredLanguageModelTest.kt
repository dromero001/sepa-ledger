package io.github.dromero001.sepaledger.infrastructure.assistant

import io.github.dromero001.sepaledger.application.InMemoryAssistantSettingsStore
import io.github.dromero001.sepaledger.application.port.AssistantProvider
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.application.port.Prompt
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

class ConfiguredLanguageModelTest {
    private val server = StubServer()
    private val settings = InMemoryAssistantSettingsStore()
    private val model = ConfiguredLanguageModel(settings)
    private val prompt = Prompt("Be brief.", "Hello")

    @AfterEach
    fun stop() = server.close()

    @Test
    fun `answers that no assistant is configured, without any request`() {
        model.answer(prompt).shouldFail() shouldBe ModelError.NotConfigured
        model.fill(prompt, listOf("iban")).shouldFail() shouldBe ModelError.NotConfigured
        server.requests.shouldBeEmpty()
    }

    @Test
    fun `talks to the provider of the current settings, which can change while the application runs`() {
        server.body = """{"choices": [{"message": {"content": "from the chat completions API"}}]}"""
        settings.settings = AssistantSettings(AssistantProvider.OPENAI_COMPATIBLE, server.url, "llama3.2", "")

        model.answer(prompt).shouldSucceed() shouldBe "from the chat completions API"
        server.lastRequest.path shouldBe "/chat/completions"

        server.body = """{"content": [{"type": "text", "text": "{\"iban\": \"ES91\"}"}]}"""
        settings.settings = AssistantSettings(AssistantProvider.ANTHROPIC, server.url, "a-model", "sk-ant")

        model.fill(prompt, listOf("iban")).shouldSucceed() shouldBe mapOf("iban" to "ES91")
        server.lastRequest.path shouldBe "/v1/messages"
    }
}
