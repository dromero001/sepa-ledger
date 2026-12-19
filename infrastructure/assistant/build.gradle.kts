plugins {
    id("sepaledger.kotlin-conventions")
}

// The assistant's language model adapters: the OpenAI Chat Completions API (which OpenAI, Mistral, Groq, OpenRouter,
// Ollama and LM Studio all offer) and the Anthropic Messages API, over the JDK's HttpClient; no vendor SDK.
// Also the file that keeps the assistant settings outside the ledger.
dependencies {
    api(project(":application"))
    implementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(project(":application")))
}
