package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.EXTERNAL
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.SEPA_CLEARING
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferError
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class SettleTransferTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()

    @Test
    fun `settles a sent transfer, moving its funds from SEPA clearing out of our books`() {
        val sent = app.givenSentTransfer(debtor, creditor, amount = eur("300.00"))

        val settled = app.settleTransfer.execute(SettleTransfer(sent.id)).shouldSucceed()

        settled.status shouldBe TransferStatus.SETTLED
        app.transfers.findById(sent.id) shouldBe settled
        app.ledger.balanceOf(SEPA_CLEARING, EUR) shouldBe eur("0.00")
        app.ledger.balanceOf(EXTERNAL, EUR) shouldBe eur("300.00")
        app.ledger.balanceOf(LedgerAccount.Own(debtor.id), EUR) shouldBe eur("700.00")
        app.ledger.entriesFor(sent.id).size shouldBe 2
    }

    @Test
    fun `settles only transfers that were sent`() {
        val submitted = app.givenSubmittedTransfer(debtor, creditor)

        app.settleTransfer.execute(SettleTransfer(submitted.id)).shouldFail() shouldBe
            TransitionNotAllowed(TransferError.IllegalTransition(TransferStatus.SUBMITTED, TransferStatus.SETTLED))
        app.ledger.entriesFor(submitted.id).size shouldBe 1
    }

    @Test
    fun `needs an existing transfer`() {
        val unknown = TransferId(UUID.fromString("00000000-0000-0000-0000-0000000000ff"))

        app.settleTransfer.execute(SettleTransfer(unknown)).shouldFail() shouldBe TransferNotFound(unknown)
    }

    /** Imports a statement of the debtor's account with [entries] bank entries, all booking [transfer]. */
    private fun givenStatement(
        id: String,
        transfer: Transfer,
        entries: Int = 1,
    ): BankStatementId {
        val statementId = BankStatementId.parse(id).shouldSucceed()
        val document = "<Document>$id</Document>".toByteArray()
        app.bankStatementReader.willRead(
            document,
            BankStatement(
                id = statementId,
                messageId = "MSG-$id",
                createdAt = Instant.parse("2026-12-21T18:00:00Z"),
                accountIban = debtor.iban,
                entries = List(entries) { bankEntry(transfer, creditor) },
            ),
        )
        app.importBankStatement.execute(ImportBankStatement("$id.xml", document)).shouldSucceed()
        return statementId
    }

    @Test
    fun `keeps the bank entry a settlement came from, and records it in the audit log`() {
        val sent = app.givenSentTransfer(debtor, creditor, amount = eur("300.00"))
        val evidence = BankEntryReference(givenStatement("STMT-1", sent), entryNumber = 1)

        app.settleTransfer.execute(SettleTransfer(sent.id, evidence)).shouldSucceed()

        app.settlements.findAll() shouldBe mapOf(sent.id to evidence)
        val record = app.auditLog.findAll().last()
        record.details shouldBe "SettleTransfer(transferId=${sent.id}, bankEntry=statement STMT-1, entry 1)"
        record.message shouldBe "Settled transfer ${sent.id} of 300.00 EUR, as booked in statement STMT-1, entry 1"
    }

    @Test
    fun `refuses a bank entry of a statement that was not imported for the debtor's account`() {
        val sent = app.givenSentTransfer(debtor, creditor)
        val unknown = BankEntryReference(BankStatementId.parse("NOPE").shouldSucceed(), 1)

        app.settleTransfer.execute(SettleTransfer(sent.id, unknown)).shouldFail() shouldBe BankEntryNotFound(unknown)
        app.transfers.findById(sent.id)?.status shouldBe TransferStatus.SENT
    }

    @Test
    fun `refuses an entry number the statement does not have`() {
        val sent = app.givenSentTransfer(debtor, creditor)
        val beyond = BankEntryReference(givenStatement("STMT-1", sent, entries = 2), 3)

        app.settleTransfer.execute(SettleTransfer(sent.id, beyond)).shouldFail() shouldBe BankEntryNotFound(beyond)
    }

    @Test
    fun `refuses to settle a second transfer from a bank entry that already settled one`() {
        val first = app.givenSentTransfer(debtor, creditor)
        val second = app.givenSentTransfer(debtor, creditor)
        val entry = BankEntryReference(givenStatement("STMT-1", first), 1)
        app.settleTransfer.execute(SettleTransfer(first.id, entry)).shouldSucceed()

        app.settleTransfer.execute(SettleTransfer(second.id, entry)).shouldFail() shouldBe
            BankEntryAlreadySettledATransfer(entry, first.id)
        app.transfers.findById(second.id)?.status shouldBe TransferStatus.SENT
    }
}
