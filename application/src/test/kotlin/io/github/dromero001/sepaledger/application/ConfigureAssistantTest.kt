package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AssistantProvider.ANTHROPIC
import io.github.dromero001.sepaledger.application.port.AssistantProvider.NONE
import io.github.dromero001.sepaledger.application.port.AssistantProvider.OPENAI_COMPATIBLE
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test

class ConfigureAssistantTest {
    private val app = TestApplication()
    private val ollama = AssistantSettings(OPENAI_COMPATIBLE, "http://localhost:11434/v1", "llama3.2", apiKey = "")

    @Test
    fun `saves the provider, base URL, model and key, tidied up`() {
        val typed = AssistantSettings(ANTHROPIC, " https://api.anthropic.com/ ", " a-model ", " sk-secret ")

        app.configureAssistant.execute(ConfigureAssistant(typed)).shouldSucceed()

        app.assistantSettings.load() shouldBe
            AssistantSettings(ANTHROPIC, "https://api.anthropic.com", "a-model", "sk-secret")
    }

    @Test
    fun `needs no key for a local server`() {
        app.configureAssistant.execute(ConfigureAssistant(ollama)).shouldSucceed()

        app.assistantSettings.load() shouldBe ollama
    }

    @Test
    fun `records the change in the audit log, but never the key`() {
        val settings = AssistantSettings(ANTHROPIC, "https://api.anthropic.com", "a-model", "sk-secret")

        app.configureAssistant.execute(ConfigureAssistant(settings)).shouldSucceed()

        val record = app.auditLog.findAll().last()
        record.message shouldBe
            "Assistant set to Anthropic at https://api.anthropic.com, model a-model, with an API key"
        record.details shouldNotContain "sk-secret"
    }

    @Test
    fun `turns the assistant off`() {
        app.configureAssistant.execute(ConfigureAssistant(ollama)).shouldSucceed()

        app.configureAssistant.execute(ConfigureAssistant(ollama.copy(provider = NONE))).shouldSucceed()

        app.assistantSettings.load().isConfigured shouldBe false
        app.auditLog
            .findAll()
            .last()
            .message shouldBe "Assistant turned off"
    }

    @Test
    fun `refuses settings the provider could not work with`() {
        fun refusal(settings: AssistantSettings) =
            app.configureAssistant.execute(ConfigureAssistant(settings)).shouldFail()

        refusal(ollama.copy(baseUrl = "localhost:11434")) shouldBe
            ConfigureAssistantError.InvalidBaseUrl("localhost:11434")
        refusal(ollama.copy(model = " ")) shouldBe ConfigureAssistantError.ModelRequired
        refusal(ollama.copy(provider = ANTHROPIC, baseUrl = "https://api.anthropic.com")) shouldBe
            ConfigureAssistantError.ApiKeyRequired(ANTHROPIC)
        app.assistantSettings.load() shouldBe AssistantSettings.NONE
    }

    @Test
    fun `sends a key over plain http only to this computer`() {
        val remote = ollama.copy(baseUrl = "http://models.example.com/v1", apiKey = "sk-secret")

        app.configureAssistant.execute(ConfigureAssistant(remote)).shouldFail() shouldBe
            ConfigureAssistantError.KeyOverPlainHttp
        app.configureAssistant.execute(ConfigureAssistant(ollama.copy(apiKey = "local"))).shouldSucceed()
        app.configureAssistant
            .execute(ConfigureAssistant(ollama.copy(baseUrl = "http://127.0.0.1:1234/v1", apiKey = "local")))
            .shouldSucceed()
    }

    @Test
    fun `an address cannot pass for this computer, nor hold credentials`() {
        listOf(
            "http://localhost:x@evil.example/v1",
            "https://user:secret@api.example.com/v1",
            "https://secret@example.com",
        ).forEach { address ->
            val settings = AssistantSettings(OPENAI_COMPATIBLE, address, "model", "sk-KEY")

            app.configureAssistant.execute(ConfigureAssistant(settings)).shouldFail()

            app.auditLog
                .findAll()
                .last()
                .toString() shouldNotContain "secret"
        }
        app.assistantSettings.load().isConfigured shouldBe false
    }
}
