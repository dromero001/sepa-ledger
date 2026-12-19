package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.IdGenerator
import io.github.dromero001.sepaledger.application.port.PaymentFileRenderer
import io.github.dromero001.sepaledger.application.port.PaymentMessageRepository
import io.github.dromero001.sepaledger.application.port.TransferRepository
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import java.time.Clock
import java.time.LocalDate

data class ExportPain001Batch(
    val transferIds: List<TransferId>,
)

data class ExportedBatch(
    val messageId: MessageId,
    val numberOfTransactions: Int,
    val controlSum: Money,
    /** How many transfers execute today because the date they requested had already passed. */
    val movedToToday: Int = 0,
)

/**
 * Exports submitted transfers of one debtor account as a pain.001 message: in one transaction it marks them SENT with
 * a new message id and stores the rendered, schema-checked document. Nothing touches the disk here; the file is
 * written by [DeliverPaymentFileUseCase] once this transaction has committed, so a failure can never leave a file
 * for transfers that are still SUBMITTED, which a second export would pay again under another message id.
 */
class ExportPain001BatchUseCase(
    private val accounts: AccountRepository,
    private val counterparties: CounterpartyRepository,
    private val transfers: TransferRepository,
    private val paymentMessages: PaymentMessageRepository,
    private val renderer: PaymentFileRenderer,
    private val ids: IdGenerator,
    private val clock: Clock,
    private val commands: CommandExecutor,
) {
    fun execute(command: ExportPain001Batch): Outcome<ExportBatchError, ExportedBatch> =
        commands.execute(command, describe = ::summary) { export(command) }

    private fun export(command: ExportPain001Batch): Outcome<ExportBatchError, ExportedBatch> {
        if (command.transferIds.isEmpty()) return failure(ExportBatchError.NothingToExport)
        val selected =
            command.transferIds.distinct().map { id -> transfers.findById(id) ?: return failure(TransferNotFound(id)) }
        val debtorIds = selected.map { it.details.debtorAccountId }.toSet()
        if (debtorIds.size > 1) return failure(ExportBatchError.MixedDebtorAccounts)

        val messageId = ids.newMessageId()
        val sent =
            selected.map { transfer ->
                transfer.markSent(messageId).getOrElse { return failure(TransitionNotAllowed(it)) }
            }
        val debtor = checkNotNull(accounts.findById(debtorIds.single())) { "Unknown debtor of ${selected.first().id}" }
        val batch =
            PaymentBatch.of(messageId, clock.instant(), debtor, sent.map { it to creditorOf(it) }, LocalDate.now(clock))
        val message =
            PaymentMessage(
                messageId = messageId,
                debtorAccountId = debtor.id,
                createdAt = batch.createdAt,
                numberOfTransactions = batch.numberOfTransactions,
                controlSum = batch.controlSum,
                document = PaymentDocument(renderer.render(batch)),
            )

        sent.forEach(transfers::update)
        paymentMessages.add(message)
        return success(ExportedBatch(messageId, batch.numberOfTransactions, batch.controlSum, batch.movedToToday))
    }

    private fun creditorOf(transfer: Transfer) =
        checkNotNull(counterparties.findById(transfer.details.creditorId)) { "Unknown creditor of ${transfer.id}" }

    private fun summary(exported: ExportedBatch): String {
        val moved =
            when (exported.movedToToday) {
                0 -> ""
                1 -> "; 1 transfer whose requested date had passed executes today"
                else -> "; ${exported.movedToToday} transfers whose requested date had passed execute today"
            }
        val transfers =
            if (exported.numberOfTransactions ==
                1
            ) {
                "1 transfer"
            } else {
                "${exported.numberOfTransactions} transfers"
            }
        return "Exported message ${exported.messageId} with $transfers for ${exported.controlSum}$moved"
    }
}
