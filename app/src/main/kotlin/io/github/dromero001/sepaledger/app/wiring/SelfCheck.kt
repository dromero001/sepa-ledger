package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.application.DeliverPaymentFile
import io.github.dromero001.sepaledger.application.ExportPain001Batch
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.github.dromero001.sepaledger.infrastructure.iso20022.Pain001Schema
import java.nio.file.Path
import kotlin.io.path.readBytes

/**
 * A check of an installed copy without opening a window (`SEPA Ledger --self-check`): it runs the whole stack on a
 * throwaway database in [folder] (migrations, demo data, an export validated against the XSD, the file delivery),
 * which proves the packaged runtime has every JDK module the application needs.
 */
object SelfCheck {
    @Suppress("TooGenericExceptionCaught") // Whatever fails is the answer.
    fun run(folder: Path): List<String> =
        try {
            check(folder)
        } catch (exception: Exception) {
            listOf("Failed: ${exception.message ?: exception::class.java.name}")
        }

    private fun check(folder: Path): List<String> {
        val services = AppContainer.open(folder.resolve("self-check.db")).services
        val problems = mutableListOf<String>()
        (services.demoData.load() as? Outcome.Failure)?.let { problems += it.error.message }
        val submitted = services.listTransfers.execute(setOf(TransferStatus.SUBMITTED)).map { it.transfer }
        val batch = submitted.filter { it.details.debtorAccountId == submitted.first().details.debtorAccountId }
        when (val exported = services.exportBatch.execute(ExportPain001Batch(batch.map { it.id }))) {
            is Outcome.Failure -> {
                problems += exported.error.message
            }

            is Outcome.Success -> {
                val file = folder.resolve("${exported.value.messageId}.xml")
                (
                    services.deliverPaymentFile.execute(
                        DeliverPaymentFile(exported.value.messageId, file),
                    ) as? Outcome.Failure
                )?.let { problems += it.error.message }
                problems += Pain001Schema.load().validate(file.readBytes())
            }
        }
        return problems
    }
}
