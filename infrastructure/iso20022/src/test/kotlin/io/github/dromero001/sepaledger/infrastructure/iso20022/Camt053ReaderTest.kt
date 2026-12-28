package io.github.dromero001.sepaledger.infrastructure.iso20022

import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntry
import io.github.dromero001.sepaledger.domain.reconciliation.BankReturn
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.EntryDirection
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.infrastructure.iso20022.Camt053Xml.document
import io.github.dromero001.sepaledger.infrastructure.iso20022.Camt053Xml.entry
import io.github.dromero001.sepaledger.infrastructure.iso20022.Camt053Xml.statement
import io.github.dromero001.sepaledger.infrastructure.iso20022.Camt053Xml.transaction
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.util.HexFormat

class Camt053ReaderTest {
    private val reader = Camt053Reader(Camt053Schema.load())

    private fun read(document: ByteArray) = reader.read(document)

    private fun refusal(document: ByteArray) = read(document).shouldFail().reason

    @Test
    fun `bundles the official camt_053_001_08 schema byte for byte`() {
        val schema = checkNotNull(javaClass.getResource("/iso20022/camt.053.001.08.xsd")).readBytes()

        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(schema)) shouldBe
            "338e9cb0c9989b5181802a7b773eece070d6815fc9d6483ac0579117bc24ccba"
    }

    @Test
    fun `reads the statement's identification, message, creation time and account`() {
        val statement = read(document()).shouldSucceed()

        statement.id shouldBe BankStatementId.parse("STMT-2026-12-21").shouldSucceed()
        statement.messageId shouldBe "CAMT-MSG-1"
        statement.createdAt shouldBe Instant.parse("2026-12-21T17:30:00Z")
        statement.accountIban shouldBe iban("ES9121000418450200051332")
    }

    @Test
    fun `reads an entry with its transaction details`() {
        val statement = read(document()).shouldSucceed()

        statement.entries shouldBe
            listOf(
                BankEntry(
                    reference = "BANK-REF-1",
                    direction = EntryDirection.DEBIT,
                    amount = eur("2400.00"),
                    booked = true,
                    bookingDate = LocalDate.parse("2026-12-21"),
                    endToEndId = "BB-2026-031",
                    creditorAccount = "CH9300762011623852957",
                    creditorName = "Bergblick Uhren AG",
                    remittanceInformation = "Watch movements, order 31",
                    servicerReference = "BANK-REF-1",
                ),
            )
    }

    @Test
    fun `reads a batch-booked entry as one bank entry per transaction, each with its own amount`() {
        val batch =
            entry(
                amount = "3000.00",
                details =
                    transaction(endToEndId = "E2E-1", amount = "1000.00") +
                        transaction(endToEndId = "E2E-2", amount = "2000.00"),
            )

        val entries = read(document(statement(entries = batch))).shouldSucceed().entries

        entries.map { it.endToEndId to it.amount } shouldBe listOf("E2E-1" to eur("1000.00"), "E2E-2" to eur("2000.00"))
        entries.map { it.reference }.toSet() shouldBe setOf("BANK-REF-1")
    }

    @Test
    fun `refuses a batch-booked entry whose transactions do not say their amounts`() {
        val batch = entry(details = transaction(endToEndId = "E2E-1") + transaction(endToEndId = "E2E-2"))

        refusal(document(statement(entries = batch))) shouldBe
            "Entry BANK-REF-1 books 2 transactions, and not every one gives its amount"
    }

    @Test
    fun `reads an entry without transaction details as a bank entry without end-to-end id`() {
        val fee = entry(amount = "12.50", reference = "FEES-DEC", details = "")

        read(document(statement(entries = fee))).shouldSucceed().entries.single() shouldBe
            BankEntry(
                "FEES-DEC",
                EntryDirection.DEBIT,
                eur("12.50"),
                true,
                LocalDate.parse("2026-12-21"),
                null,
                null,
                null,
                null,
                servicerReference = "FEES-DEC",
            )
    }

    @Test
    fun `reads credits, pending entries, booking date-times and several lines of remittance information`() {
        val entries =
            entry(direction = "CRDT", details = transaction(remittance = listOf("Part one,", "part two"))) +
                entry(status = "PDNG", bookingDate = null) +
                entry(bookingDate = "<DtTm>2026-12-22T09:15:00+01:00</DtTm>")

        val read = read(document(statement(entries = entries))).shouldSucceed().entries

        read[0].direction shouldBe EntryDirection.CREDIT
        read[0].remittanceInformation shouldBe "Part one, part two"
        read[1].booked shouldBe false
        read[1].bookingDate shouldBe null
        read[2].bookingDate shouldBe LocalDate.parse("2026-12-22")
    }

    @Test
    fun `takes the message's creation time when the statement has none, and UTC when there is no offset`() {
        read(document(statement(createdAt = null))).shouldSucceed().createdAt shouldBe
            Instant.parse("2026-12-21T18:00:00Z")
        read(document(statement(createdAt = "2026-12-21T19:00:00"))).shouldSucceed().createdAt shouldBe
            Instant.parse("2026-12-21T19:00:00Z")
    }

    @Test
    fun `refuses a file that is not XML`() {
        refusal("%PDF-1.7".toByteArray()) shouldStartWith "Line 1, column 1:"
    }

    @Test
    fun `refuses a document that breaks the schema, saying where and why`() {
        val withoutStatus = document().toString(Charsets.UTF_8).replace("<Sts><Cd>BOOK</Cd></Sts>", "")

        val reason = refusal(withoutStatus.toByteArray())

        reason shouldContain "Line "
        reason shouldContain "cvc-complex-type.2.4.a"
        reason shouldContain "BookgDt"
    }

    @Test
    fun `refuses any document type declaration, so no entity is ever expanded or fetched`() {
        val withEntity =
            document(
                prolog =
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <!DOCTYPE Document [<!ENTITY secret SYSTEM "file:///etc/hostname">]>""",
            )

        refusal(withEntity) shouldContain "DOCTYPE"
    }

    @Test
    fun `refuses a message with several statements`() {
        val two = statement(id = "STMT-1") + statement(id = "STMT-2")

        refusal(document(statements = two)) shouldBe
            "The message holds 2 statements; import a file with one statement"
    }

    @Test
    fun `refuses an account without an IBAN`() {
        val other = "<Othr><Id>0123456789</Id></Othr>"

        refusal(document(statement(account = other))) shouldBe "The statement's account is not identified by an IBAN"
    }

    @Test
    fun `refuses an amount with more decimals than its currency has, never rounding it`() {
        val entry = entry(amount = "2400.005")

        refusal(document(statement(entries = entry))) shouldContain "2400.005"
    }

    @Test
    fun `refuses a currency the JDK does not know`() {
        val entry = entry(currency = "XYZ")

        refusal(document(statement(entries = entry))) shouldStartWith "Unknown currency XYZ"
    }

    @Test
    fun `reads an entry of zero, which the schema allows, instead of failing`() {
        val zero = entry(amount = "0.00", details = transaction(amount = "0.00"))

        read(document(statement(entries = zero)))
            .shouldSucceed()
            .entries
            .single()
            .amount shouldBe eur("0.00")
    }

    @Test
    fun `reads every date and time the schema allows, with offsets on dates, Z, and midnight written as 24 00`() {
        val entries =
            entry(bookingDate = "<Dt>2026-12-20+01:00</Dt>") +
                entry(bookingDate = "<Dt>2026-12-20Z</Dt>") +
                entry(bookingDate = "<DtTm>2026-12-20T24:00:00</DtTm>")

        val read = read(document(statement(entries = entries, createdAt = "2026-12-21T24:00:00Z"))).shouldSucceed()

        // XML Schema: 24:00:00 is the end of the day, the same instant as 00:00:00 of the next day.
        read.entries.map { it.bookingDate.toString() } shouldBe listOf("2026-12-20", "2026-12-20", "2026-12-21")
        read.createdAt shouldBe Instant.parse("2026-12-22T00:00:00Z")
    }

    @Test
    fun `takes the value date when the bank gives no booking date`() {
        val entry = entry(bookingDate = null, valueDate = "<Dt>2026-12-22</Dt>")

        read(document(statement(entries = entry)))
            .shouldSucceed()
            .entries
            .single()
            .bookingDate shouldBe
            LocalDate.parse("2026-12-22")
    }

    @Test
    fun `refuses a batch-booked entry whose transactions do not add up to the amount booked`() {
        val batch =
            entry(
                amount = "3000.00",
                details =
                    transaction(endToEndId = "E2E-1", amount = "1000.00") +
                        transaction(endToEndId = "E2E-2", amount = "1500.00"),
            )

        refusal(document(statement(entries = batch))) shouldBe
            "Entry BANK-REF-1 books 3000.00 EUR, but its transactions add up to 2500.00 EUR"
    }

    @Test
    fun `an entry books its own amount, whatever its only transaction says`() {
        val entry = entry(amount = "300.00", details = transaction(amount = "100.00"))

        read(document(statement(entries = entry)))
            .shouldSucceed()
            .entries
            .single()
            .amount shouldBe eur("300.00")
    }

    @Test
    fun `reads that an entry is the reversal of another`() {
        val reversal = entry().replace("</CdtDbtInd>", "</CdtDbtInd><RvslInd>true</RvslInd>")
        val entries = read(document(statement(entries = reversal + entry()))).shouldSucceed().entries

        entries.map { it.reversal } shouldBe listOf(true, false)
    }

    @Test
    fun `refuses one page of a longer statement, which would leave entries out without a word`() {
        fun page(
            number: Int,
            last: Boolean,
        ) = document(
            statement().replaceFirst(
                "</Id>",
                "</Id><StmtPgntn><PgNb>$number</PgNb><LastPgInd>$last</LastPgInd></StmtPgntn>",
            ),
        )

        refusal(page(1, last = false)) shouldContain "page 1"
        refusal(page(2, last = true)) shouldContain "page 2"
        read(page(1, last = true)).shouldSucceed()
    }

    @Test
    fun `refuses an encoding it does not know`() {
        refusal(document(prolog = """<?xml version="1.0" encoding="FOO"?>""")) shouldContain "FOO"
    }

    @Test
    fun `reads that an entry is a return, with the bank's reason when it is a code`() {
        fun withReturn(reason: String) =
            entry(direction = "CRDT", details = transaction().replace("</TxDtls>", "<RtrInf>$reason</RtrInf></TxDtls>"))
        val entries =
            withReturn("<Rsn><Cd>AC04</Cd></Rsn>") + withReturn("<Rsn><Prtry>closed</Prtry></Rsn>") + withReturn("") +
                entry(direction = "CRDT")

        read(document(statement(entries = entries))).shouldSucceed().entries.map { it.returned } shouldBe
            listOf(BankReturn("AC04"), BankReturn(null), BankReturn(null), null)
    }
}
