package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AssistantProvider
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.github.dromero001.sepaledger.application.port.AssistantSettingsStore
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.success

/** Chooses the assistant's provider and model, or turns the assistant off. Its `toString` never shows the key. */
data class ConfigureAssistant(
    val settings: AssistantSettings,
)

sealed interface ConfigureAssistantError : DomainError {
    data class InvalidBaseUrl(
        val baseUrl: String,
    ) : ConfigureAssistantError {
        override val message =
            "'$baseUrl' is not a base URL: write it with http:// or https://, like http://localhost:11434/v1"
    }

    data object ModelRequired : ConfigureAssistantError {
        override val message = "Enter the name of the model, as the provider spells it"
    }

    data class ApiKeyRequired(
        val provider: AssistantProvider,
    ) : ConfigureAssistantError {
        override val message = "${provider.label} needs an API key"
    }

    data object KeyOverPlainHttp : ConfigureAssistantError {
        override val message = "An API key is sent only over https, or over http to this computer (localhost)"
    }
}

/**
 * Saves the assistant settings, outside the ledger, after checking that a provider could work with them. The change is
 * recorded in the audit log, without the key.
 */
class ConfigureAssistantUseCase(
    private val store: AssistantSettingsStore,
    private val commands: CommandExecutor,
) {
    fun execute(command: ConfigureAssistant): Outcome<ConfigureAssistantError, AssistantSettings> =
        commands.execute(command, describe = ::summary) {
            val settings = tidy(command.settings)
            check(settings)?.let { failure(it) } ?: success(settings.also(store::save))
        }

    private fun tidy(settings: AssistantSettings) =
        settings.copy(
            baseUrl = settings.baseUrl.trim().removeSuffix("/"),
            model = settings.model.trim(),
            apiKey = settings.apiKey.trim(),
        )

    private fun check(settings: AssistantSettings): ConfigureAssistantError? =
        when {
            !settings.isConfigured -> {
                null
            }

            !webAddress.matches(settings.baseUrl) -> {
                ConfigureAssistantError.InvalidBaseUrl(settings.baseUrl.trim())
            }

            settings.model.isEmpty() -> {
                ConfigureAssistantError.ModelRequired
            }

            settings.provider == AssistantProvider.ANTHROPIC && settings.apiKey.isEmpty() -> {
                ConfigureAssistantError.ApiKeyRequired(settings.provider)
            }

            settings.apiKey.isNotEmpty() && plainHttpToAnotherComputer(settings.baseUrl) -> {
                ConfigureAssistantError.KeyOverPlainHttp
            }

            else -> {
                null
            }
        }

    private fun plainHttpToAnotherComputer(baseUrl: String): Boolean {
        val host = plainHttp.find(baseUrl)?.groupValues?.get(1) ?: return false
        return host.lowercase() !in localHosts
    }

    private fun summary(settings: AssistantSettings): String =
        if (settings.isConfigured) {
            "Assistant set to ${settings.provider.label} at ${settings.baseUrl}, model ${settings.model}, " +
                if (settings.apiKey.isEmpty()) "without an API key" else "with an API key"
        } else {
            "Assistant turned off"
        }

    private companion object {
        val webAddress = Regex("""https?://[^\s/?#]+(/\S*)?""", RegexOption.IGNORE_CASE)
        val plainHttp = Regex("""^http://(\[[^]]+]|[^:/]+)""", RegexOption.IGNORE_CASE)
        val localHosts = setOf("localhost", "127.0.0.1", "[::1]")
    }
}
