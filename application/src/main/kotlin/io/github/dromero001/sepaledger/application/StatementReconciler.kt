package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.PaymentMessageRepository
import io.github.dromero001.sepaledger.application.port.ReturnRepository
import io.github.dromero001.sepaledger.application.port.SettlementRepository
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.Reconciliation
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal
import io.github.dromero001.sepaledger.domain.reconciliation.TransferHistory
import java.time.Clock
import java.time.LocalDate

/**
 * Reconciles a bank statement with the ledger as it is now. Importing, showing and settling from a statement all ask
 * here, so what a person sees proposed is what the settlement checks. Used inside a transaction.
 */
class StatementReconciler(
    private val counterparties: CounterpartyRepository,
    private val transfers: TransferRepository,
    private val settlements: SettlementRepository,
    private val returns: ReturnRepository,
    private val paymentMessages: PaymentMessageRepository,
    private val clock: Clock,
) {
    fun proposals(
        statement: BankStatement,
        account: OwnAccount,
    ): List<ReconciliationProposal> {
        val all = transfers.findAll()
        val exportDays = paymentMessages.findExportTimes().mapValues { LocalDate.ofInstant(it.value, clock.zone) }
        val history =
            TransferHistory(
                settledFrom = settlements.findAll(),
                bankReferences = settlements.findBankReferences(),
                returnedFrom = returns.findAll(),
                returnReferences = returns.findBankReferences(),
                sentOn =
                    all
                        .mapNotNull { transfer -> exportDays[transfer.messageId]?.let { transfer.id to it } }
                        .toMap(),
            )
        return Reconciliation.reconcile(statement, account, all, counterparties.findAll(), history)
    }
}
