package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.IdGenerator
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.ledger.JournalEntryId
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.time.Clock

data class SettleTransfer(
    val transferId: TransferId,
)

/**
 * Confirms that the bank has executed a sent transfer: its funds leave SEPA clearing for the external account, out of
 * our books. In v1 the user does this by hand; reading camt.053 statements will do it later.
 */
class SettleTransferUseCase(
    private val transfers: TransferRepository,
    private val ledger: LedgerRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
    private val commands: CommandExecutor,
) {
    fun execute(command: SettleTransfer): Outcome<SettleTransferError, Transfer> =
        commands.execute(command, describe = { "Settled transfer ${it.id} of ${it.details.amount}" }) {
            settle(command.transferId)
        }

    private fun settle(id: TransferId): Outcome<SettleTransferError, Transfer> {
        val transfer = transfers.findById(id) ?: return failure(TransferNotFound(id))
        val settled = transfer.settle().getOrElse { return failure(TransitionNotAllowed(it)) }
        val settlement =
            JournalEntry.move(
                id = JournalEntryId(ids.newId()),
                bookedAt = clock.instant(),
                description = "Transfer ${transfer.details.endToEndId} settled",
                from = LedgerAccount.Internal.SEPA_CLEARING,
                to = LedgerAccount.Internal.EXTERNAL,
                amount = transfer.details.amount,
                transferId = id,
            )
        ledger.append(settlement.getOrThrow())
        transfers.update(settled)
        return success(settled)
    }
}
