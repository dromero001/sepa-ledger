package io.github.dromero001.sepaledger.app.ui.assistant

import io.github.dromero001.sepaledger.app.ViewModelTest
import io.github.dromero001.sepaledger.application.port.AssistantProvider
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class AssistantSettingsViewModelTest : ViewModelTest() {
    private val viewModel = AssistantSettingsViewModel(services, worker, notices)
    private val form get() = viewModel.state.value.form

    @Test
    fun `shows that no assistant is configured at first`() {
        viewModel.refresh()

        form.provider shouldBe AssistantProvider.NONE
        viewModel.state.value.saved.isConfigured shouldBe false
    }

    @Test
    fun `suggests the usual base URL of a provider, but never a model`() {
        viewModel.refresh()

        viewModel.choose(AssistantProvider.OPENAI_COMPATIBLE)
        form.baseUrl shouldBe "http://localhost:11434/v1"
        viewModel.choose(AssistantProvider.ANTHROPIC)
        form.baseUrl shouldBe "https://api.anthropic.com"
        form.model shouldBe ""

        viewModel.edit { it.copy(baseUrl = "https://openrouter.ai/api/v1") }
        viewModel.choose(AssistantProvider.OPENAI_COMPATIBLE)
        form.baseUrl shouldBe "https://openrouter.ai/api/v1"
    }

    @Test
    fun `saves the settings through the use case`() {
        viewModel.refresh()
        viewModel.choose(AssistantProvider.OPENAI_COMPATIBLE)
        viewModel.edit { it.copy(model = "llama3.2") }

        viewModel.save()

        app.assistantSettings.load() shouldBe
            AssistantSettings(AssistantProvider.OPENAI_COMPATIBLE, "http://localhost:11434/v1", "llama3.2", "")
        viewModel.state.value.saved.isConfigured shouldBe true
        lastNotice shouldBe "Assistant saved: OpenAI-compatible at http://localhost:11434/v1, model llama3.2"
    }

    @Test
    fun `shows why settings were refused, and keeps the earlier ones`() {
        viewModel.refresh()
        viewModel.choose(AssistantProvider.ANTHROPIC)
        viewModel.edit { it.copy(model = "a-model") }

        viewModel.save()

        lastNoticeIsError shouldBe true
        lastNotice shouldBe "Anthropic needs an API key"
        app.assistantSettings.load() shouldBe AssistantSettings.NONE
    }

    @Test
    fun `loads the saved settings, and turns the assistant off`() {
        app.assistantSettings.settings =
            AssistantSettings(AssistantProvider.ANTHROPIC, "https://api.anthropic.com", "a-model", "sk-ant")
        viewModel.refresh()
        form.apiKey shouldBe "sk-ant"

        viewModel.choose(AssistantProvider.NONE)
        viewModel.save()

        app.assistantSettings.load().isConfigured shouldBe false
        lastNotice shouldBe "Assistant turned off"
    }
}
