package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.ledger.JournalEntryId
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.time.Instant
import java.util.Currency

/** The movements of one own account, oldest first, as a bank statement shows them. */
data class AccountStatement(
    val account: OwnAccount,
    val lines: List<StatementLine>,
) {
    val closingBalance: Money get() = lines.lastOrNull()?.runningBalance ?: Money.zero(account.currency)
}

/** What one journal entry did to the account: positive amounts came in, negative ones went out. */
data class StatementLine(
    val entryId: JournalEntryId,
    val bookedAt: Instant,
    val description: String,
    val amount: Money,
    /** The balance of the account right after this entry. */
    val runningBalance: Money,
    /** The transfer that caused the entry, if any. */
    val transferId: TransferId?,
)

data class AccountNotFound(
    val id: AccountId,
) : DomainError {
    override val message = "There is no own account $id"
}

/** The statement of an own account: its postings with the running balance, derived from the append-only journal. */
class AccountStatementQuery(
    private val transactions: TransactionRunner,
    private val accounts: AccountRepository,
    private val ledger: LedgerRepository,
) {
    fun execute(accountId: AccountId): Outcome<AccountNotFound, AccountStatement> =
        transactions.inTransaction {
            val account = accounts.findById(accountId) ?: return@inTransaction failure(AccountNotFound(accountId))
            val ledgerAccount = LedgerAccount.Own(account.id)
            var balance = Money.zero(account.currency)
            val lines =
                ledger.entriesFor(ledgerAccount).map { entry ->
                    val amount = entry.amountFor(ledgerAccount, account.currency)
                    balance = (balance plus amount).getOrThrow()
                    StatementLine(entry.id, entry.bookedAt, entry.description, amount, balance, entry.transferId)
                }
            success(AccountStatement(account, lines))
        }

    /** The sum of the entry's postings to [account]. */
    private fun JournalEntry.amountFor(
        account: LedgerAccount,
        currency: Currency,
    ): Money =
        postings
            .filter { it.account == account }
            .fold(Money.zero(currency)) { total, posting -> (total plus posting.amount).getOrThrow() }
}
