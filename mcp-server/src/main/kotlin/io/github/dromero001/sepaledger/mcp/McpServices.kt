package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.AccountStatementQuery
import io.github.dromero001.sepaledger.application.CreateTransferUseCase
import io.github.dromero001.sepaledger.application.FindTransferQuery
import io.github.dromero001.sepaledger.application.ListAccountsQuery
import io.github.dromero001.sepaledger.application.ListBankStatementsQuery
import io.github.dromero001.sepaledger.application.ListCounterpartiesQuery
import io.github.dromero001.sepaledger.application.ListTransfersQuery
import io.github.dromero001.sepaledger.application.ReconcileBankStatementQuery
import java.time.Clock

/**
 * What the MCP server may use of the application: queries, and the one command that moves no money. The use cases
 * that submit, export, deliver, settle or reject transfers are not here, so no tool can reach them (ADR 12).
 */
class McpServices(
    val listAccounts: ListAccountsQuery,
    val accountStatement: AccountStatementQuery,
    val listCounterparties: ListCounterpartiesQuery,
    val listTransfers: ListTransfersQuery,
    val findTransfer: FindTransferQuery,
    val listBankStatements: ListBankStatementsQuery,
    /** Proposes only: settling a match stays a person's click in the desktop application (ADR 13). */
    val reconcileBankStatement: ReconcileBankStatementQuery,
    /** Creates drafts only: a draft reserves nothing until a person submits it in the desktop application. */
    val createTransfer: CreateTransferUseCase,
    /** Today's date for a draft without a requested execution date. */
    val clock: Clock,
)
