package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.BankStatementReader
import io.github.dromero001.sepaledger.application.port.BankStatementRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.SettlementRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.Reconciliation
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId

/** An imported bank statement with the account it reports on. */
data class BankStatementOverview(
    val statement: BankStatementSummary,
    val account: OwnAccount,
)

data class BankStatementNotFound(
    val accountId: AccountId,
    val statementId: BankStatementId,
) : DomainError {
    override val message = "There is no imported statement $statementId of account $accountId"
}

/** Lists the imported bank statements, the newest first. */
class ListBankStatementsQuery(
    private val transactions: TransactionRunner,
    private val accounts: AccountRepository,
    private val statements: BankStatementRepository,
) {
    fun execute(): List<BankStatementOverview> =
        transactions.inTransaction {
            val byId = accounts.findAll().associateBy { it.id }
            statements.findAll().asReversed().map { statement ->
                BankStatementOverview(statement, checkNotNull(byId[statement.accountId]) { "Unknown account" })
            }
        }
}

/**
 * Reconciles an imported bank statement with the transfers as they are now: proposals are derived each time, never
 * stored, so a transfer settled since the import reads as already settled.
 */
class ReconcileBankStatementQuery(
    private val transactions: TransactionRunner,
    private val reader: BankStatementReader,
    private val accounts: AccountRepository,
    private val counterparties: CounterpartyRepository,
    private val transfers: TransferRepository,
    private val statements: BankStatementRepository,
    private val settlements: SettlementRepository,
) {
    fun execute(
        accountId: AccountId,
        statementId: BankStatementId,
    ): Outcome<BankStatementNotFound, BankStatementReconciliation> {
        val ledger =
            transactions.inTransaction {
                statements.find(accountId, statementId)?.let { stored ->
                    val account = checkNotNull(accounts.findById(accountId)) { "Unknown account" }
                    LedgerSnapshot(
                        stored,
                        account,
                        transfers.findAll(),
                        counterparties.findAll(),
                        settlements.findAll(),
                    )
                }
            } ?: return failure(BankStatementNotFound(accountId, statementId))
        // Read and checked against the schema outside the transaction, which in SQLite holds the write lock.
        val statement =
            reader.read(ledger.stored.document.bytes).getOrElse {
                throw IllegalStateException("Stored statement $statementId cannot be read: ${it.reason}")
            }
        return success(
            reconciliationOf(
                statement,
                ledger.stored,
                ledger.account,
                ledger.transfers,
                ledger.counterparties,
                ledger.settledFrom,
            ),
        )
    }

    private class LedgerSnapshot(
        val stored: StoredBankStatement,
        val account: OwnAccount,
        val transfers: List<Transfer>,
        val counterparties: List<Counterparty>,
        val settledFrom: Map<TransferId, BankEntryReference>,
    )
}

/** What reconciliation proposes for [statement], as stored in [stored], against the transfers as they are now. */
internal fun reconciliationOf(
    statement: BankStatement,
    stored: StoredBankStatement,
    account: OwnAccount,
    transfers: List<Transfer>,
    counterparties: List<Counterparty>,
    settledFrom: Map<TransferId, BankEntryReference>,
    alreadyImported: Boolean = false,
) = BankStatementReconciliation(
    statement = stored.summary,
    account = account,
    proposals = Reconciliation.reconcile(statement, account, transfers, counterparties, settledFrom),
    alreadyImported = alreadyImported,
)
