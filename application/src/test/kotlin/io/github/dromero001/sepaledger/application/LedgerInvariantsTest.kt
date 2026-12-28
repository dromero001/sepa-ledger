package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.EXTERNAL
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal.SEPA_CLEARING
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.propertyTest
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import org.junit.jupiter.api.Test

/**
 * Runs random sequences of commands, legal or not, and checks after each sequence the properties that must always
 * hold, whatever the users did: the ledger balances, no account is overdrawn and the internal accounts hold exactly
 * the money of the transfers in each state.
 */
class LedgerInvariantsTest {
    private sealed interface Step {
        data class Create(
            val account: Int,
            val cents: Long,
            val key: Int,
        ) : Step

        data class Submit(
            val transfer: Int,
        ) : Step

        data class Export(
            val transfer: Int,
        ) : Step

        data class Settle(
            val transfer: Int,
        ) : Step

        data class Reject(
            val transfer: Int,
            val reason: RejectReason,
        ) : Step

        data class Discard(
            val transfer: Int,
        ) : Step

        data class Return(
            val transfer: Int,
            val reason: RejectReason,
        ) : Step
    }

    private val steps: Arb<Step> =
        Arb.choice(
            Arb.bind(Arb.int(0..2), Arb.long(1L..60_000L), Arb.int(0..15)) { account, cents, key ->
                Step.Create(account, cents, key)
            },
            Arb.int(0..20).map(Step::Submit),
            Arb.int(0..20).map(Step::Export),
            Arb.int(0..20).map(Step::Settle),
            Arb.bind(Arb.int(0..20), Arb.enum<RejectReason>(), Step::Reject),
            Arb.int(0..20).map(Step::Discard),
            Arb.bind(Arb.int(0..20), Arb.enum<RejectReason>(), Step::Return),
        )

    @Test
    fun `the ledger stays consistent whatever sequence of commands is run`() =
        propertyTest {
            checkAll(300, Arb.list(steps, 1..60)) { sequence ->
                val app = TestApplication()
                val accounts = listOf(eur("500.00"), eur("250.00"), eur("0.00")).map { app.givenAccount(it) }
                val creditor = app.givenCounterparty()

                sequence.forEach { step -> app.run(step, accounts, creditor.id) }

                app.checkInvariants(accounts)
            }
        }

    private fun TestApplication.run(
        step: Step,
        accounts: List<OwnAccount>,
        creditorId: CounterpartyId,
    ) {
        val transfer = { index: Int -> transfers.findAll().getOrNull(index)?.id }
        when (step) {
            is Step.Create -> {
                val amount = Money.ofMinorUnits(step.cents, EUR)
                val command =
                    createTransfer(accounts[step.account].id, creditorId, amount, idempotencyKey = "key-${step.key}")
                createTransfer.execute(command)
            }

            is Step.Submit -> {
                transfer(step.transfer)?.let { submitTransfer.execute(SubmitTransfer(it)) }
            }

            is Step.Export -> {
                transfer(step.transfer)?.let { exportBatch.execute(ExportPain001Batch(listOf(it))) }
            }

            is Step.Settle -> {
                transfer(step.transfer)?.let { settleTransfer.execute(SettleTransfer(it)) }
            }

            is Step.Reject -> {
                transfer(step.transfer)?.let { rejectTransfer.execute(RejectTransfer(it, step.reason)) }
            }

            is Step.Discard -> {
                transfer(step.transfer)?.let { discardDraft.execute(DiscardDraft(it)) }
            }

            is Step.Return -> {
                transfer(step.transfer)?.let { returnTransfer.execute(ReturnTransfer(it, step.reason)) }
            }
        }
    }

    private fun TestApplication.checkInvariants(accounts: List<OwnAccount>) {
        val entries = ledger.allEntries()
        val all = transfers.findAll()
        val ledgerAccounts = accounts.map { LedgerAccount.Own(it.id) } + LedgerAccount.Internal.entries

        entries.forEach { entry -> entry.postings.sumOf { it.amount.toMinorUnits() } shouldBe 0L }
        ledgerAccounts.sumOf { ledger.balanceOf(it, EUR).toMinorUnits() } shouldBe 0L
        accounts.forEach { account ->
            ledger.balanceOf(LedgerAccount.Own(account.id), EUR).toMinorUnits() shouldBeGreaterThanOrEqual 0L
        }
        ledger.balanceOf(SEPA_CLEARING, EUR) shouldBe all.filter { it.status.holdsReservedFunds }.total()
        ledger.balanceOf(EXTERNAL, EUR) shouldBe all.filter { it.status == TransferStatus.SETTLED }.total()
        all.groupBy { it.idempotencyKey }.values.forEach { it.size shouldBeLessThanOrEqual 1 }
        all.forEach { transfer ->
            val expectedEntries =
                when (transfer.status) {
                    TransferStatus.DRAFT, TransferStatus.DISCARDED -> 0

                    // nothing reserved yet
                    TransferStatus.SUBMITTED, TransferStatus.SENT -> 1

                    // the reservation
                    TransferStatus.SETTLED -> 2

                    // the reservation and the settlement
                    TransferStatus.REJECTED -> 2

                    // the reservation and its reversal
                    TransferStatus.RETURNED -> 3 // the reservation, the settlement and the return
                }
            ledger.entriesFor(transfer.id).size shouldBe expectedEntries
        }
    }

    private fun List<Transfer>.total(): Money = Money.ofMinorUnits(sumOf { it.details.amount.toMinorUnits() }, EUR)
}
