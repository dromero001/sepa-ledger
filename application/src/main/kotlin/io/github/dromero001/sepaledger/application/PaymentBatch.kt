package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.account.PartyName
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import java.time.Instant
import java.time.LocalDate

/**
 * The content of one customer credit transfer initiation (pain.001) message, independent of its XML: the transfers of
 * one debtor account, with one payment instruction per requested execution date.
 */
data class PaymentBatch(
    val messageId: MessageId,
    val createdAt: Instant,
    val initiatingParty: PartyName,
    val instructions: List<PaymentInstruction>,
    /** How many transfers execute today because the date they requested had already passed. */
    val movedToToday: Int = 0,
) {
    val numberOfTransactions: Int get() = instructions.sumOf { it.numberOfTransactions }

    /** The sum of every amount in the batch, which the bank checks against the transactions it receives. */
    val controlSum: Money get() = instructions.map { it.controlSum }.sumInEuros()

    companion object {
        /** The batch of [transfers] from [debtor], to be executed on their requested dates or [today] if later. */
        fun of(
            messageId: MessageId,
            createdAt: Instant,
            debtor: OwnAccount,
            transfers: List<Pair<Transfer, Counterparty>>,
            today: LocalDate,
        ): PaymentBatch {
            // A bank refuses an execution date in the past, so a transfer whose date has passed executes today.
            val executionDate = { transfer: Transfer -> maxOf(transfer.details.requestedExecutionDate, today) }
            val byDate = transfers.groupBy { (transfer, _) -> executionDate(transfer) }.toSortedMap()
            val instructions =
                byDate.entries.mapIndexed { index, (date, transfersOfTheDay) ->
                    PaymentInstruction(
                        id = instructionId(messageId, index + 1),
                        debtor = debtor,
                        requestedExecutionDate = date,
                        transactions = transfersOfTheDay.map { (transfer, creditor) -> transfer.paidTo(creditor) },
                    )
                }
            val movedToToday = transfers.count { (transfer, _) -> transfer.details.requestedExecutionDate < today }
            return PaymentBatch(messageId, createdAt, debtor.name, instructions, movedToToday)
        }

        /** The message id plus a sequence number, cutting the message id if needed to stay within 35 characters. */
        private fun instructionId(
            messageId: MessageId,
            sequence: Int,
        ): String {
            val suffix = "-$sequence"
            return messageId.value.take(MessageId.MAX_LENGTH - suffix.length) + suffix
        }

        private fun Transfer.paidTo(creditor: Counterparty) =
            CreditTransferTransaction(
                endToEndId = details.endToEndId,
                amount = details.amount,
                creditor = creditor,
                remittanceInformation = details.remittanceInformation,
            )
    }
}

/** The transfers of one debtor account to be executed on one date (a PmtInf block). */
data class PaymentInstruction(
    val id: String,
    val debtor: OwnAccount,
    val requestedExecutionDate: LocalDate,
    val transactions: List<CreditTransferTransaction>,
) {
    val numberOfTransactions: Int get() = transactions.size

    val controlSum: Money get() = transactions.map { it.amount }.sumInEuros()
}

/** One transfer within a payment instruction (a CdtTrfTxInf block). */
data class CreditTransferTransaction(
    val endToEndId: EndToEndId,
    val amount: Money,
    val creditor: Counterparty,
    val remittanceInformation: RemittanceInformation?,
)

private fun List<Money>.sumInEuros(): Money =
    fold(Money.zero(EUR)) { total, amount -> (total plus amount).getOrThrow() }
