package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.BankStatementReader
import io.github.dromero001.sepaledger.application.port.BankStatementRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.success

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
    private val statements: BankStatementRepository,
    private val reconciler: StatementReconciler,
) {
    fun execute(
        accountId: AccountId,
        statementId: BankStatementId,
    ): Outcome<BankStatementNotFound, BankStatementReconciliation> {
        val stored =
            transactions.inTransaction { statements.find(accountId, statementId) }
                ?: return failure(BankStatementNotFound(accountId, statementId))
        // Read and checked against the schema outside the transactions, which in SQLite hold the write lock.
        val statement = reader.readStored(stored)
        return transactions.inTransaction {
            val account = checkNotNull(accounts.findById(accountId)) { "Unknown account" }
            success(BankStatementReconciliation(stored.summary, account, reconciler.proposals(statement, account)))
        }
    }
}

/** The statement in a file that was read when it was imported: that it cannot be read now is a bug, not a refusal. */
internal fun BankStatementReader.readStored(stored: StoredBankStatement): BankStatement =
    read(stored.document.bytes).getOrElse {
        throw IllegalStateException("Stored statement ${stored.statementId} cannot be read: ${it.reason}")
    }
