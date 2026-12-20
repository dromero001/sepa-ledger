package io.github.dromero001.sepaledger.mcp

import io.github.dromero001.sepaledger.application.BankStatementNotFound
import io.github.dromero001.sepaledger.application.ImportBankStatement
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.application.bankEntry
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntry
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.EntryDirection
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate

class BankStatementToolsTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("5000.00"))
    private val creditor = app.givenCounterparty()
    private val sent = app.givenSentTransfer(debtor, creditor, amount = eur("300.00"))
    private val fee =
        BankEntry(
            reference = "FEES-DEC",
            direction = EntryDirection.DEBIT,
            amount = eur("12.50"),
            booked = true,
            bookingDate = LocalDate.parse("2026-12-21"),
            endToEndId = null,
            creditorAccount = null,
            creditorName = null,
            remittanceInformation = "Account fees December",
        )

    init {
        val document = "<Document>STMT-1</Document>".toByteArray()
        app.bankStatementReader.willRead(
            document,
            BankStatement(
                id = BankStatementId.parse("STMT-1").shouldSucceed(),
                messageId = "MSG-1",
                createdAt = Instant.parse("2026-12-21T18:00:00Z"),
                accountIban = debtor.iban,
                entries = listOf(bankEntry(sent, creditor), bankEntry(sent, creditor).copy(amount = eur("1.00")), fee),
            ),
        )
        app.importBankStatement.execute(ImportBankStatement("statement.xml", document)).shouldSucceed()
    }

    @Test
    fun `lists the imported bank statements`() {
        app.callTool("list_bank_statements").shouldSucceed() shouldBe
            json(
                """
                {"bank_statements": [{
                  "account": {"id": "${debtor.id}", "name": "Acme Industrial SL", "iban": "${debtor.iban.value}"},
                  "statement_id": "STMT-1",
                  "message_id": "MSG-1",
                  "created_at": "2026-12-21T18:00:00Z",
                  "imported_at": "2026-12-19T09:00:00Z",
                  "file_name": "statement.xml",
                  "number_of_entries": 3
                }]}
                """,
            )
    }

    @Test
    fun `shows what reconciliation proposes for each entry, and settles nothing`() {
        val answer =
            app
                .callTool("reconcile_bank_statement", """{"account_id": "${debtor.id}", "statement_id": "STMT-1"}""")
                .shouldSucceed()

        answer shouldBe
            json(
                """
                {
                  "statement_id": "STMT-1",
                  "account": {"id": "${debtor.id}", "name": "Acme Industrial SL", "iban": "${debtor.iban.value}"},
                  "proposals": [
                    {"proposal": "MATCH", "transfer_id": "${sent.id}",
                     "explanation": "A person can settle this transfer in the SEPA Ledger desktop application",
                     "entry": {"reference": "BANK-INV-2026-0042", "direction": "DEBIT",
                               "amount": {"amount": "300.00", "currency": "EUR"}, "booked": true,
                               "booking_date": "2026-12-21", "end_to_end_id": "INV-2026-0042",
                               "creditor_account": "DE89370400440532013000", "creditor_name": "Northwind Traders",
                               "remittance_information": "Invoice 2026-0042"}},
                    {"proposal": "UNMATCHED", "explanation": "Its transfer is already matched by another entry of this statement",
                     "entry": {"reference": "BANK-INV-2026-0042", "direction": "DEBIT",
                               "amount": {"amount": "1.00", "currency": "EUR"}, "booked": true,
                               "booking_date": "2026-12-21", "end_to_end_id": "INV-2026-0042",
                               "creditor_account": "DE89370400440532013000", "creditor_name": "Northwind Traders",
                               "remittance_information": "Invoice 2026-0042"}},
                    {"proposal": "UNMATCHED", "explanation": "No end-to-end id to match",
                     "entry": {"reference": "FEES-DEC", "direction": "DEBIT",
                               "amount": {"amount": "12.50", "currency": "EUR"}, "booked": true,
                               "booking_date": "2026-12-21", "remittance_information": "Account fees December"}}
                  ]
                }
                """,
            )
        app.transfers.findById(sent.id)?.status shouldBe TransferStatus.SENT
    }

    @Test
    fun `names each difference of a mismatch`() {
        val document = "<Document>STMT-2</Document>".toByteArray()
        app.bankStatementReader.willRead(
            document,
            BankStatement(
                id = BankStatementId.parse("STMT-2").shouldSucceed(),
                messageId = "MSG-2",
                createdAt = Instant.parse("2026-12-22T18:00:00Z"),
                accountIban = debtor.iban,
                entries = listOf(bankEntry(sent, creditor).copy(amount = eur("310.00"))),
            ),
        )
        app.importBankStatement.execute(ImportBankStatement("statement-2.xml", document)).shouldSucceed()

        val proposal =
            app
                .callTool("reconcile_bank_statement", """{"account_id": "${debtor.id}", "statement_id": "STMT-2"}""")
                .shouldSucceed()["proposals"]
                .toString()

        Json.parseToJsonElement(proposal) shouldBe
            json(
                """
                [{"proposal": "MISMATCH", "transfer_id": "${sent.id}",
                  "differences": ["The bank booked 310.00 EUR; the transfer is for 300.00 EUR"],
                  "explanation": "A person must look at this entry: it disagrees with the transfer",
                  "entry": {"reference": "BANK-INV-2026-0042", "direction": "DEBIT",
                            "amount": {"amount": "310.00", "currency": "EUR"}, "booked": true,
                            "booking_date": "2026-12-21", "end_to_end_id": "INV-2026-0042",
                            "creditor_account": "DE89370400440532013000", "creditor_name": "Northwind Traders",
                            "remittance_information": "Invoice 2026-0042"}}]
                """,
            )
    }

    @Test
    fun `says when there is no such statement`() {
        app
            .callTool("reconcile_bank_statement", """{"account_id": "${debtor.id}", "statement_id": "NOPE"}""")
            .shouldFail() shouldBe BankStatementNotFound(debtor.id, BankStatementId.parse("NOPE").shouldSucceed())
    }

    private fun json(text: String) = Json.parseToJsonElement(text)

    @Test
    fun `warns that file names, message ids and account names in a listing are untrusted data`() {
        LedgerTools(
            app.mcpServices(),
        ).all
            .filter { it.name.endsWith("bank_statements") || it.name.endsWith("statement") }
            .forEach { it.description shouldContain LedgerTools.UNTRUSTED }
    }
}
