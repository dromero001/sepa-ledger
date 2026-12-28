package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.transfer.TransferError
import io.github.dromero001.sepaledger.domain.transfer.TransferId

// The errors of the use cases that move an existing transfer through its life cycle. The ones they have in common
// implement several of the sealed interfaces, so that each use case still declares exactly what can go wrong.

sealed interface SubmitTransferError : DomainError {
    data class InsufficientFunds(
        val available: Money,
        val requested: Money,
    ) : SubmitTransferError {
        override val message = "Insufficient funds: $available available, $requested requested"
    }
}

sealed interface ExportBatchError : DomainError {
    data object NothingToExport : ExportBatchError {
        override val message = "Select at least one transfer to export"
    }

    data object MixedDebtorAccounts : ExportBatchError {
        override val message = "A batch can only contain transfers from one debtor account"
    }
}

sealed interface SettleTransferError : DomainError

sealed interface RejectTransferError : DomainError

sealed interface DiscardDraftError : DomainError

sealed interface ReturnTransferError : DomainError

data class TransferNotFound(
    val id: TransferId,
) : SubmitTransferError,
    ExportBatchError,
    SettleTransferError,
    RejectTransferError,
    DiscardDraftError,
    ReturnTransferError,
    ExplainRejectionError {
    override val message = "There is no transfer $id"
}

data class TransitionNotAllowed(
    val cause: TransferError.IllegalTransition,
) : SubmitTransferError,
    ExportBatchError,
    SettleTransferError,
    RejectTransferError,
    DiscardDraftError,
    ReturnTransferError {
    override val message = cause.message
}

/** A settlement or a return names a bank entry that no imported statement of the debtor's account has. */
data class BankEntryNotFound(
    val entry: BankEntryReference,
) : SettleTransferError,
    ReturnTransferError {
    override val message = "There is no $entry among the imported statements of the debtor's account"
}

/** The bank entry named is not the execution of the transfer, or its return, as reconciliation sees it now. */
data class BankEntryDoesNotMatch(
    val entry: BankEntryReference,
    val transferId: TransferId,
) : SettleTransferError,
    ReturnTransferError {
    override val message = "The bank entry ($entry) does not agree with transfer $transferId"
}

/** A bank entry already settled a transfer; it cannot be the evidence of a second one. */
data class BankEntryAlreadySettledATransfer(
    val entry: BankEntryReference,
    val transferId: TransferId,
) : SettleTransferError {
    override val message = "The bank entry ($entry) already settled transfer $transferId"
}

/** The return of a transfer was already recorded from a bank entry; it cannot give back a second one. */
data class BankEntryAlreadyReturnedATransfer(
    val entry: BankEntryReference,
    val transferId: TransferId,
) : ReturnTransferError {
    override val message = "The bank entry ($entry) already returned transfer $transferId"
}
