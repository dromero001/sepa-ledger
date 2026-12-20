plugins {
    id("sepaledger.kotlin-conventions")
    `java-test-fixtures`
}

// The MCP server: a driving adapter that offers the application's queries, and the creation of draft transfers, to
// any Model Context Protocol client over stdio (ADR 12). It depends on the application only; the app wires it.
// Its test fixtures hold a small JSON-RPC client that drives a server over its standard input and output.
dependencies {
    api(project(":application"))
    implementation(libs.mcp.kotlin.sdk.server) {
        // Ktor serves the SDK's HTTP, SSE and WebSocket transports; the stdio transport used here needs none of it.
        exclude(group = "io.ktor")
    }
    runtimeOnly(libs.slf4j.nop)
    implementation(libs.kotlinx.serialization.json)

    testFixturesImplementation(libs.kotlinx.serialization.json)

    testImplementation(testFixtures(project(":application")))
    testImplementation(testFixtures(project(":domain")))
}

val mcpServerVersion = project.version.toString()

tasks.jar {
    // The version the server reports to its clients when it is packaged.
    manifest { attributes("Implementation-Version" to mcpServerVersion) }
}
