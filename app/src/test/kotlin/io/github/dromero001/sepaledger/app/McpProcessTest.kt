package io.github.dromero001.sepaledger.app

import io.github.dromero001.sepaledger.app.wiring.AppContainer
import io.github.dromero001.sepaledger.application.CreateTransfer
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.mcp.McpTestClient
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldEndWith
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.io.path.readText

/**
 * The real program started with `--mcp`, in its own process, driven over its standard input and output with
 * JSON-RPC, while this test plays the desktop application on the same database file at the same time (ADR 12).
 */
@Timeout(120, unit = TimeUnit.SECONDS)
class McpProcessTest {
    @TempDir
    lateinit var folder: Path

    private val processes = mutableListOf<Process>()

    /** Ends each server and waits for it, since Windows keeps its files until the process is gone. */
    @AfterEach
    fun stopServers() {
        processes.forEach { process ->
            process.outputStream.close()
            if (!process.waitFor(STOP_SECONDS, TimeUnit.SECONDS)) process.destroyForcibly().waitFor()
        }
    }

    private fun startServer(database: Path): Process {
        val java =
            ProcessHandle
                .current()
                .info()
                .command()
                .orElse("java")
        return ProcessBuilder(
            java,
            "--enable-native-access=ALL-UNNAMED",
            "-Djava.awt.headless=true",
            "-cp",
            System.getProperty("java.class.path"),
            "io.github.dromero001.sepaledger.app.MainKt",
            "--mcp",
            "--database",
            database.toString(),
        ).redirectError(folder.resolve("server-stderr.txt").toFile())
            .start()
            .also { processes += it }
    }

    @Test
    fun `serves over stdio while the desktop application writes to the same database`() {
        val database = folder.resolve("ledger.db")
        val desktop = AppContainer.open(database).services
        desktop.demoData.load().shouldSucceed()
        val debtor =
            desktop.listAccounts
                .execute()
                .first()
                .account
        val creditor = desktop.listCounterparties.execute().first()
        val server = startServer(database)
        val client = McpTestClient(server.outputStream, server.inputStream)
        client.initialize(clientName = "Concurrency test", clientVersion = "1")

        val desktopWrites =
            thread {
                repeat(DRAFTS) { n ->
                    desktop.createTransfer
                        .execute(
                            CreateTransfer(
                                idempotencyKey = IdempotencyKey.parse("desktop-$n").shouldSucceed(),
                                debtorAccountId = debtor.id,
                                creditorId = creditor.id,
                                amount = Money.parse("10.00", EUR).shouldSucceed(),
                                endToEndId = null,
                                remittanceInformation = null,
                                requestedExecutionDate = LocalDate.now(ZoneOffset.UTC).plusDays(1),
                            ),
                        ).shouldSucceed()
                }
            }
        val answers =
            (0 until DRAFTS).map { n ->
                client.callTool(
                    "create_draft_transfer",
                    """{"idempotency_key": "mcp-$n", "debtor_account_id": "${debtor.id}",
                        "creditor_id": "${creditor.id}", "amount": "20.00"}""",
                )
            }
        desktopWrites.join()

        answers.filter { it.containsKey("isError") } shouldBe emptyList()
        val keys = desktop.listTransfers.execute().map { it.transfer.idempotencyKey.value }
        keys shouldContainAll (0 until DRAFTS).flatMap { listOf("desktop-$it", "mcp-$it") }
        val byMcp = desktop.listAuditRecords.execute().filter { it.user.endsWith("via MCP client Concurrency test 1") }
        byMcp shouldHaveSize DRAFTS
        client
            .callTool("get_transfer", """{"transfer_id": "${desktop.listTransfers.execute().first().transfer.id}"}""")
            .getValue("structuredContent")
            .jsonObject
            .getValue("journal_entries")
            .jsonArray shouldHaveSize 0
    }

    @Test
    fun `writes nothing but JSON-RPC to standard output, and ends when the client closes its input`() {
        val server = startServer(folder.resolve("ledger.db"))
        val client = McpTestClient(server.outputStream, server.inputStream)

        val result = client.initialize()
        client.request("tools/list")
        client.callTool("list_accounts")
        client.close()

        server.waitFor(30, TimeUnit.SECONDS) shouldBe true
        server.exitValue() shouldBe 0
        result
            .getValue("serverInfo")
            .jsonObject
            .getValue("name")
            .jsonPrimitive.content shouldBe "sepa-ledger"
        client.linesRead.forEach { it shouldEndWith "}" }
        server.inputStream.readAllBytes().size shouldBe 0
    }

    @Test
    fun `writes nothing to standard error during a session`() {
        val server = startServer(folder.resolve("ledger.db"))
        val client = McpTestClient(server.outputStream, server.inputStream)

        client.initialize()
        client.callTool("list_accounts")
        client.close()

        server.waitFor(30, TimeUnit.SECONDS) shouldBe true
        folder.resolve("server-stderr.txt").readText() shouldBe ""
    }

    @Test
    fun `carries no HTTP server, which the stdio transport does not use`() {
        shouldThrow<ClassNotFoundException> { Class.forName("io.ktor.server.application.Application") }
    }

    private companion object {
        const val DRAFTS = 20
        const val STOP_SECONDS = 10L
    }
}
