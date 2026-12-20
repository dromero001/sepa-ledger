package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.application.FixedCurrentUser
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.github.dromero001.sepaledger.mcp.McpTestClient
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** The MCP server wired to the real adapters, on the same SQLite file the desktop application uses. */
@Timeout(60, unit = TimeUnit.SECONDS)
class McpLauncherTest {
    @TempDir
    lateinit var folder: Path

    @Test
    fun `serves the desktop application's ledger and audits a draft with the MCP client as the actor`() {
        val database = folder.resolve("ledger.db")
        val desktop = AppContainer.open(database).services
        desktop.demoData.load().shouldSucceed()
        val debtor =
            desktop.listAccounts
                .execute()
                .first()
                .account
        val creditor = desktop.listCounterparties.execute().first()
        val clientOut = PipedOutputStream()
        val serverOut = PipedOutputStream()
        val serverIn = PipedInputStream(clientOut, PIPE_SIZE)
        val clientIn = PipedInputStream(serverOut, PIPE_SIZE)
        val server =
            thread {
                serverOut.use {
                    McpLauncher.serve(database, serverIn, it, osUser = FixedCurrentUser("david"))
                }
            }

        McpTestClient(clientOut, clientIn).use { client ->
            client.initialize(clientName = "Inspector", clientVersion = "0.9")
            client
                .callTool("list_accounts")
                .getValue("structuredContent")
                .jsonObject
                .getValue("accounts")
                .jsonArray shouldHaveSize 2
            client.callTool(
                "create_draft_transfer",
                """{"idempotency_key": "mcp-1", "debtor_account_id": "${debtor.id}",
                    "creditor_id": "${creditor.id}", "amount": "75.00"}""",
            )
        }
        server.join()

        desktop.listTransfers
            .execute(
                setOf(TransferStatus.DRAFT),
            ).map { it.transfer.idempotencyKey.value } shouldContain
            "mcp-1"
        desktop.listAuditRecords
            .execute()
            .first()
            .user shouldBe "david via MCP client Inspector 0.9"
    }

    private companion object {
        const val PIPE_SIZE = 1 shl 20
    }
}
