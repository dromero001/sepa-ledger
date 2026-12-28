package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.IdGenerator
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.application.port.ReturnRepository
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.ledger.JournalEntryId
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.time.Clock

data class ReturnTransfer(
    val transferId: TransferId,
    val reason: RejectReason,
    /** The entry of an imported bank statement that gave the money back, when the user records it from one. */
    val bankEntry: BankEntryReference? = null,
)

/**
 * Records that the creditor's bank sent a settled transfer back (a SEPA *return*, or R-transaction). The settlement was
 * true and stays on record: the return is a movement of its own, from the external account to the debtor's.
 */
class ReturnTransferUseCase(
    private val transfers: TransferRepository,
    private val ledger: LedgerRepository,
    private val evidence: SettlementEvidence,
    private val returns: ReturnRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
    private val commands: CommandExecutor,
) {
    fun execute(command: ReturnTransfer): Outcome<ReturnTransferError, Transfer> {
        val statement = command.bankEntry?.let { evidence.statementOf(command.transferId, it) }
        return commands.execute(command, describe = { describe(it, command.bankEntry) }) {
            giveBack(command, statement)
        }
    }

    private fun describe(
        returned: Transfer,
        bankEntry: BankEntryReference?,
    ): String {
        val reason = checkNotNull(returned.returnReason)
        return "Returned transfer ${returned.id} of ${returned.details.amount} (${reason.code} ${reason.description})" +
            (bankEntry?.let { ", as booked in $it" } ?: "")
    }

    private fun giveBack(
        command: ReturnTransfer,
        statement: BankStatement?,
    ): Outcome<ReturnTransferError, Transfer> {
        val id = command.transferId
        val transfer = transfers.findById(id) ?: return failure(TransferNotFound(id))
        val returned = transfer.returnFunds(command.reason).getOrElse { return failure(TransitionNotAllowed(it)) }
        val debtor = transfer.details.debtorAccountId
        command.bankEntry?.let { entry ->
            if (statement == null ||
                entry.entryNumber > statement.entries.size
            ) {
                return failure(BankEntryNotFound(entry))
            }
            returns.transferReturnedFrom(debtor, entry)?.let {
                return failure(BankEntryAlreadyReturnedATransfer(entry, it))
            }
            if (!evidence.showsReturn(statement, entry, transfer)) return failure(BankEntryDoesNotMatch(entry, id))
            returns.add(id, debtor, entry, statement.entries[entry.entryNumber - 1].servicerReference)
        }
        val movement =
            JournalEntry.move(
                id = JournalEntryId(ids.newId()),
                bookedAt = clock.instant(),
                description =
                    "Transfer ${transfer.details.endToEndId} returned: ${command.reason.code} " +
                        command.reason.description,
                from = LedgerAccount.Internal.EXTERNAL,
                to = LedgerAccount.Own(debtor),
                amount = transfer.details.amount,
                transferId = id,
            )
        ledger.append(movement.getOrThrow())
        transfers.update(returned)
        return success(returned)
    }
}
