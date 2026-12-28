package io.github.dromero001.sepaledger.application.port

/** The kinds of model the assistant can talk to. */
enum class AssistantProvider(
    val label: String,
) {
    /** No assistant: the application works fully without one, and the assistant's features are hidden. */
    NONE("None"),

    /** Any server with the OpenAI Chat Completions API: OpenAI, Mistral, Groq, OpenRouter, Ollama, LM Studio... */
    OPENAI_COMPATIBLE("OpenAI-compatible"),

    /** The Anthropic Messages API. */
    ANTHROPIC("Anthropic"),
}

/**
 * Which model the assistant uses and how to reach it. The API key is a secret: it is kept out of the ledger, and
 * [toString] (which the audit log and the logs use) only says whether there is one.
 */
data class AssistantSettings(
    val provider: AssistantProvider,
    val baseUrl: String,
    val model: String,
    val apiKey: String,
) {
    val isConfigured: Boolean get() = provider != AssistantProvider.NONE

    override fun toString(): String =
        "AssistantSettings(provider=$provider, baseUrl=${withoutCredentials(baseUrl)}, model=$model, " +
            "apiKey=${if (apiKey.isBlank()) "none" else "set"})"

    companion object {
        private val credentials = Regex("//[^/]*@")

        /** An address as it may be shown and recorded: whatever comes before an `@` could be a password. */
        fun withoutCredentials(address: String): String = address.replace(credentials, "//***@")

        val NONE = AssistantSettings(AssistantProvider.NONE, baseUrl = "", model = "", apiKey = "")
    }
}

/** Reads the assistant settings; what the screens and the model adapters need. */
fun interface AssistantSettingsSource {
    fun load(): AssistantSettings
}

/** Keeps the assistant settings outside the ledger. Only the use case that configures the assistant saves them. */
interface AssistantSettingsStore : AssistantSettingsSource {
    fun save(settings: AssistantSettings)
}
