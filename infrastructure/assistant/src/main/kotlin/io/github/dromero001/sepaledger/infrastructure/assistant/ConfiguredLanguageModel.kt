package io.github.dromero001.sepaledger.infrastructure.assistant

import io.github.dromero001.sepaledger.application.port.AssistantProvider
import io.github.dromero001.sepaledger.application.port.AssistantSettingsSource
import io.github.dromero001.sepaledger.application.port.LanguageModel
import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.application.port.Prompt
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import java.time.Duration

/**
 * The model of the current settings, read on every request, so that a change in the settings applies at once. With
 * no provider it answers [ModelError.NotConfigured] and sends nothing anywhere.
 */
class ConfiguredLanguageModel(
    private val settings: AssistantSettingsSource,
    private val timeout: Duration = DEFAULT_MODEL_TIMEOUT,
) : LanguageModel {
    override fun answer(prompt: Prompt): Outcome<ModelError, String> =
        current()?.answer(prompt) ?: failure(ModelError.NotConfigured)

    override fun fill(
        prompt: Prompt,
        fields: List<String>,
    ): Outcome<ModelError, Map<String, String>> = current()?.fill(prompt, fields) ?: failure(ModelError.NotConfigured)

    private fun current(): LanguageModel? {
        val current = settings.load()
        return when (current.provider) {
            AssistantProvider.NONE -> {
                null
            }

            AssistantProvider.OPENAI_COMPATIBLE -> {
                OpenAiCompatibleModel(current.baseUrl, current.model, current.apiKey, timeout)
            }

            AssistantProvider.ANTHROPIC -> {
                AnthropicModel(current.baseUrl, current.model, current.apiKey, timeout)
            }
        }
    }
}
