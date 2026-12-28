package io.github.dromero001.sepaledger.app.ui.transfers

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.app.ui.common.Notices
import io.github.dromero001.sepaledger.app.ui.common.ViewModel
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.app.ui.common.display
import io.github.dromero001.sepaledger.application.DeliverPaymentFile
import io.github.dromero001.sepaledger.application.DiscardDraft
import io.github.dromero001.sepaledger.application.ExportPain001Batch
import io.github.dromero001.sepaledger.application.PaymentMessage
import io.github.dromero001.sepaledger.application.RejectTransfer
import io.github.dromero001.sepaledger.application.ReturnTransfer
import io.github.dromero001.sepaledger.application.SettleTransfer
import io.github.dromero001.sepaledger.application.SubmitTransfer
import io.github.dromero001.sepaledger.application.TransferOverview
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.file.Path

data class TransfersState(
    val transfers: List<TransferOverview> = emptyList(),
    /** Only the transfers in this status, or all of them. */
    val filter: TransferStatus? = null,
    /** The submitted transfers chosen for the next export. */
    val selected: Set<TransferId> = emptySet(),
    val messages: List<PaymentMessage> = emptyList(),
    /** The transfer whose reject reason is being chosen. */
    val rejecting: TransferOverview? = null,
    /** The transfer the user asked to mark settled, until they confirm or cancel. */
    val settling: TransferOverview? = null,
    /** The draft the user asked to discard, until they confirm or cancel. */
    val discarding: TransferOverview? = null,
    /** The settled transfer whose return is being recorded, until its reason is chosen. */
    val returning: TransferOverview? = null,
    val loaded: Boolean = false,
)

/**
 * The transfers screen: the list with its status filter, the actions of the life cycle (submit, discard, export,
 * settle, reject, return), and the exported payment files, which can be delivered again.
 */
@Suppress("TooManyFunctions") // One public function per action of the screen, some of them asking for confirmation.
class TransfersViewModel(
    private val services: LedgerServices,
    worker: Worker,
    notices: Notices,
) : ViewModel(worker, notices) {
    private val mutableState = MutableStateFlow(TransfersState())
    val state: StateFlow<TransfersState> = mutableState.asStateFlow()

    fun refresh() =
        perform {
            val filter = mutableState.value.filter
            val transfers = services.listTransfers.execute(filter?.let(::setOf) ?: TransferStatus.entries.toSet())
            val messages = services.listPaymentMessages.execute()
            val submitted = transfers.filter { it.transfer.status == TransferStatus.SUBMITTED }.map { it.transfer.id }
            mutableState.update { state ->
                state.copy(
                    transfers = transfers,
                    messages = messages,
                    selected = state.selected.filter { it in submitted }.toSet(),
                    loaded = true,
                )
            }
        }

    fun filterBy(status: TransferStatus?) {
        mutableState.update { it.copy(filter = status) }
        refresh()
    }

    fun toggleSelection(id: TransferId) {
        val transfer = overviewOf(id)?.transfer ?: return
        if (transfer.status != TransferStatus.SUBMITTED) return
        mutableState.update { state ->
            state.copy(selected = if (id in state.selected) state.selected - id else state.selected + id)
        }
    }

    fun submit(id: TransferId) =
        act(id) { overview ->
            services.submitTransfer.execute(SubmitTransfer(id)).report {
                "Submitted the transfer of ${overview.amount()} to ${overview.creditor.name}; the funds are reserved"
            }
        }

    /** Asks the user to confirm before a transfer is marked settled: its money leaves our books for good. */
    fun startSettling(id: TransferId) = mutableState.update { it.copy(settling = overviewOf(id)) }

    fun cancelSettling() = mutableState.update { it.copy(settling = null) }

    fun confirmSettling() {
        val overview = mutableState.value.settling ?: return
        cancelSettling()
        act(overview.transfer.id) {
            services.settleTransfer.execute(SettleTransfer(overview.transfer.id)).report {
                "Settled the transfer of ${overview.amount()} to ${overview.creditor.name}"
            }
        }
    }

    fun startRejecting(id: TransferId) = mutableState.update { it.copy(rejecting = overviewOf(id)) }

    fun cancelRejecting() = mutableState.update { it.copy(rejecting = null) }

    fun reject(reason: RejectReason) {
        val overview = mutableState.value.rejecting ?: return
        cancelRejecting()
        act(overview.transfer.id) {
            services.rejectTransfer.execute(RejectTransfer(overview.transfer.id, reason)).report {
                "Rejected the transfer of ${overview.amount()} to ${overview.creditor.name} " +
                    "(${reason.code} ${reason.description}); the funds are back in the account"
            }
        }
    }

    fun startDiscarding(id: TransferId) = mutableState.update { it.copy(discarding = overviewOf(id)) }

    fun cancelDiscarding() = mutableState.update { it.copy(discarding = null) }

    fun confirmDiscarding() {
        val overview = mutableState.value.discarding ?: return
        cancelDiscarding()
        act(overview.transfer.id) {
            services.discardDraft.execute(DiscardDraft(overview.transfer.id)).report {
                "Discarded the draft of ${overview.amount()} to ${overview.creditor.name}"
            }
        }
    }

    fun startReturning(id: TransferId) = mutableState.update { it.copy(returning = overviewOf(id)) }

    fun cancelReturning() = mutableState.update { it.copy(returning = null) }

    /** Records that the bank sent the transfer back; from a bank statement it is recorded with its entry instead. */
    fun recordReturn(reason: RejectReason) {
        val overview = mutableState.value.returning ?: return
        cancelReturning()
        act(overview.transfer.id) {
            services.returnTransfer.execute(ReturnTransfer(overview.transfer.id, reason)).report {
                "Recorded the return of ${overview.amount()} from ${overview.creditor.name} " +
                    "(${reason.code} ${reason.description}); the funds are back in the account"
            }
        }
    }

    /** Exports the selected transfers as one pain.001 message and delivers its file to [folder]. */
    fun exportSelected(folder: Path) {
        val ids =
            mutableState.value.transfers
                .map { it.transfer.id }
                .filter { it in mutableState.value.selected }
        perform {
            try {
                when (val outcome = services.exportBatch.execute(ExportPain001Batch(ids))) {
                    is Outcome.Failure -> {
                        notices.error(outcome.error.message)
                    }

                    is Outcome.Success -> {
                        mutableState.update { it.copy(selected = emptySet()) }
                        val batch = outcome.value
                        val transfers =
                            if (batch.numberOfTransactions ==
                                1
                            ) {
                                "1 transfer"
                            } else {
                                "${batch.numberOfTransactions} transfers"
                            }
                        deliverFile(batch.messageId, folder) { file ->
                            "Exported $transfers for ${batch.controlSum.display()} as message ${batch.messageId}, " +
                                "delivered to $file"
                        }
                    }
                }
            } finally {
                refresh()
            }
        }
    }

    /** Delivers an exported message's file to [folder] (again, if it was delivered before). */
    fun deliver(
        messageId: MessageId,
        folder: Path,
    ) = perform {
        try {
            deliverFile(messageId, folder) { file -> "Delivered message $messageId to $file" }
        } finally {
            refresh()
        }
    }

    private fun deliverFile(
        messageId: MessageId,
        folder: Path,
        describe: (Path) -> String,
    ) {
        val file = folder.resolve("$messageId.xml")
        val outcome =
            try {
                services.deliverPaymentFile.execute(DeliverPaymentFile(messageId, file))
            } catch (
                @Suppress("TooGenericExceptionCaught") exception: Exception,
            ) {
                notDelivered(messageId, exception.message ?: exception::class.java.simpleName)
                return
            }
        when (outcome) {
            is Outcome.Success -> notices.info(describe(file))
            is Outcome.Failure -> notDelivered(messageId, outcome.error.message)
        }
    }

    private fun notDelivered(
        messageId: MessageId,
        reason: String,
    ) = notices.error(
        "Exported message $messageId, but its file was not delivered: $reason. Deliver it again from Payment files.",
    )

    private fun act(
        id: TransferId,
        command: (TransferOverview) -> Unit,
    ) {
        val overview = overviewOf(id) ?: return
        perform {
            try {
                command(overview)
            } finally {
                refresh()
            }
        }
    }

    private fun overviewOf(id: TransferId) = mutableState.value.transfers.firstOrNull { it.transfer.id == id }

    private fun TransferOverview.amount() = transfer.details.amount.display()
}
