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
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.time.Clock

data class SubmitTransfer(
    val transferId: TransferId,
)

/**
 * Approves a draft transfer and reserves its funds: the amount moves from the debtor account to SEPA clearing, so it
 * can no longer be spent by another transfer. Refused when the account's balance does not cover the amount.
 */
class SubmitTransferUseCase(
    private val transfers: TransferRepository,
    private val ledger: LedgerRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
    private val commands: CommandExecutor,
) {
    fun execute(command: SubmitTransfer): Outcome<SubmitTransferError, Transfer> =
        commands.execute(command, describe = { "Submitted transfer ${it.id}, reserving ${it.details.amount}" }) {
            submit(command.transferId)
        }

    private fun submit(id: TransferId): Outcome<SubmitTransferError, Transfer> {
        val transfer = transfers.findById(id) ?: return failure(TransferNotFound(id))
        val submitted = transfer.submit().getOrElse { return failure(TransitionNotAllowed(it)) }
        val debtor = LedgerAccount.Own(transfer.details.debtorAccountId)
        val amount = transfer.details.amount
        val available = ledger.balanceOf(debtor, EUR)
        if (available.amount < amount.amount) {
            return failure(SubmitTransferError.InsufficientFunds(available, amount))
        }
        val reservation =
            JournalEntry.move(
                id = JournalEntryId(ids.newId()),
                bookedAt = clock.instant(),
                description = "Funds reserved for transfer ${transfer.details.endToEndId}",
                from = debtor,
                to = LedgerAccount.Internal.SEPA_CLEARING,
                amount = amount,
                transferId = id,
            )
        ledger.append(reservation.getOrThrow())
        transfers.update(submitted)
        return success(submitted)
    }
}
