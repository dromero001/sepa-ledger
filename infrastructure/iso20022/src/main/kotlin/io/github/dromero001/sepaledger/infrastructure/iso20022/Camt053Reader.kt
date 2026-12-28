package io.github.dromero001.sepaledger.infrastructure.iso20022

import io.github.dromero001.sepaledger.application.UnreadableBankStatement
import io.github.dromero001.sepaledger.application.port.BankStatementReader
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntry
import io.github.dromero001.sepaledger.domain.reconciliation.BankReturn
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.EntryDirection
import io.github.dromero001.sepaledger.domain.success
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.ErrorHandler
import org.xml.sax.SAXParseException
import java.io.ByteArrayInputStream
import java.io.IOException
import java.math.BigDecimal
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.util.Currency
import javax.xml.XMLConstants
import javax.xml.datatype.DatatypeConstants
import javax.xml.datatype.DatatypeFactory
import javax.xml.datatype.XMLGregorianCalendar
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Reads camt.053.001.08 bank statements (ADR 13). A file is refused, with the reason, unless it is well-formed XML
 * without any document type declaration (so no entity is ever expanded or fetched), valid against the official
 * schema, and holds exactly one statement of an account identified by an IBAN, with amounts its currency can hold.
 */
class Camt053Reader(
    private val schema: Camt053Schema,
) : BankStatementReader {
    override fun read(document: ByteArray): Outcome<UnreadableBankStatement, BankStatement> {
        val xml =
            try {
                parse(document)
            } catch (notReadable: SAXParseException) {
                return unreadable(Iso20022Schema.describe(notReadable))
            } catch (notDecodable: IOException) {
                // The bytes are in memory: this is an encoding the JDK does not know, or bytes that are not in it.
                return unreadable("Its text cannot be read: ${notDecodable.message}")
            }
        schema.validate(document).firstOrNull()?.let { return unreadable(it) }
        return try {
            success(statementOf(xml.documentElement))
        } catch (refused: Refused) {
            unreadable(refused.reason)
        }
    }

    private fun unreadable(reason: String) = failure(UnreadableBankStatement(reason))

    private fun parse(document: ByteArray): Document =
        DocumentBuilderFactory
            .newInstance()
            .apply {
                isNamespaceAware = true
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "")
                setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
                isExpandEntityReferences = false
            }.newDocumentBuilder()
            .apply { setErrorHandler(Silently) }
            .parse(ByteArrayInputStream(document))

    private fun statementOf(root: Element): BankStatement {
        val message = root.child("BkToCstmrStmt")
        val statements = message.children("Stmt")
        if (statements.size != 1) {
            refuse("The message holds ${statements.size} statements; import a file with one statement")
        }
        val statement = statements.single()
        val header = message.child("GrpHdr")
        refusePartOfAStatement(header.optional("MsgPgntn"))
        refusePartOfAStatement(statement.optional("StmtPgntn"))
        val iban =
            statement
                .child("Acct")
                .child("Id")
                .optional("IBAN")
                ?.text()
                ?: refuse("The statement's account is not identified by an IBAN")
        return BankStatement(
            id = BankStatementId.parse(statement.child("Id").text()).getOrElse { refuse(it.message) },
            messageId = header.child("MsgId").text(),
            createdAt = instant((statement.optional("CreDtTm") ?: header.child("CreDtTm")).text()),
            accountIban = Iban.parse(iban).getOrElse { refuse("The statement's account: ${it.message}") },
            entries = statement.children("Ntry").flatMap(::entriesOf),
        )
    }

    /** Pages of one statement share its id: importing one would leave the others out, and refuse them afterwards. */
    private fun refusePartOfAStatement(pagination: Element?) {
        val page = pagination?.child("PgNb")?.text() ?: return
        val last = pagination.child("LastPgInd").text() in setOf("true", "1")
        if (page.toBigInteger() != BigInteger.ONE || !last) {
            refuse("The file is page $page of a longer statement; ask the bank for the statement in one file")
        }
    }

    /** One bank entry per transaction of the entry, or one for the entry itself when it details none. */
    private fun entriesOf(entry: Element): List<BankEntry> {
        val amount = money(entry.child("Amt"))
        val reference = (entry.optional("AcctSvcrRef") ?: entry.optional("NtryRef"))?.text()
        val booked = entry.child("Sts").optional("Cd")?.text() == "BOOK"
        // The value date stands in when the bank gives no booking date, so that the date rule always has a date.
        val bookingDate = (entry.optional("BookgDt") ?: entry.optional("ValDt"))?.let(::date)
        val direction = direction(entry.child("CdtDbtInd").text())
        val servicerReference = entry.optional("AcctSvcrRef")?.text()
        val reversal = entry.optional("RvslInd")?.text() in setOf("true", "1")
        val transactions = entry.children("NtryDtls").flatMap { it.children("TxDtls") }
        val bankEntry = { transactionAmount: Money, transaction: Element? ->
            val parties = transaction?.optional("RltdPties")
            BankEntry(
                reference = reference,
                direction = transaction?.optional("CdtDbtInd")?.text()?.let(::direction) ?: direction,
                amount = transactionAmount,
                booked = booked,
                bookingDate = bookingDate,
                endToEndId = transaction?.optional("Refs")?.optional("EndToEndId")?.text(),
                creditorAccount = parties?.optional("CdtrAcct")?.let(::ibanOf),
                creditorName =
                    parties
                        ?.optional("Cdtr")
                        ?.optional("Pty")
                        ?.optional("Nm")
                        ?.text(),
                remittanceInformation =
                    transaction
                        ?.optional("RmtInf")
                        ?.children("Ustrd")
                        ?.joinToString(" ") { it.text() }
                        ?.takeIf { it.isNotEmpty() },
                reversal = reversal,
                servicerReference = servicerReference,
                returned = transaction?.optional("RtrInf")?.let(::returnOf),
            )
        }
        return when (transactions.size) {
            // What the bank booked is the entry's amount: if its only transaction says another, the difference shows.
            0, 1 -> {
                listOf(bankEntry(amount, transactions.singleOrNull()))
            }

            else -> {
                val amounts = transactions.map(::transactionAmount)
                if (amounts.any { it == null }) {
                    refuse(
                        "Entry ${reference ?: "without reference"} books ${transactions.size} transactions, " +
                            "and not every one gives its amount",
                    )
                }
                val entries =
                    transactions.zip(
                        amounts,
                    ) { transaction, own -> bankEntry(checkNotNull(own), transaction) }
                checkBatchTotal(reference, amount, direction, entries)
                entries
            }
        }
    }

    /** The reason of a return only counts when it is a code: a bank's own words are not one we could record. */
    private fun returnOf(information: Element) = BankReturn(information.optional("Rsn")?.optional("Cd")?.text())

    /** The IBAN that identifies an account, if it is an IBAN that does. */
    private fun ibanOf(account: Element): String? = account.child("Id").optional("IBAN")?.text()

    private fun transactionAmount(transaction: Element): Money? =
        (
            transaction.optional("Amt")
                ?: transaction.optional("AmtDtls")?.optional("TxAmt")?.optional("Amt")
        )?.let(::money)
}

/** The transactions of a batch-booked entry must add up to what the entry booked, in its currency. */
private fun checkBatchTotal(
    reference: String?,
    booked: Money,
    direction: EntryDirection,
    entries: List<BankEntry>,
) {
    val name = "Entry ${reference ?: "without reference"}"
    if (entries.any { it.amount.currency != booked.currency }) {
        refuse("$name books its transactions in another currency than ${booked.currency.currencyCode}")
    }
    val total =
        entries.fold(BigDecimal.ZERO) { sum, entry ->
            if (entry.direction == direction) sum + entry.amount.amount else sum - entry.amount.amount
        }
    if (total.compareTo(booked.amount) != 0) {
        val added = Money.of(total, booked.currency).getOrElse { refuse(it.message) }
        refuse("$name books $booked, but its transactions add up to $added")
    }
}

private fun money(amount: Element): Money {
    val text = amount.text()
    val currency =
        try {
            Currency.getInstance(amount.getAttribute("Ccy"))
        } catch (unknown: IllegalArgumentException) {
            refuse("Unknown currency ${amount.getAttribute("Ccy")}: ${unknown.message}")
        }
    return Money.of(BigDecimal(text), currency).getOrElse { refuse("Amount $text: ${it.message}") }
}

private fun direction(code: String) = if (code == "CRDT") EntryDirection.CREDIT else EntryDirection.DEBIT

// Dates and times are read with the XML Schema's own lexical rules (javax.xml.datatype), which accept everything the
// schema does: an offset on a date (`2026-12-20+01:00`), `Z`, and midnight written as `24:00:00`.
private val datatypes: DatatypeFactory = DatatypeFactory.newInstance()

private fun calendar(text: String): XMLGregorianCalendar =
    try {
        datatypes.newXMLGregorianCalendar(text)
    } catch (invalid: IllegalArgumentException) {
        refuse("'$text' is not a date: ${invalid.message}")
    }

/** A booking date given as a date, or as a date and time: the date as the bank wrote it. */
private fun date(choice: Element): LocalDate {
    val written = calendar((choice.optional("Dt") ?: choice.child("DtTm")).text())
    return LocalDate.of(written.year, written.month, written.day)
}

/** An `xs:dateTime`; one without an offset is taken as UTC. */
private fun instant(text: String): Instant {
    val time = calendar(text)
    if (time.timezone == DatatypeConstants.FIELD_UNDEFINED) time.timezone = 0
    return time.toGregorianCalendar().toInstant()
}

private fun Element.children(name: String): List<Element> =
    (0 until childNodes.length)
        .map { childNodes.item(it) }
        .filterIsInstance<Element>()
        .filter { it.namespaceURI == Camt053Schema.NAMESPACE && it.localName == name }

private fun Element.optional(name: String): Element? = children(name).firstOrNull()

private fun refuse(reason: String): Nothing = throw Refused(reason)

/** A child the schema makes mandatory: the document has been validated, so it is there. */
private fun Element.child(name: String): Element = checkNotNull(optional(name)) { "Missing $name in $localName" }

private fun Element.text(): String = textContent.trim()

/** Reports nothing on standard error, as the JDK's default handler does: every problem becomes the refusal. */
private object Silently : ErrorHandler {
    override fun warning(exception: SAXParseException) = Unit

    override fun error(exception: SAXParseException) = throw exception

    override fun fatalError(exception: SAXParseException) = throw exception
}

/** A valid document that cannot be read as a statement of ours, for [reason]. */
private class Refused(
    val reason: String,
) : RuntimeException(reason, null, false, false)
