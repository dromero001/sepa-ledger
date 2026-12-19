package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus

/** A transfer together with the parties it names, ready to be shown. */
data class TransferOverview(
    val transfer: Transfer,
    val debtor: OwnAccount,
    val creditor: Counterparty,
)

/** Lists the transfers in some statuses (all of them by default), the newest first. */
class ListTransfersQuery(
    private val transactions: TransactionRunner,
    private val accounts: AccountRepository,
    private val counterparties: CounterpartyRepository,
    private val transfers: TransferRepository,
) {
    fun execute(statuses: Set<TransferStatus> = TransferStatus.entries.toSet()): List<TransferOverview> =
        transactions.inTransaction {
            val debtors = accounts.findAll().associateBy { it.id }
            val creditors = counterparties.findAll().associateBy { it.id }
            transfers
                .findAll()
                .filter { it.status in statuses }
                .asReversed()
                .map { transfer ->
                    TransferOverview(
                        transfer = transfer,
                        debtor = checkNotNull(debtors[transfer.details.debtorAccountId]) { "Unknown debtor" },
                        creditor = checkNotNull(creditors[transfer.details.creditorId]) { "Unknown creditor" },
                    )
                }
        }
}
