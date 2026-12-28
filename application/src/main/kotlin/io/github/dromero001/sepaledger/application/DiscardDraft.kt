package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId

data class DiscardDraft(
    val transferId: TransferId,
)

/**
 * Gives up a draft that will never be submitted. No money had moved, so nothing is booked; the transfer stays on
 * record, and its idempotency key stays used, so that a client repeating its request does not bring it back.
 */
class DiscardDraftUseCase(
    private val transfers: TransferRepository,
    private val commands: CommandExecutor,
) {
    fun execute(command: DiscardDraft): Outcome<DiscardDraftError, Transfer> =
        commands.execute(command, describe = { "Discarded draft ${it.id} of ${it.details.amount}" }) {
            discard(command.transferId)
        }

    private fun discard(id: TransferId): Outcome<DiscardDraftError, Transfer> {
        val transfer = transfers.findById(id) ?: return failure(TransferNotFound(id))
        val discarded = transfer.discard().getOrElse { return failure(TransitionNotAllowed(it)) }
        transfers.update(discarded)
        return success(discarded)
    }
}
