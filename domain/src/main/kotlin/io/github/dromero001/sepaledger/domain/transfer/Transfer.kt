package io.github.dromero001.sepaledger.domain.transfer

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.flatMap
import io.github.dromero001.sepaledger.domain.map
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.success
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@JvmInline
value class TransferId(
    val value: UUID,
) {
    override fun toString(): String = value.toString()
}

/** What the payer asked for: who pays whom, how much, with which references and on which date. */
data class TransferDetails(
    val debtorAccountId: AccountId,
    val creditorId: CounterpartyId,
    val amount: Money,
    val endToEndId: EndToEndId,
    val remittanceInformation: RemittanceInformation?,
    val requestedExecutionDate: LocalDate,
)

/**
 * An outgoing SEPA credit transfer. It starts as a [draft] and changes only through the transitions of
 * [TransferStatus]; each one returns a new transfer, or an [TransferError.IllegalTransition].
 */
@ConsistentCopyVisibility
data class Transfer private constructor(
    val id: TransferId,
    val idempotencyKey: IdempotencyKey,
    val details: TransferDetails,
    val createdAt: Instant,
    val status: TransferStatus,
    /** The pain.001 message the transfer was sent in, once it has been sent. */
    val messageId: MessageId?,
    val rejectReason: RejectReason?,
    /** Why the creditor's bank sent the money back, once it has. */
    val returnReason: RejectReason? = null,
) {
    init {
        require(details.amount.isPositive && details.amount.currency == EUR) { "Invalid amount ${details.amount}" }
        require((status == TransferStatus.REJECTED) == (rejectReason != null)) {
            "A transfer has a reject reason if and only if it is rejected ($status, $rejectReason)"
        }
        require((status == TransferStatus.RETURNED) == (returnReason != null)) {
            "A transfer has a return reason if and only if it is returned ($status, $returnReason)"
        }
        require(status !in sentStatuses || messageId != null) { "A $status transfer needs its message id" }
        require(status !in unsentStatuses || messageId == null) { "A $status transfer has no message id yet" }
    }

    fun submit(): Outcome<TransferError.IllegalTransition, Transfer> = moveTo(TransferStatus.SUBMITTED)

    fun markSent(messageId: MessageId): Outcome<TransferError.IllegalTransition, Transfer> =
        moveTo(TransferStatus.SENT, messageId = messageId)

    fun settle(): Outcome<TransferError.IllegalTransition, Transfer> = moveTo(TransferStatus.SETTLED)

    /** Gives up a draft: it stays on record and can never be submitted. */
    fun discard(): Outcome<TransferError.IllegalTransition, Transfer> = moveTo(TransferStatus.DISCARDED)

    /** The creditor's bank sent the money back after the transfer had been settled. */
    fun returnFunds(reason: RejectReason): Outcome<TransferError.IllegalTransition, Transfer> =
        moveTo(TransferStatus.RETURNED, returnReason = reason)

    fun reject(reason: RejectReason): Outcome<TransferError.IllegalTransition, Transfer> =
        moveTo(TransferStatus.REJECTED, rejectReason = reason)

    private fun moveTo(
        next: TransferStatus,
        messageId: MessageId? = this.messageId,
        rejectReason: RejectReason? = null,
        returnReason: RejectReason? = null,
    ): Outcome<TransferError.IllegalTransition, Transfer> =
        if (status.canBecome(next)) {
            success(
                copy(
                    status = next,
                    messageId = messageId,
                    rejectReason = rejectReason,
                    returnReason = returnReason,
                ),
            )
        } else {
            failure(TransferError.IllegalTransition(status, next))
        }

    companion object {
        /** The largest amount a SEPA credit transfer can carry, per the EPC rulebook. */
        val SEPA_MAXIMUM: Money = Money.ofMinorUnits(99_999_999_999L, EUR)

        private val sentStatuses = setOf(TransferStatus.SENT, TransferStatus.SETTLED, TransferStatus.RETURNED)
        private val unsentStatuses = setOf(TransferStatus.DRAFT, TransferStatus.SUBMITTED, TransferStatus.DISCARDED)

        fun draft(
            id: TransferId,
            idempotencyKey: IdempotencyKey,
            details: TransferDetails,
            createdAt: Instant,
            today: LocalDate,
        ): Outcome<TransferError, Transfer> =
            checkAmount(details.amount)
                .flatMap { checkExecutionDate(details.requestedExecutionDate, today) }
                .map { Transfer(id, idempotencyKey, details, createdAt, TransferStatus.DRAFT, null, null) }

        /** The rules for the amount of a transfer: euros, more than zero and at most [SEPA_MAXIMUM]. */
        fun checkAmount(amount: Money): Outcome<TransferError, Money> =
            when {
                amount.currency != EUR -> failure(TransferError.CurrencyNotSupported(amount.currency))
                !amount.isPositive -> failure(TransferError.AmountNotPositive)
                amount.amount > SEPA_MAXIMUM.amount -> failure(TransferError.AmountAboveSepaMaximum(SEPA_MAXIMUM))
                else -> success(amount)
            }

        /** The rule for the requested execution date: today or later. */
        fun checkExecutionDate(
            requested: LocalDate,
            today: LocalDate,
        ): Outcome<TransferError, LocalDate> =
            if (requested < today) failure(TransferError.ExecutionDateInPast(requested, today)) else success(requested)

        /** Rebuilds a transfer exactly as it was stored; for repositories only. */
        @Suppress("LongParameterList")
        fun restore(
            id: TransferId,
            idempotencyKey: IdempotencyKey,
            details: TransferDetails,
            createdAt: Instant,
            status: TransferStatus,
            messageId: MessageId?,
            rejectReason: RejectReason?,
            returnReason: RejectReason? = null,
        ): Transfer = Transfer(id, idempotencyKey, details, createdAt, status, messageId, rejectReason, returnReason)
    }
}
