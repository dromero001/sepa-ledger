package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.account.address
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.shouldFail
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.TransferError
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class CreateTransferTest {
    private val app = TestApplication()
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()

    @Test
    fun `creates a draft transfer with the requested details`() {
        val command = createTransfer(debtor.id, creditor.id, amount = eur("250.00"))

        val transfer = app.createTransfer.execute(command).shouldSucceed()

        transfer.status shouldBe TransferStatus.DRAFT
        transfer.idempotencyKey shouldBe command.idempotencyKey
        transfer.details.debtorAccountId shouldBe debtor.id
        transfer.details.creditorId shouldBe creditor.id
        transfer.details.amount shouldBe eur("250.00")
        transfer.details.endToEndId shouldBe command.endToEndId
        transfer.details.remittanceInformation shouldBe command.remittanceInformation
        transfer.createdAt shouldBe app.clock.instant()
        app.transfers.findById(transfer.id) shouldBe transfer
    }

    @Test
    fun `moves no money while the transfer is a draft`() {
        val entriesBefore = app.ledger.allEntries()

        app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()

        app.ledger.allEntries() shouldBe entriesBefore
    }

    @Test
    fun `uses NOTPROVIDED as end-to-end id when the payer gives none`() {
        val transfer = app.createTransfer.execute(createTransfer(debtor.id, creditor.id, endToEndId = null))

        transfer.shouldSucceed().details.endToEndId shouldBe EndToEndId.NOT_PROVIDED
    }

    @Test
    fun `records in the audit log that the draft was filled in from the assistant's suggestion`() {
        val command = createTransfer(debtor.id, creditor.id).copy(suggestedByAssistant = true)

        val transfer = app.createTransfer.execute(command).shouldSucceed()

        app.auditLog
            .findAll()
            .last()
            .message shouldBe
            "Created transfer ${transfer.id} of 100.00 EUR, filled in from the assistant's suggestion"
    }

    @Test
    fun `returns the original transfer when the same request is sent again with the same key`() {
        val command = createTransfer(debtor.id, creditor.id, idempotencyKey = "retry-me")

        val first = app.createTransfer.execute(command).shouldSucceed()
        app.clock.now = app.clock.now.plusSeconds(30)
        val second = app.createTransfer.execute(command).shouldSucceed()

        second shouldBe first
        app.transfers.findAll() shouldBe listOf(first)
        val lastRecord = app.auditLog.findAll().last()
        lastRecord.message shouldBe "Transfer ${first.id} already created with this key"
    }

    @Test
    fun `refuses to reuse a key for a different request`() {
        app.createTransfer.execute(createTransfer(debtor.id, creditor.id, idempotencyKey = "k1", amount = eur("10.00")))

        val reused = createTransfer(debtor.id, creditor.id, idempotencyKey = "k1", amount = eur("99.00"))

        app.createTransfer.execute(reused).shouldFail() shouldBe
            CreateTransferError.IdempotencyKeyReused(reused.idempotencyKey)
        app.transfers.findAll().size shouldBe 1
    }

    @Test
    fun `needs an existing debtor account and counterparty`() {
        val unknownAccount = AccountId(UUID.fromString("00000000-0000-0000-0000-0000000000ff"))
        val unknownCounterparty = CounterpartyId(UUID.fromString("00000000-0000-0000-0000-0000000000ff"))

        app.createTransfer.execute(createTransfer(unknownAccount, creditor.id)).shouldFail() shouldBe
            CreateTransferError.DebtorAccountNotFound(unknownAccount)
        app.createTransfer.execute(createTransfer(debtor.id, unknownCounterparty)).shouldFail() shouldBe
            CreateTransferError.CounterpartyNotFound(unknownCounterparty)
    }

    @Test
    fun `applies the rules of a transfer, such as a positive amount`() {
        app.createTransfer.execute(createTransfer(debtor.id, creditor.id, amount = eur("0.00"))).shouldFail() shouldBe
            CreateTransferError.InvalidTransfer(TransferError.AmountNotPositive)
    }

    @Test
    fun `judges the execution date by the clock`() {
        val today = LocalDate.parse("2026-12-19")
        val yesterday = today.minusDays(1)

        val command = createTransfer(debtor.id, creditor.id, requestedExecutionDate = yesterday)

        app.createTransfer.execute(command).shouldFail() shouldBe
            CreateTransferError.InvalidTransfer(TransferError.ExecutionDateInPast(yesterday, today))
    }

    @Nested
    inner class `Outside the European Economic Area` {
        private val zurich = address("Zurich", "CH")
        private val madrid = address("Madrid", "ES")

        private fun swissCreditor(address: PostalAddress?) =
            app.addCounterparty
                .execute(addCounterparty(iban = iban("CH9300762011623852957"), address = address))
                .shouldSucceed()

        @Test
        fun `needs the address of the counterparty when its bank is outside the EEA`() {
            val debtorWithAddress = app.givenAccount(address = madrid)
            val creditor = swissCreditor(address = null)

            app.createTransfer.execute(createTransfer(debtorWithAddress.id, creditor.id)).shouldFail() shouldBe
                CreateTransferError.CreditorAddressRequired
        }

        @Test
        fun `needs the address of the account holder too`() {
            val creditor = swissCreditor(address = zurich)

            app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldFail() shouldBe
                CreateTransferError.DebtorAddressRequired
        }

        @Test
        fun `accepts the transfer when both addresses are known`() {
            val debtorWithAddress = app.givenAccount(address = madrid)
            val creditor = swissCreditor(address = zurich)

            app.createTransfer.execute(createTransfer(debtorWithAddress.id, creditor.id)).shouldSucceed()
        }

        @Test
        fun `needs no address within the EEA`() {
            app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()
        }
    }

    @Test
    fun `a retry without a date, sent after midnight, still finds the transfer it created`() {
        val command = createTransfer(debtor.id, creditor.id).copy(requestedExecutionDate = null)
        app.clock.now = Instant.parse("2026-12-19T23:59:50Z")
        val first = app.createTransfer.execute(command).shouldSucceed()
        app.clock.now = Instant.parse("2026-12-20T00:00:10Z")

        app.createTransfer.execute(command).shouldSucceed() shouldBe first

        first.details.requestedExecutionDate shouldBe LocalDate.parse("2026-12-19")
    }
}
