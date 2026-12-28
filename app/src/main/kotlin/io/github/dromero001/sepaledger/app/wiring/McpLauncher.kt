package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.application.port.CurrentUser
import io.github.dromero001.sepaledger.mcp.LedgerMcpServer
import io.github.dromero001.sepaledger.mcp.LedgerTools
import io.github.dromero001.sepaledger.mcp.McpClientUser
import io.github.dromero001.sepaledger.mcp.McpServices
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Path
import java.time.Clock

/**
 * `SEPA Ledger --mcp`: the same use cases as the window, over the same database file, offered to an MCP client
 * through the MCP server adapter (ADR 12). Only the actor differs: the commands are recorded as made by the operating
 * system's user through the client.
 */
object McpLauncher {
    fun serve(
        database: Path,
        input: InputStream,
        output: OutputStream,
        clock: Clock = AppContainer.systemClock(),
        osUser: CurrentUser = OsCurrentUser(),
    ) {
        val actor = McpClientUser(osUser)
        val services = AppContainer.open(database, clock, actor).services
        LedgerMcpServer(LedgerTools(services.forMcp()), actor).serve(input, output)
    }

    /** The part of the services the MCP server may use: no command that moves money is handed over. */
    private fun LedgerServices.forMcp() =
        McpServices(
            listAccounts = listAccounts,
            accountStatement = accountStatement,
            listCounterparties = listCounterparties,
            listTransfers = listTransfers,
            findTransfer = findTransfer,
            listBankStatements = listBankStatements,
            reconcileBankStatement = reconcileBankStatement,
            createTransfer = createTransfer,
            clock = clock,
        )
}
