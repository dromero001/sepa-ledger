package io.github.dromero001.sepaledger.domain.transfer

/**
 * The life cycle of an outgoing SEPA credit transfer:
 *
 * ```
 * DRAFT -> SUBMITTED -> SENT -> SETTLED -> RETURNED (with an ISO 20022 reason code)
 *   \          \          \
 *    \          +----------+--> REJECTED (with an ISO 20022 reason code)
 *     +--> DISCARDED
 * ```
 */
enum class TransferStatus {
    /** Created; no money has moved. */
    DRAFT,

    /** Approved: the funds are reserved in SEPA clearing, waiting to be exported. */
    SUBMITTED,

    /** Exported in a pain.001 file to the bank. */
    SENT,

    /** Confirmed by the bank: the money has left our books. */
    SETTLED,

    /** Refused by the bank or cancelled before it was sent; the reserved funds are back in the account. */
    REJECTED,

    /** A draft that will never be submitted; no money ever moved. */
    DISCARDED,

    /** Sent back by the creditor's bank after it was settled; the money is in the account again. */
    RETURNED,
    ;

    val holdsReservedFunds: Boolean get() = this == SUBMITTED || this == SENT

    /** The bank executed it, whatever happened afterwards. */
    val wasSettled: Boolean get() = this == SETTLED || this == RETURNED

    /** Nothing more can happen to it. A settled transfer can still be returned. */
    val isFinal: Boolean get() = this == REJECTED || this == DISCARDED || this == RETURNED

    fun canBecome(next: TransferStatus): Boolean =
        when (this) {
            DRAFT -> next == SUBMITTED || next == DISCARDED
            SUBMITTED -> next == SENT || next == REJECTED
            SENT -> next == SETTLED || next == REJECTED
            SETTLED -> next == RETURNED
            REJECTED, DISCARDED, RETURNED -> false
        }
}
