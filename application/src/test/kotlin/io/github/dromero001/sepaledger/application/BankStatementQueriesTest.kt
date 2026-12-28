package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntry
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntryReference
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.Difference
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.AlreadySettled
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Match
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Mismatch
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant

class BankStatementQueriesTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("5000.00"))
    private val creditor = app.givenCounterparty()
    private val sent = app.givenSentTransfer(debtor, creditor, amount = eur("300.00"))

    private fun imported(
        id: String,
        account: Iban = debtor.iban,
        entries: List<BankEntry> = listOf(bankEntry(sent, creditor)),
    ): BankStatementReconciliation {
        val statement =
            BankStatement(
                id = BankStatementId.parse(id).shouldSucceed(),
                messageId = "MSG-$id",
                createdAt = Instant.parse("2026-12-21T18:00:00Z"),
                accountIban = account,
                entries = entries,
            )
        val document = "<Document>$id</Document>".toByteArray()
        app.bankStatementReader.willRead(document, statement)
        return app.importBankStatement.execute(ImportBankStatement("$id.xml", document)).shouldSucceed()
    }

    @Test
    fun `reconciles a stored statement again, so a settled transfer reads as already settled`() {
        val first = imported("STMT-1")
        val entry = first.proposals.single().entry
        first.proposals shouldBe listOf(Match(entry, sent))
        val settled = app.settleTransfer.execute(SettleTransfer(sent.id)).shouldSucceed()

        val again = app.reconcileBankStatement.execute(debtor.id, first.statement.statementId).shouldSucceed()

        again shouldBe first.copy(proposals = listOf(AlreadySettled(entry, settled)))
    }

    @Test
    fun `reads the stored file outside the read transaction, which takes the write lock in SQLite`() {
        val imported = imported("STMT-1")
        val transactions = app.transactions as DirectTransactionRunner
        var readInTransaction: Boolean? = null
        app.bankStatementReader.onRead = { readInTransaction = transactions.isActive }

        app.reconcileBankStatement.execute(debtor.id, imported.statement.statementId).shouldSucceed()

        readInTransaction shouldBe false
    }

    @Test
    fun `does not let a later statement take a transfer settled from an earlier one, and flags a second booking`() {
        val first = imported("STMT-1")
        val entry = BankEntryReference(first.statement.statementId, 1)
        val settled = app.settleTransfer.execute(SettleTransfer(sent.id, entry)).shouldSucceed()

        // Another booking: the bank gives it another reference of its own.
        val again = bankEntry(sent, creditor).copy(servicerReference = "BANK-2")
        val second = imported("STMT-2", entries = listOf(again))

        second.proposals shouldBe
            listOf(
                Mismatch(
                    second.proposals.single().entry,
                    settled,
                    listOf(Difference.SettledFromAnotherEntry(entry)),
                ),
            )
        app.reconcileBankStatement
            .execute(debtor.id, first.statement.statementId)
            .shouldSucceed()
            .proposals shouldBe
            listOf(AlreadySettled(first.proposals.single().entry, settled))
    }

    @Test
    fun `says when there is no such statement`() {
        val unknown = BankStatementId.parse("NOPE").shouldSucceed()

        app.reconcileBankStatement.execute(debtor.id, unknown).shouldFail() shouldBe
            BankStatementNotFound(debtor.id, unknown)
    }

    @Test
    fun `lists the imported statements, the newest first, with their accounts`() {
        val other = app.givenAccount()
        val first = imported("STMT-1")
        val second = imported("STMT-2", account = other.iban, entries = emptyList())

        app.listBankStatements.execute() shouldBe
            listOf(
                BankStatementOverview(second.statement, other),
                BankStatementOverview(first.statement, debtor),
            )
    }

    @Test
    fun `reports a stored statement that can no longer be read as a failure, not as a proposal`() {
        val stored = checkNotNull(app.bankStatements.find(debtor.id, imported("STMT-1").statement.statementId))
        val damaged =
            stored.copy(
                statementId = BankStatementId.parse("STMT-2").shouldSucceed(),
                document = BankStatementDocument(byteArrayOf(1)),
            )
        app.transactions.inTransaction { app.bankStatements.add(damaged) }

        shouldThrow<IllegalStateException> { app.reconcileBankStatement.execute(debtor.id, damaged.statementId) }
            .message shouldBe "Stored statement STMT-2 cannot be read: ${FakeBankStatementReader.UNREADABLE}"
    }
}
