package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.IdGenerator
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.ledger.JournalEntryId
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.time.Clock

data class RejectTransfer(
    val transferId: TransferId,
    val reason: RejectReason,
)

/**
 * Records that a submitted or sent transfer was rejected, with its ISO 20022 reason code. The reservation of its
 * funds is not deleted but reversed, so the money returns to the debtor account and both entries stay on record.
 */
class RejectTransferUseCase(
    private val transfers: TransferRepository,
    private val ledger: LedgerRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
    private val commands: CommandExecutor,
) {
    fun execute(command: RejectTransfer): Outcome<RejectTransferError, Transfer> =
        commands.execute(command, describe = ::summary) { reject(command.transferId, command.reason) }

    private fun reject(
        id: TransferId,
        reason: RejectReason,
    ): Outcome<RejectTransferError, Transfer> {
        val transfer = transfers.findById(id) ?: return failure(TransferNotFound(id))
        val rejected = transfer.reject(reason).getOrElse { return failure(TransitionNotAllowed(it)) }
        val reservation = ledger.entriesFor(id).single { it.reverses == null }
        val reversal =
            reservation.reversal(
                id = JournalEntryId(ids.newId()),
                bookedAt = clock.instant(),
                description = "Transfer ${transfer.details.endToEndId} rejected: ${reason.code} ${reason.description}",
            )
        ledger.append(reversal)
        transfers.update(rejected)
        return success(rejected)
    }

    private fun summary(transfer: Transfer): String {
        val reason = checkNotNull(transfer.rejectReason)
        return "Rejected transfer ${transfer.id} (${reason.code} ${reason.description})"
    }
}
