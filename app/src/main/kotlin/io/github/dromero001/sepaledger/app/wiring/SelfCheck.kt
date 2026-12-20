package io.github.dromero001.sepaledger.app.wiring

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.application.DeliverPaymentFile
import io.github.dromero001.sepaledger.application.ExportPain001Batch
import io.github.dromero001.sepaledger.application.ImportBankStatement
import io.github.dromero001.sepaledger.application.TransferOverview
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.github.dromero001.sepaledger.infrastructure.iso20022.Pain001Schema
import io.github.dromero001.sepaledger.mcp.McpSelfCheck
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Path
import kotlin.io.path.readBytes

/**
 * A check of an installed copy without opening a window (`SEPA Ledger --self-check`): it runs the whole stack on a
 * throwaway database in [folder] (migrations, demo data, an export validated against the XSD, the file delivery, the
 * import of a camt.053 statement, and the MCP server on the same file), which proves the packaged runtime has every
 * module the application needs.
 */
object SelfCheck {
    /** Talks to an MCP server started by the function it is given; returns its problems. */
    private typealias McpCheck = ((InputStream, OutputStream) -> Unit) -> List<String>

    @Suppress("TooGenericExceptionCaught") // Whatever fails is the answer.
    fun run(
        folder: Path,
        mcpCheck: McpCheck = McpSelfCheck::run,
    ): List<String> =
        try {
            check(folder, mcpCheck)
        } catch (exception: Exception) {
            listOf("Failed: ${exception.message ?: exception::class.java.name}")
        }

    private fun check(
        folder: Path,
        mcpCheck: McpCheck,
    ): List<String> {
        val database = folder.resolve("self-check.db")
        val services = AppContainer.open(database).services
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
        problems += checkBankStatement(services)
        problems += mcpCheck { input, output -> McpLauncher.serve(database, input, output) }
        return problems
    }

    /** Imports a camt.053 statement in which the bank booked the sent demo transfer: it must reconcile as a match. */
    private fun checkBankStatement(services: LedgerServices): List<String> {
        val sent = services.listTransfers.execute(setOf(TransferStatus.SENT)).first()
        val document = statementBooking(sent).toByteArray()
        return when (
            val imported =
                services.importBankStatement.execute(
                    ImportBankStatement("self-check.xml", document),
                )
        ) {
            is Outcome.Failure -> {
                listOf(imported.error.message)
            }

            is Outcome.Success -> {
                if (imported.value.proposals.singleOrNull() is ReconciliationProposal.Match) {
                    emptyList()
                } else {
                    listOf("The bank statement did not reconcile: ${imported.value.proposals}")
                }
            }
        }
    }

    private fun statementBooking(sent: TransferOverview): String {
        val details = sent.transfer.details
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.08">
              <BkToCstmrStmt>
                <GrpHdr><MsgId>SELF-CHECK</MsgId><CreDtTm>2026-01-01T00:00:00Z</CreDtTm></GrpHdr>
                <Stmt>
                  <Id>SELF-CHECK</Id>
                  <Acct><Id><IBAN>${sent.debtor.iban.value}</IBAN></Id></Acct>
                  <Bal>
                    <Tp><CdOrPrtry><Cd>CLBD</Cd></CdOrPrtry></Tp>
                    <Amt Ccy="EUR">0.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Dt><Dt>${details.requestedExecutionDate}</Dt></Dt>
                  </Bal>
                  <Ntry>
                    <Amt Ccy="EUR">${details.amount.amount.toPlainString()}</Amt><CdtDbtInd>DBIT</CdtDbtInd>
                    <Sts><Cd>BOOK</Cd></Sts><BookgDt><Dt>${details.requestedExecutionDate}</Dt></BookgDt><BkTxCd/>
                    <NtryDtls><TxDtls><Refs><EndToEndId>${details.endToEndId}</EndToEndId></Refs></TxDtls></NtryDtls>
                  </Ntry>
                </Stmt>
              </BkToCstmrStmt>
            </Document>
            """.trimIndent()
    }
}
