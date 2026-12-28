package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.EXTERNAL
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.SEPA_CLEARING
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntry
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankReturn
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.EntryDirection
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.AlreadyReturned
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.AlreadySettled
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.RejectReason.CLOSED_ACCOUNT_NUMBER
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferError
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class ReturnTransferTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()

    private fun settled(amount: String = "300.00"): Transfer {
        val sent = app.givenSentTransfer(debtor, creditor, amount = eur(amount))
        return app.settleTransfer.execute(SettleTransfer(sent.id)).shouldSucceed()
    }

    private fun givenStatement(
        id: String,
        vararg entries: BankEntry,
    ): BankStatementId {
        val statementId = BankStatementId.parse(id).shouldSucceed()
        val document = "<Document>$id</Document>".toByteArray()
        val createdAt = Instant.parse("2026-12-23T18:00:00Z")
        app.bankStatementReader.willRead(
            document,
            BankStatement(statementId, "MSG-$id", createdAt, debtor.iban, entries.toList()),
        )
        app.importBankStatement.execute(ImportBankStatement("$id.xml", document)).shouldSucceed()
        return statementId
    }

    private fun givingBack(transfer: Transfer) =
        bankEntry(transfer, creditor).copy(
            direction = EntryDirection.CREDIT,
            returned = BankReturn("AC04"),
            servicerReference = "RETURN-1",
        )

    @Test
    fun `brings the money of a settled transfer back into the account, keeping the settlement on record`() {
        val transfer = settled()

        val returned = app.returnTransfer.execute(ReturnTransfer(transfer.id, CLOSED_ACCOUNT_NUMBER)).shouldSucceed()

        returned.status shouldBe TransferStatus.RETURNED
        returned.returnReason shouldBe CLOSED_ACCOUNT_NUMBER
        app.transfers.findById(transfer.id) shouldBe returned
        app.ledger.balanceOf(LedgerAccount.Own(debtor.id), EUR) shouldBe eur("1000.00")
        app.ledger.balanceOf(EXTERNAL, EUR) shouldBe eur("0.00")
        app.ledger.balanceOf(SEPA_CLEARING, EUR) shouldBe eur("0.00")
        app.ledger
            .entriesFor(transfer.id)
            .last()
            .description shouldBe "Transfer INV-2026-0042 returned: AC04 Account closed"
        app.auditLog
            .findAll()
            .last()
            .message shouldBe "Returned transfer ${transfer.id} of 300.00 EUR (AC04 Account closed)"
    }

    @Test
    fun `returns only what was settled, and only once`() {
        val sent = app.givenSentTransfer(debtor, creditor)
        val transfer = settled()
        app.returnTransfer.execute(ReturnTransfer(transfer.id, CLOSED_ACCOUNT_NUMBER)).shouldSucceed()

        app.returnTransfer.execute(ReturnTransfer(sent.id, CLOSED_ACCOUNT_NUMBER)).shouldFail() shouldBe
            TransitionNotAllowed(TransferError.IllegalTransition(TransferStatus.SENT, TransferStatus.RETURNED))
        app.returnTransfer.execute(ReturnTransfer(transfer.id, CLOSED_ACCOUNT_NUMBER)).shouldFail() shouldBe
            TransitionNotAllowed(TransferError.IllegalTransition(TransferStatus.RETURNED, TransferStatus.RETURNED))
        app.ledger.balanceOf(LedgerAccount.Own(debtor.id), EUR) shouldBe eur("900.00")
    }

    @Test
    fun `needs an existing transfer`() {
        val unknown = TransferId(UUID(9, 9))

        app.returnTransfer.execute(ReturnTransfer(unknown, CLOSED_ACCOUNT_NUMBER)).shouldFail() shouldBe
            TransferNotFound(unknown)
    }

    @Test
    fun `records the bank entry that gave the money back, and then that statement and later ones agree`() {
        val transfer = settled()
        val entry = BankEntryReference(givenStatement("DAILY", bankEntry(transfer, creditor), givingBack(transfer)), 2)

        app.returnTransfer.execute(ReturnTransfer(transfer.id, CLOSED_ACCOUNT_NUMBER, entry)).shouldSucceed()

        app.returns.findAll() shouldBe mapOf(transfer.id to entry)
        app.returns.findBankReferences() shouldBe mapOf(transfer.id to "RETURN-1")
        app.settlements.findAll() shouldBe emptyMap()
        val daily =
            app.reconcileBankStatement
                .execute(debtor.id, entry.statementId)
                .shouldSucceed()
                .proposals
        daily[0].shouldBeInstanceOf<AlreadySettled>()
        daily[1].shouldBeInstanceOf<AlreadyReturned>()
        val monthly = givenStatement("MONTHLY", givingBack(transfer))
        app.reconcileBankStatement
            .execute(debtor.id, monthly)
            .shouldSucceed()
            .proposals
            .single()
            .shouldBeInstanceOf<AlreadyReturned>()
    }

    @Test
    fun `refuses a bank entry that does not give this transfer back`() {
        val transfer = settled()
        val other = settled("120.00")
        val statement = givenStatement("STMT-1", bankEntry(transfer, creditor), givingBack(transfer))
        val payment = BankEntryReference(statement, 1)
        val back = BankEntryReference(statement, 2)
        val beyond = BankEntryReference(statement, 3)

        app.returnTransfer.execute(ReturnTransfer(transfer.id, CLOSED_ACCOUNT_NUMBER, payment)).shouldFail() shouldBe
            BankEntryDoesNotMatch(payment, transfer.id)
        app.returnTransfer.execute(ReturnTransfer(other.id, CLOSED_ACCOUNT_NUMBER, back)).shouldFail() shouldBe
            BankEntryDoesNotMatch(back, other.id)
        app.returnTransfer.execute(ReturnTransfer(transfer.id, CLOSED_ACCOUNT_NUMBER, beyond)).shouldFail() shouldBe
            BankEntryNotFound(beyond)
        app.returnTransfer.execute(ReturnTransfer(transfer.id, CLOSED_ACCOUNT_NUMBER, back)).shouldSucceed()
        app.returnTransfer.execute(ReturnTransfer(other.id, CLOSED_ACCOUNT_NUMBER, back)).shouldFail() shouldBe
            BankEntryAlreadyReturnedATransfer(back, transfer.id)
        app.transfers.findById(other.id) shouldBe other
    }

    @Test
    fun `a return is no evidence of a payment`() {
        val sent = app.givenSentTransfer(debtor, creditor)
        val back = BankEntryReference(givenStatement("STMT-1", givingBack(sent)), 1)

        app.settleTransfer.execute(SettleTransfer(sent.id, back)).shouldFail() shouldBe
            BankEntryDoesNotMatch(back, sent.id)
    }
}
