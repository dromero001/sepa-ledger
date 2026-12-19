package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.github.dromero001.sepaledger.application.port.AssistantSettingsStore
import io.github.dromero001.sepaledger.application.port.LanguageModel
import io.github.dromero001.sepaledger.application.port.ModelError
import io.github.dromero001.sepaledger.application.port.Prompt
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.success

/** A language model that answers what the test tells it to, and remembers every prompt it was sent. */
class FakeLanguageModel : LanguageModel {
    var answer: Outcome<ModelError, String> = success("A suggestion from the fake model.")
    var fields: Outcome<ModelError, Map<String, String>> = success(emptyMap())
    val prompts = mutableListOf<Prompt>()
    val requestedFields = mutableListOf<List<String>>()

    /** Runs on every call, so that a test can look at the state of the application while the model is asked. */
    var onCall: () -> Unit = {}

    override fun answer(prompt: Prompt): Outcome<ModelError, String> {
        onCall()
        prompts += prompt
        return answer
    }

    override fun fill(
        prompt: Prompt,
        fields: List<String>,
    ): Outcome<ModelError, Map<String, String>> {
        onCall()
        prompts += prompt
        requestedFields += fields
        return this.fields
    }
}

class InMemoryAssistantSettingsStore(
    var settings: AssistantSettings = AssistantSettings.NONE,
) : AssistantSettingsStore {
    override fun load(): AssistantSettings = settings

    override fun save(settings: AssistantSettings) {
        this.settings = settings
    }
}
