package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.FixedCurrentUser
import io.github.dromero001.sepaledger.application.TestApplication
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import java.util.concurrent.TimeUnit

@Timeout(30, unit = TimeUnit.SECONDS)
class McpSelfCheckTest {
    @Test
    fun `finds nothing wrong with a server that lists its tools and answers a read`() {
        val actor = McpClientUser(FixedCurrentUser("david"))
        val app = TestApplication(currentUser = actor)
        app.givenAccount()

        McpSelfCheck
            .run { input, output ->
                LedgerMcpServer(
                    LedgerTools(app.mcpServices()),
                    actor,
                ).serve(input, output)
            }.shouldBeEmpty()
    }

    @Test
    fun `reports a server whose answer cannot be read`() {
        val problems =
            McpSelfCheck.run { input, output ->
                input.bufferedReader().readLine()
                output.write("not json\n".toByteArray())
                output.flush()
            }

        problems.single() shouldStartWith "MCP server: "
    }

    @Test
    fun `reports a server that stops without answering`() {
        McpSelfCheck.run { _, _ -> } shouldContain "MCP server: it closed its output without answering"
    }
}
