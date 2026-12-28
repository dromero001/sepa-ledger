package io.github.dromero001.sepaledger.app.ui.statements

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.app.ui.common.Notices
import io.github.dromero001.sepaledger.app.ui.common.ViewModel
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.app.ui.common.display
import io.github.dromero001.sepaledger.application.BankStatementOverview
import io.github.dromero001.sepaledger.application.BankStatementReconciliation
import io.github.dromero001.sepaledger.application.ImportBankStatement
import io.github.dromero001.sepaledger.application.ReturnTransfer
import io.github.dromero001.sepaledger.application.SettleTransfer
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.getOrNull
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.file.Path
import kotlin.io.path.readBytes

data class BankStatementsState(
    /** The imported statements, the newest first. */
    val statements: List<BankStatementOverview> = emptyList(),
    /** The statement shown, with what reconciliation proposes for each entry. */
    val selected: BankStatementReconciliation? = null,
    val loaded: Boolean = false,
    /** The match the user asked to settle, until they confirm or cancel. */
    val settling: SettlementToConfirm? = null,
    /** The return the user asked to record, until they confirm its reason or cancel. */
    val returning: ReturnToConfirm? = null,
)

/** A return waiting for the user's confirmation: what reconciliation proposed, the creditor and the bank entry. */
data class ReturnToConfirm(
    val proposal: ReconciliationProposal.ReturnToRecord,
    val creditor: Counterparty,
    val entry: BankEntryReference,
)

/** A settlement waiting for the user's confirmation: the match, its creditor and the bank entry it came from. */
data class SettlementToConfirm(
    val match: ReconciliationProposal.Match,
    val creditor: Counterparty,
    val entry: BankEntryReference,
)

/**
 * The bank statements screen: imports camt.053 files, lists the imported statements and shows the proposals of the
 * chosen one. Settling a match is the user's click, one transfer at a time (ADR 13).
 */
@Suppress("TooManyFunctions") // One per action of the screen; two of them ask, wait for the answer and act.
class BankStatementsViewModel(
    private val services: LedgerServices,
    worker: Worker,
    notices: Notices,
) : ViewModel(worker, notices) {
    private val mutableState = MutableStateFlow(BankStatementsState())
    val state: StateFlow<BankStatementsState> = mutableState.asStateFlow()

    /** Lists the statements and shows the one already open again, or the newest. */
    fun refresh() =
        perform {
            val statements = services.listBankStatements.execute()
            val shown = mutableState.value.selected?.statement ?: statements.firstOrNull()?.statement
            val selected =
                shown?.let { services.reconcileBankStatement.execute(it.accountId, it.statementId).getOrNull() }
            mutableState.value = BankStatementsState(statements, selected, loaded = true)
        }

    /** Imports the camt.053 statement in [file] and shows it. */
    fun importFrom(file: Path) =
        perform {
            val command = ImportBankStatement(file.fileName.toString(), file.readBytes())
            services.importBankStatement.execute(command).report(::describe)?.let { imported ->
                mutableState.update { it.copy(selected = imported) }
            }
            refresh()
        }

    fun open(statement: BankStatementOverview) =
        perform {
            val shown = statement.statement
            when (val opened = services.reconcileBankStatement.execute(shown.accountId, shown.statementId)) {
                is Outcome.Success -> mutableState.update { it.copy(selected = opened.value) }
                is Outcome.Failure -> notices.error(opened.error.message)
            }
        }

    /** Asks the user to confirm the settlement of [match], naming the transfer, its creditor and the bank entry. */
    fun startSettling(match: ReconciliationProposal.Match) =
        withEntryOf(match, match.transfer) { creditor, entry ->
            mutableState.update { it.copy(settling = SettlementToConfirm(match, creditor, entry)) }
        }

    /** Asks the user to confirm the return of [proposal]; the bank's reason is already chosen, if it is known. */
    fun startReturning(proposal: ReconciliationProposal.ReturnToRecord) =
        withEntryOf(proposal, proposal.transfer) { creditor, entry ->
            mutableState.update { it.copy(returning = ReturnToConfirm(proposal, creditor, entry)) }
        }

    private fun withEntryOf(
        proposal: ReconciliationProposal,
        transfer: Transfer,
        ask: (Counterparty, BankEntryReference) -> Unit,
    ) {
        val selected = mutableState.value.selected ?: return
        // Proposals come one per entry, in the statement's order, so the position is the entry's number. Twins are
        // equal, so the very same object is looked for.
        val entryNumber = selected.proposals.indexOfFirst { it === proposal } + 1
        if (entryNumber == 0) return
        perform {
            val creditor = services.listCounterparties.execute().first { it.id == transfer.details.creditorId }
            ask(creditor, BankEntryReference(selected.statement.statementId, entryNumber))
        }
    }

    fun cancelReturning() = mutableState.update { it.copy(returning = null) }

    /** Records the return the user confirmed, with the bank entry it came from. */
    fun recordReturn(reason: RejectReason) {
        val returning = mutableState.value.returning ?: return
        cancelReturning()
        val transfer = returning.proposal.transfer
        perform {
            services.returnTransfer.execute(ReturnTransfer(transfer.id, reason, returning.entry)).report {
                "Recorded the return of ${transfer.details.amount.display()} from ${returning.creditor.name}, " +
                    "as booked in statement ${returning.entry.statementId}"
            }
            refresh()
        }
    }

    fun cancelSettling() = mutableState.update { it.copy(settling = null) }

    /** Settles the transfer the user confirmed, recording the bank entry it came from; nothing else settles it. */
    fun confirmSettling() {
        val settling = mutableState.value.settling ?: return
        cancelSettling()
        val match = settling.match
        val statement = settling.entry.statementId
        perform {
            val evidence = settling.entry
            val details = match.transfer.details
            services.settleTransfer.execute(SettleTransfer(match.transfer.id, evidence)).report {
                "Settled the transfer ${details.endToEndId} of ${details.amount.display()}, " +
                    "as booked in statement $statement"
            }
            refresh()
        }
    }

    private fun describe(imported: BankStatementReconciliation): String {
        val id = imported.statement.statementId
        if (imported.alreadyImported) return "Statement $id was already imported; nothing changed"
        val counts = ProposalCounts.of(imported.proposals)
        return "Imported statement $id: ${counts.toSettle} to settle, ${counts.alreadySettled} already settled, " +
            "${counts.returns}${counts.mismatches} mismatches, ${counts.unmatched} unmatched"
    }
}

/** How many entries of a statement fall under each kind of proposal. */
data class ProposalCounts(
    val toSettle: Int,
    val alreadySettled: Int,
    val mismatches: Int,
    val unmatched: Int,
    val toReturn: Int = 0,
    val alreadyReturned: Int = 0,
) {
    /** The returns in words, followed by a comma, or nothing when the statement has none, which is the usual. */
    val returns: String
        get() =
            listOfNotNull(
                toReturn.takeIf { it > 0 }?.let { "$it ${if (it == 1) "return" else "returns"} to record, " },
                alreadyReturned.takeIf { it > 0 }?.let { "$it already returned, " },
            ).joinToString("")

    companion object {
        fun of(proposals: List<ReconciliationProposal>) =
            ProposalCounts(
                toSettle = proposals.count { it is ReconciliationProposal.Match },
                alreadySettled = proposals.count { it is ReconciliationProposal.AlreadySettled },
                mismatches = proposals.count { it is ReconciliationProposal.Mismatch },
                unmatched = proposals.count { it is ReconciliationProposal.Unmatched },
                toReturn = proposals.count { it is ReconciliationProposal.ReturnToRecord },
                alreadyReturned = proposals.count { it is ReconciliationProposal.AlreadyReturned },
            )
    }
}
