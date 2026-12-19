package io.github.dromero001.sepaledger.infrastructure.iso20022

import io.github.dromero001.sepaledger.application.CreditTransferTransaction
import io.github.dromero001.sepaledger.application.PaymentBatch
import io.github.dromero001.sepaledger.application.PaymentInstruction
import io.github.dromero001.sepaledger.domain.account.PartyName
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.money.Money
import java.io.ByteArrayOutputStream
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.xml.stream.XMLOutputFactory
import javax.xml.stream.XMLStreamWriter

/**
 * Renders a [PaymentBatch] as a customer credit transfer initiation message, pain.001.001.09, following the EPC
 * SEPA Credit Transfer implementation guidelines: service level SEPA, charges shared (SLEV), one PmtInf per execution
 * date, the creditor's BIC only when known.
 */
object Pain001Document {
    /** CreDtTm in UTC to the second, such as 2026-12-19T10:15:30Z. */
    private val creationTime = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.UTC)

    fun render(batch: PaymentBatch): ByteArray {
        val output = ByteArrayOutputStream()
        val xml = IndentingXmlWriter(XMLOutputFactory.newFactory().createXMLStreamWriter(output, Charsets.UTF_8.name()))
        xml.document(Pain001Schema.NAMESPACE) {
            element("CstmrCdtTrfInitn") {
                groupHeader(batch)
                batch.instructions.forEach { paymentInformation(it) }
            }
        }
        return output.toByteArray()
    }

    private fun IndentingXmlWriter.groupHeader(batch: PaymentBatch) =
        element("GrpHdr") {
            leaf("MsgId", batch.messageId.value)
            leaf("CreDtTm", creationTime.format(batch.createdAt.truncatedTo(ChronoUnit.SECONDS)))
            leaf("NbOfTxs", batch.numberOfTransactions.toString())
            leaf("CtrlSum", batch.controlSum.decimal())
            element("InitgPty") { leaf("Nm", batch.initiatingParty.value) }
        }

    private fun IndentingXmlWriter.paymentInformation(instruction: PaymentInstruction) =
        element("PmtInf") {
            leaf("PmtInfId", instruction.id)
            leaf("PmtMtd", "TRF")
            leaf("NbOfTxs", instruction.numberOfTransactions.toString())
            leaf("CtrlSum", instruction.controlSum.decimal())
            element("PmtTpInf") { element("SvcLvl") { leaf("Cd", "SEPA") } }
            element("ReqdExctnDt") { leaf("Dt", instruction.requestedExecutionDate.toString()) }
            party("Dbtr", instruction.debtor.name, instruction.debtor.address)
            element("DbtrAcct") { element("Id") { leaf("IBAN", instruction.debtor.iban.value) } }
            element("DbtrAgt") { element("FinInstnId") { leaf("BICFI", instruction.debtor.bic.value) } }
            leaf("ChrgBr", "SLEV")
            instruction.transactions.forEach { creditTransfer(it) }
        }

    private fun IndentingXmlWriter.creditTransfer(transaction: CreditTransferTransaction) =
        element("CdtTrfTxInf") {
            element("PmtId") { leaf("EndToEndId", transaction.endToEndId.value) }
            element("Amt") {
                leaf("InstdAmt", transaction.amount.decimal(), "Ccy" to transaction.amount.currency.currencyCode)
            }
            transaction.creditor.bic?.let { bic ->
                element("CdtrAgt") { element("FinInstnId") { leaf("BICFI", bic.value) } }
            }
            party("Cdtr", transaction.creditor.name, transaction.creditor.address)
            element("CdtrAcct") { element("Id") { leaf("IBAN", transaction.creditor.iban.value) } }
            transaction.remittanceInformation?.let { remittance ->
                element("RmtInf") { leaf("Ustrd", remittance.value) }
            }
        }

    /** A party's name and, when known, its structured address in the order of PostalAddress24. */
    private fun IndentingXmlWriter.party(
        element: String,
        name: PartyName,
        address: PostalAddress?,
    ) = element(element) {
        leaf("Nm", name.value)
        address?.let {
            element("PstlAdr") {
                it.streetName?.let { street -> leaf("StrtNm", street) }
                it.buildingNumber?.let { number -> leaf("BldgNb", number) }
                it.postCode?.let { code -> leaf("PstCd", code) }
                leaf("TwnNm", it.townName)
                leaf("Ctry", it.country)
            }
        }
    }

    private fun Money.decimal(): String = amount.toPlainString()
}

/** A thin layer over StAX that writes one element per line, indented, so that the files are readable. */
private class IndentingXmlWriter(
    private val writer: XMLStreamWriter,
) {
    private var depth = 0

    fun document(
        namespace: String,
        content: IndentingXmlWriter.() -> Unit,
    ) {
        writer.writeStartDocument(Charsets.UTF_8.name(), "1.0")
        newLine()
        writer.writeStartElement("Document")
        writer.writeDefaultNamespace(namespace)
        nested(content)
        writer.writeEndElement()
        newLine()
        writer.writeEndDocument()
        writer.close()
    }

    fun element(
        name: String,
        content: IndentingXmlWriter.() -> Unit,
    ) {
        indent()
        writer.writeStartElement(name)
        nested(content)
        writer.writeEndElement()
    }

    fun leaf(
        name: String,
        text: String,
        vararg attributes: Pair<String, String>,
    ) {
        indent()
        writer.writeStartElement(name)
        attributes.forEach { (attribute, value) -> writer.writeAttribute(attribute, value) }
        writer.writeCharacters(text)
        writer.writeEndElement()
    }

    private fun nested(content: IndentingXmlWriter.() -> Unit) {
        depth++
        content()
        depth--
        indent()
    }

    private fun indent() {
        newLine()
        writer.writeCharacters(INDENT.repeat(depth))
    }

    private fun newLine() = writer.writeCharacters("\n")

    private companion object {
        const val INDENT = "  "
    }
}
