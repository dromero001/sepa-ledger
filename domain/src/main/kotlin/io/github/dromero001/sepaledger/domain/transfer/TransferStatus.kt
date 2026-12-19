package io.github.dromero001.sepaledger.domain.transfer

/**
 * The life cycle of an outgoing SEPA credit transfer:
 *
 * ```
 * DRAFT -> SUBMITTED -> SENT -> SETTLED
 *              \          \
 *               +----------+--> REJECTED (with an ISO 20022 reason code)
 * ```
 */
enum class TransferStatus {
    /** Created and editable; no money has moved. */
    DRAFT,

    /** Approved: the funds are reserved in SEPA clearing, waiting to be exported. */
    SUBMITTED,

    /** Exported in a pain.001 file to the bank. */
    SENT,

    /** Confirmed by the bank: the money has left our books. */
    SETTLED,

    /** Refused by the bank or cancelled before it was sent; the reserved funds are back in the account. */
    REJECTED,
    ;

    val holdsReservedFunds: Boolean get() = this == SUBMITTED || this == SENT

    val isFinal: Boolean get() = this == SETTLED || this == REJECTED

    fun canBecome(next: TransferStatus): Boolean =
        when (this) {
            DRAFT -> next == SUBMITTED
            SUBMITTED -> next == SENT || next == REJECTED
            SENT -> next == SETTLED || next == REJECTED
            SETTLED, REJECTED -> false
        }
}
