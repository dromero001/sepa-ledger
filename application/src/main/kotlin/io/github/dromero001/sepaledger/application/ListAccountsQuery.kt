package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.money.Money

/** An own account with its balance, which already excludes the funds reserved for transfers in flight. */
data class AccountOverview(
    val account: OwnAccount,
    val balance: Money,
)

/** Lists our own accounts with their balances, in the order they were opened. */
class ListAccountsQuery(
    private val transactions: TransactionRunner,
    private val accounts: AccountRepository,
    private val ledger: LedgerRepository,
) {
    fun execute(): List<AccountOverview> =
        transactions.inTransaction {
            accounts.findAll().map { account ->
                AccountOverview(account, ledger.balanceOf(LedgerAccount.Own(account.id), account.currency))
            }
        }
}
