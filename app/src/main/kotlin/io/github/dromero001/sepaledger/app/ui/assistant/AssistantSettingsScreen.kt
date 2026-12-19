package io.github.dromero001.sepaledger.app.ui.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.dromero001.sepaledger.app.ui.common.FormField
import io.github.dromero001.sepaledger.app.ui.common.ScreenHeader
import io.github.dromero001.sepaledger.application.port.AssistantProvider

@Composable
fun AssistantSettingsScreen(viewModel: AssistantSettingsViewModel) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(viewModel) { viewModel.refresh() }
    val form = state.form

    Column {
        ScreenHeader(
            "Assistant",
            "Optional. A language model of your choice can explain rejections and read invoices; it never changes " +
                "anything, and nothing is sent anywhere until you choose a provider.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Card(
                Modifier.widthIn(max = 760.dp).weight(1f, fill = false),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Provider", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    AssistantProvider.entries.forEach { provider ->
                        ProviderOption(provider, selected = form.provider == provider) { viewModel.choose(provider) }
                    }
                    if (form.isConfigured) {
                        FormField(
                            "Base URL",
                            form.baseUrl,
                            { v -> viewModel.edit { it.copy(baseUrl = v) } },
                            error = null,
                            tag = "assistant-base-url",
                            supportingText = baseUrlHint(form.provider),
                        )
                        FormField(
                            "Model",
                            form.model,
                            { v -> viewModel.edit { it.copy(model = v) } },
                            error = null,
                            tag = "assistant-model",
                            supportingText = "The model's name exactly as the provider spells it",
                        )
                        ApiKeyField(state, viewModel)
                    }
                    Row(Modifier.padding(top = 12.dp)) {
                        Button(
                            onClick = viewModel::save,
                            modifier = Modifier.testTag("save-assistant"),
                        ) { Text("Save") }
                    }
                }
            }
            WhatIsSent(Modifier.widthIn(max = 380.dp))
        }
    }
}

@Composable
private fun ProviderOption(
    provider: AssistantProvider,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onSelect).testTag("provider-${provider.name}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column {
            Text(provider.label, style = MaterialTheme.typography.bodyLarge)
            Text(
                providerHint(provider),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun WhatIsSent(modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("What is sent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            listOf(
                "Explain a rejection: the reason code, the amount, the execution date, the country of the " +
                    "counterparty's bank and which details were given. Never names, IBANs or remittance information.",
                "Fill in from an invoice: the text you paste, and nothing else.",
                "The answer is a suggestion. The assistant cannot create, submit or change anything; you review " +
                    "every field and confirm as usual.",
                "A model on this computer (Ollama, LM Studio) keeps everything here.",
            ).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private fun providerHint(provider: AssistantProvider): String =
    when (provider) {
        AssistantProvider.NONE -> {
            "No assistant: the application works fully without one"
        }

        AssistantProvider.OPENAI_COMPATIBLE -> {
            "The Chat Completions API: OpenAI, Mistral, Groq, OpenRouter, or a local Ollama or LM Studio"
        }

        AssistantProvider.ANTHROPIC -> {
            "The Anthropic Messages API"
        }
    }

private fun baseUrlHint(provider: AssistantProvider): String =
    when (provider) {
        AssistantProvider.ANTHROPIC -> "https://api.anthropic.com"
        else -> "Ollama http://localhost:11434/v1, LM Studio http://localhost:1234/v1, OpenAI https://api.openai.com/v1"
    }

/**
 * The API key, typed in a secure field that never shows it. The field keeps its own text, which follows the saved key
 * whenever the settings are loaded or saved, and passes every change to the view model.
 */
@Composable
private fun ApiKeyField(
    state: AssistantSettingsState,
    viewModel: AssistantSettingsViewModel,
) {
    val key = remember(state.saved) { TextFieldState(state.form.apiKey) }
    LaunchedEffect(key) {
        snapshotFlow { key.text.toString() }.collect { typed -> viewModel.edit { it.copy(apiKey = typed) } }
    }
    val required = state.form.provider == AssistantProvider.ANTHROPIC
    OutlinedSecureTextField(
        state = key,
        label = { Text(if (required) "API key" else "API key (optional)") },
        supportingText = { Text("Kept in a file only you can read, never in the ledger or the audit log") },
        modifier = Modifier.fillMaxWidth().testTag("assistant-api-key"),
    )
}
