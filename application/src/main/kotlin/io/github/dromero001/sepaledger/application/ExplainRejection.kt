package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.LanguageModel
import io.github.dromero001.sepaledger.application.port.Prompt
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.flatMap
import io.github.dromero001.sepaledger.domain.getOrNull
import io.github.dromero001.sepaledger.domain.mapError
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus

data class ExplainRejection(
    val transferId: TransferId,
)

sealed interface ExplainRejectionError : DomainError

data class TransferNotRejected(
    val id: TransferId,
    val status: TransferStatus,
) : ExplainRejectionError {
    override val message = "Only a rejected transfer can be explained; transfer $id is $status"
}

/**
 * Asks the assistant to explain why a transfer was rejected and what the user could do next. The answer is only
 * shown: nothing is changed. The model receives the reason code and the facts that bear on it (amount, date, countries,
 * which details were given), never names, IBANs or remittance information.
 *
 * The model is asked outside any database transaction, so a slow provider never holds the ledger; the request and
 * how it went are then recorded in the audit log like any command, without the answer.
 */
class ExplainRejectionUseCase(
    private val transactions: TransactionRunner,
    private val accounts: AccountRepository,
    private val counterparties: CounterpartyRepository,
    private val transfers: TransferRepository,
    private val model: LanguageModel,
    private val commands: CommandExecutor,
) {
    fun execute(command: ExplainRejection): Outcome<ExplainRejectionError, String> {
        val id = command.transferId
        val facts = transactions.inTransaction { factsAbout(id) }
        val outcome =
            facts.flatMap { (_, text) -> model.answer(Prompt(INSTRUCTIONS, text)).mapError(::AssistantUnavailable) }
        val summary = "The assistant explained the rejection of transfer $id (${facts.getOrNull()?.reason?.code})"
        return commands.execute(command, describe = { summary }) { outcome }
    }

    private data class Facts(
        val reason: RejectReason,
        val text: String,
    )

    private fun factsAbout(id: TransferId): Outcome<ExplainRejectionError, Facts> {
        val transfer = transfers.findById(id) ?: return failure(TransferNotFound(id))
        val reason = transfer.rejectReason ?: return failure(TransferNotRejected(id, transfer.status))
        val creditor = checkNotNull(counterparties.findById(transfer.details.creditorId)) { "Unknown creditor" }
        val debtor = checkNotNull(accounts.findById(transfer.details.debtorAccountId)) { "Unknown debtor" }
        val bankCountry = creditor.iban.countryCode
        val area = if (creditor.iban.isInEea) "inside the EEA" else "outside the EEA"
        val text =
            listOf(
                "Reason code: ${reason.code} (${reason.description})",
                "What the code usually means: ${RejectionGuide.explain(reason).meaning}",
                "Amount: ${transfer.details.amount}",
                "Requested execution date: ${transfer.details.requestedExecutionDate}",
                "Sent to the bank before the rejection: ${yesOrNo(transfer.messageId != null)}",
                "Country of the counterparty's bank: $bankCountry ($area)",
                "Counterparty's BIC given: ${yesOrNo(creditor.bic != null)}",
                "Counterparty's postal address given: ${yesOrNo(creditor.address != null)}",
                "Debtor's postal address given: ${yesOrNo(debtor.address != null)}",
            ).joinToString("\n")
        return success(Facts(reason, text))
    }

    private fun yesOrNo(value: Boolean) = if (value) "yes" else "no"

    private companion object {
        const val INSTRUCTIONS =
            "You help the user of a desktop application for SEPA credit transfers understand why a bank rejected " +
                "one of their transfers. Using only the facts given, explain in plain English and in at most 120 " +
                "words what the ISO 20022 reason code most likely means for this transfer, then suggest one next " +
                "step the user could take. You cannot act on the user's behalf: never claim to have done anything, " +
                "and do not invent facts that are not given."
    }
}
