package io.github.dromero001.sepaledger.app.ui.assistant

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.app.ui.common.Notices
import io.github.dromero001.sepaledger.app.ui.common.ViewModel
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.application.ConfigureAssistant
import io.github.dromero001.sepaledger.application.port.AssistantProvider
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AssistantSettingsState(
    /** What the user is editing. */
    val form: AssistantSettings = AssistantSettings.NONE,
    /** What is in use now. */
    val saved: AssistantSettings = AssistantSettings.NONE,
    val loaded: Boolean = false,
)

/** The assistant screen: chooses the provider, base URL, model and key, or no assistant at all. */
class AssistantSettingsViewModel(
    private val services: LedgerServices,
    worker: Worker,
    notices: Notices,
) : ViewModel(worker, notices) {
    private val mutableState = MutableStateFlow(AssistantSettingsState())
    val state: StateFlow<AssistantSettingsState> = mutableState.asStateFlow()

    fun refresh() =
        perform {
            val saved = services.assistantSettings.load()
            mutableState.value = AssistantSettingsState(form = saved, saved = saved, loaded = true)
        }

    fun edit(change: (AssistantSettings) -> AssistantSettings) = mutableState.update { it.copy(form = change(it.form)) }

    /** Chooses a provider; a base URL left empty or at another provider's usual one becomes this provider's. */
    fun choose(provider: AssistantProvider) =
        edit { form ->
            val keepUrl = form.baseUrl.isNotBlank() && form.baseUrl !in usualBaseUrls.values
            form.copy(
                provider = provider,
                baseUrl =
                    if (keepUrl) {
                        form.baseUrl
                    } else {
                        usualBaseUrls[provider]
                            ?: form.baseUrl
                    },
            )
        }

    fun save() {
        val form = mutableState.value.form
        perform {
            val saved =
                services.configureAssistant.execute(ConfigureAssistant(form)).report { settings ->
                    if (settings.isConfigured) {
                        "Assistant saved: ${settings.provider.label} at ${settings.baseUrl}, model ${settings.model}"
                    } else {
                        "Assistant turned off"
                    }
                }
            if (saved != null) mutableState.update { it.copy(form = saved, saved = saved) }
        }
    }

    companion object {
        /** Where each kind of provider usually listens: Ollama on this computer, and Anthropic's API. */
        val usualBaseUrls =
            mapOf(
                AssistantProvider.OPENAI_COMPATIBLE to "http://localhost:11434/v1",
                AssistantProvider.ANTHROPIC to "https://api.anthropic.com",
            )
    }
}
