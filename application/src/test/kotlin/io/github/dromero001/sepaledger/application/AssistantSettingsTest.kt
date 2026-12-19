package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AssistantProvider
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.github.dromero001.sepaledger.application.port.ModelError
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test

class AssistantSettingsTest {
    @Test
    fun `never shows the API key when written out, as the audit log and the logs do`() {
        val settings = AssistantSettings(AssistantProvider.ANTHROPIC, "https://api.anthropic.com", "a-model", "sk-123")

        settings.toString() shouldNotContain "sk-123"
        settings.toString() shouldBe
            "AssistantSettings(provider=ANTHROPIC, baseUrl=https://api.anthropic.com, model=a-model, apiKey=set)"
        settings.copy(apiKey = "").toString() shouldBe
            "AssistantSettings(provider=ANTHROPIC, baseUrl=https://api.anthropic.com, model=a-model, apiKey=none)"
    }

    @Test
    fun `no assistant is configured until a provider is chosen`() {
        AssistantSettings.NONE.isConfigured shouldBe false
        AssistantSettings.NONE.copy(provider = AssistantProvider.OPENAI_COMPATIBLE).isConfigured shouldBe true
    }

    @Test
    fun `says how long to wait when the provider limits the requests`() {
        ModelError.RateLimited(retryAfterSeconds = 20).message shouldBe
            "The provider is limiting requests: try again in 20 seconds"
        ModelError.RateLimited(retryAfterSeconds = null).message shouldBe
            "The provider is limiting requests: try again later"
    }
}
