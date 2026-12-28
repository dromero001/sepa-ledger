package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.IdGenerator
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.application.port.SettlementRepository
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
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.time.Clock

data class SettleTransfer(
    val transferId: TransferId,
    /** The entry of an imported bank statement that showed the transfer executed, when the user settled from one. */
    val bankEntry: BankEntryReference? = null,
)

/**
 * Confirms that the bank has executed a sent transfer: its funds leave SEPA clearing for the external account, out of
 * our books. The user does this by hand, or from the match an imported bank statement proposes (ADR 13).
 */
class SettleTransferUseCase(
    private val transfers: TransferRepository,
    private val ledger: LedgerRepository,
    private val evidence: SettlementEvidence,
    private val settlements: SettlementRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
    private val commands: CommandExecutor,
) {
    fun execute(command: SettleTransfer): Outcome<SettleTransferError, Transfer> {
        val statement = command.bankEntry?.let { evidence.statementOf(command.transferId, it) }
        return commands.execute(command, describe = { describe(it, command.bankEntry) }) {
            settle(command.transferId, command.bankEntry, statement)
        }
    }

    private fun describe(
        settled: Transfer,
        bankEntry: BankEntryReference?,
    ) = "Settled transfer ${settled.id} of ${settled.details.amount}" + (bankEntry?.let { ", as booked in $it" } ?: "")

    private fun settle(
        id: TransferId,
        bankEntry: BankEntryReference?,
        statement: BankStatement?,
    ): Outcome<SettleTransferError, Transfer> {
        val transfer = transfers.findById(id) ?: return failure(TransferNotFound(id))
        val settled = transfer.settle().getOrElse { return failure(TransitionNotAllowed(it)) }
        if (bankEntry != null) {
            val debtor = transfer.details.debtorAccountId
            if (statement == null || bankEntry.entryNumber > statement.entries.size) {
                return failure(BankEntryNotFound(bankEntry))
            }
            settlements.transferSettledFrom(debtor, bankEntry)?.let {
                return failure(BankEntryAlreadySettledATransfer(bankEntry, it))
            }
            if (!evidence.supports(statement, bankEntry, transfer)) return failure(BankEntryDoesNotMatch(bankEntry, id))
            settlements.add(id, debtor, bankEntry, statement.entries[bankEntry.entryNumber - 1].servicerReference)
        }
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
