package io.github.dromero001.sepaledger.domain.reconciliation

import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.account.bic
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.account.partyName
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.propertyTest
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.AlreadySettled
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Match
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Mismatch
import io.github.dromero001.sepaledger.domain.reconciliation.ReconciliationProposal.Unmatched
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferDetails
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.orNull
import io.kotest.property.arbitrary.pair
import io.kotest.property.checkAll
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.Currency
import java.util.UUID

class ReconciliationTest {
    private val executionDate = LocalDate.parse("2026-12-21")
    private val account =
        OwnAccount(
            id = AccountId(UUID.fromString("00000000-0000-0000-0000-00000000000a")),
            name = partyName("Lumen Robotics SL"),
            iban = iban("ES9121000418450200051332"),
            bic = bic("DEMOESMMXXX"),
        )
    private val creditor =
        Counterparty(
            id = CounterpartyId(UUID.fromString("00000000-0000-0000-0000-00000000000b")),
            name = partyName("Bergblick Uhren AG"),
            iban = iban("CH9300762011623852957"),
            bic = null,
        )

    private var transferNumber = 0

    /** A draft of [account] to [creditor]; each one created a minute after the last. */
    private fun draft(
        endToEndId: String = "BB-2026-031",
        amount: Money = eur("2400.00"),
        debtor: AccountId = account.id,
    ): Transfer {
        transferNumber++
        return Transfer
            .draft(
                id = TransferId(UUID(0, transferNumber.toLong())),
                idempotencyKey = IdempotencyKey.parse("key-$transferNumber").shouldSucceed(),
                details =
                    TransferDetails(
                        debtorAccountId = debtor,
                        creditorId = creditor.id,
                        amount = amount,
                        endToEndId = EndToEndId.parse(endToEndId).shouldSucceed(),
                        remittanceInformation = null,
                        requestedExecutionDate = executionDate,
                    ),
                createdAt = Instant.parse("2026-12-19T09:00:00Z").plusSeconds(60L * transferNumber),
                today = LocalDate.parse("2026-12-19"),
            ).shouldSucceed()
    }

    /** A sent transfer of [account] to [creditor]. */
    private fun transfer(
        endToEndId: String = "BB-2026-031",
        amount: Money = eur("2400.00"),
        debtor: AccountId = account.id,
    ): Transfer = draft(endToEndId, amount, debtor).submit().shouldSucceed().sent()

    private fun Transfer.sent() =
        markSent(MessageId.parse("MSG-${id.value.leastSignificantBits}").shouldSucceed()).shouldSucceed()

    private fun entry(
        endToEndId: String? = "BB-2026-031",
        amount: Money = eur("2400.00"),
        direction: EntryDirection = EntryDirection.DEBIT,
        booked: Boolean = true,
        bookingDate: LocalDate? = executionDate,
        creditorAccount: String? = "CH9300762011623852957",
    ) = BankEntry(
        reference = "REF-1",
        direction = direction,
        amount = amount,
        booked = booked,
        bookingDate = bookingDate,
        endToEndId = endToEndId,
        creditorAccount = creditorAccount,
        creditorName = "Bergblick Uhren AG",
        remittanceInformation = null,
    )

    private val statementId = BankStatementId.parse("STMT-1").shouldSucceed()

    private fun reconcile(
        entries: List<BankEntry>,
        transfers: List<Transfer>,
        settledFrom: Map<TransferId, BankEntryReference> = emptyMap(),
    ): List<ReconciliationProposal> = reconcile(entries, transfers, TransferHistory(settledFrom = settledFrom))

    private fun reconcile(
        entries: List<BankEntry>,
        transfers: List<Transfer>,
        history: TransferHistory,
    ): List<ReconciliationProposal> {
        val statement =
            BankStatement(
                id = statementId,
                messageId = "MSG-STMT-1",
                createdAt = Instant.parse("2026-12-21T18:00:00Z"),
                accountIban = account.iban,
                entries = entries,
            )
        return Reconciliation.reconcile(statement, account, transfers, listOf(creditor), history)
    }

    @Test
    fun `a booked debit that agrees with a sent transfer in every respect is proposed for settlement`() {
        val sent = transfer()
        val entry = entry()

        reconcile(listOf(entry), listOf(sent)) shouldBe listOf(Match(entry, sent))
    }

    @Test
    fun `an entry the bank has not booked yet is left unmatched`() {
        val entry = entry(booked = false, bookingDate = null)

        reconcile(listOf(entry), listOf(transfer())) shouldBe listOf(Unmatched(entry, UnmatchedReason.NOT_BOOKED))
    }

    @Test
    fun `a credit is left unmatched, since the ledger only sends transfers`() {
        val entry = entry(direction = EntryDirection.CREDIT)

        reconcile(listOf(entry), listOf(transfer())) shouldBe listOf(Unmatched(entry, UnmatchedReason.CREDIT))
    }

    @Test
    fun `a debit without an end-to-end id, or with NOTPROVIDED, is left unmatched`() {
        val missing = entry(endToEndId = null)
        val notProvided = entry(endToEndId = "NOTPROVIDED")

        reconcile(listOf(missing, notProvided), listOf(transfer(endToEndId = "NOTPROVIDED"))) shouldBe
            listOf(
                Unmatched(missing, UnmatchedReason.NO_END_TO_END_ID),
                Unmatched(notProvided, UnmatchedReason.NO_END_TO_END_ID),
            )
    }

    @Test
    fun `a debit whose end-to-end id no transfer of the account has is left unmatched`() {
        val entry = entry(endToEndId = "FEES-DEC")
        val otherAccounts = transfer(endToEndId = "FEES-DEC", debtor = AccountId(UUID(1, 1)))

        reconcile(listOf(entry), listOf(transfer(), otherAccounts)) shouldBe
            listOf(Unmatched(entry, UnmatchedReason.NO_TRANSFER))
    }

    @Test
    fun `an entry of a transfer that is already settled says so, and proposes nothing`() {
        val settled = transfer().settle().shouldSucceed()
        val entry = entry()

        reconcile(listOf(entry), listOf(settled)) shouldBe listOf(AlreadySettled(entry, settled))
    }

    @Test
    fun `a different amount is a mismatch, with both amounts`() {
        val sent = transfer(amount = eur("2400.00"))
        val entry = entry(amount = eur("2450.00"))

        reconcile(listOf(entry), listOf(sent)) shouldBe
            listOf(Mismatch(entry, sent, listOf(Difference.Amount(booked = eur("2450.00"), transfer = eur("2400.00")))))
    }

    @Test
    fun `a different currency is a mismatch of the amount`() {
        val sent = transfer()
        val dollars = Money.parse("2400.00", Currency.getInstance("USD")).shouldSucceed()
        val entry = entry(amount = dollars)

        reconcile(listOf(entry), listOf(sent)) shouldBe
            listOf(Mismatch(entry, sent, listOf(Difference.Amount(booked = dollars, transfer = eur("2400.00")))))
    }

    @Test
    fun `a different creditor account is a mismatch, compared without spaces or case`() {
        val sent = transfer()
        val elsewhere = entry(creditorAccount = "DE89370400440532013000")
        val sameAccount = entry(endToEndId = "BB-2026-032", creditorAccount = "ch93 0076 2011 6238 5295 7")
        val second = transfer(endToEndId = "BB-2026-032")

        reconcile(listOf(elsewhere, sameAccount), listOf(sent, second)) shouldBe
            listOf(
                Mismatch(
                    elsewhere,
                    sent,
                    listOf(Difference.CreditorAccount(booked = "DE89370400440532013000", transfer = creditor.iban)),
                ),
                Match(sameAccount, second),
            )
    }

    @Test
    fun `a creditor account the bank does not report is not held against the match`() {
        val sent = transfer()
        val entry = entry(creditorAccount = null)

        reconcile(listOf(entry), listOf(sent)) shouldBe listOf(Match(entry, sent))
    }

    @Test
    fun `a booking before the requested execution date is a mismatch`() {
        val sent = transfer()
        val early = executionDate.minusDays(1)
        val entry = entry(bookingDate = early)

        reconcile(listOf(entry), listOf(sent)) shouldBe
            listOf(Mismatch(entry, sent, listOf(Difference.BookedBeforeExecutionDate(early, executionDate))))
    }

    @Test
    fun `a booked entry of a transfer that was never sent is a mismatch`() {
        val submitted = draft().submit().shouldSucceed()
        val entry = entry()

        reconcile(listOf(entry), listOf(submitted)) shouldBe
            listOf(Mismatch(entry, submitted, listOf(Difference.NotSent(TransferStatus.SUBMITTED))))
    }

    @Test
    fun `a booked entry of a rejected transfer is a mismatch, since the money left although the bank refused it`() {
        val rejected = transfer().reject(RejectReason.CLOSED_ACCOUNT_NUMBER).shouldSucceed()
        val entry = entry()

        reconcile(listOf(entry), listOf(rejected)) shouldBe
            listOf(Mismatch(entry, rejected, listOf(Difference.Rejected(RejectReason.CLOSED_ACCOUNT_NUMBER))))
    }

    @Test
    fun `every difference is named at once`() {
        val sent = transfer()
        val entry = entry(amount = eur("1.00"), creditorAccount = "DE89370400440532013000")

        val differences = (reconcile(listOf(entry), listOf(sent)).single() as Mismatch).differences

        differences shouldBe
            listOf(
                Difference.Amount(booked = eur("1.00"), transfer = eur("2400.00")),
                Difference.CreditorAccount(booked = "DE89370400440532013000", transfer = creditor.iban),
            )
    }

    @Test
    fun `transfers that share an end-to-end id are matched oldest first, each by one entry`() {
        val older = transfer()
        val newer = transfer()
        val first = entry()
        val second = entry()

        reconcile(listOf(first, second), listOf(newer, older)) shouldBe
            listOf(Match(first, older), Match(second, newer))
    }

    @Test
    fun `a transfer that agrees is chosen over an older one with the same end-to-end id that does not`() {
        val rejected = transfer().reject(RejectReason.CLOSED_ACCOUNT_NUMBER).shouldSucceed()
        val sent = transfer()
        val entry = entry()

        reconcile(listOf(entry), listOf(rejected, sent)) shouldBe listOf(Match(entry, sent))
    }

    @Test
    fun `after a settlement from an entry, that entry stays on its transfer and never moves to a twin still sent`() {
        val settled = transfer().settle().shouldSucceed()
        val twin = transfer()
        val entry = entry()

        reconcile(
            listOf(entry),
            listOf(settled, twin),
            mapOf(settled.id to BankEntryReference(statementId, 1)),
        ) shouldBe
            listOf(AlreadySettled(entry, settled))
    }

    @Test
    fun `an entry of a later statement goes to the twin still sent, not to the transfer an earlier entry settled`() {
        val settled = transfer().settle().shouldSucceed()
        val twin = transfer()
        val entry = entry()
        val earlier = BankEntryReference(BankStatementId.parse("STMT-0").shouldSucceed(), 1)

        reconcile(listOf(entry), listOf(settled, twin), mapOf(settled.id to earlier)) shouldBe
            listOf(Match(entry, twin))
    }

    @Test
    fun `a second booking of a transfer settled from another entry is a mismatch that says so`() {
        val settled = transfer().settle().shouldSucceed()
        val entry = entry()
        val earlier = BankEntryReference(BankStatementId.parse("STMT-0").shouldSucceed(), 3)

        reconcile(listOf(entry), listOf(settled), mapOf(settled.id to earlier)) shouldBe
            listOf(Mismatch(entry, settled, listOf(Difference.SettledFromAnotherEntry(earlier))))
    }

    @Test
    fun `a disagreeing entry does not take the transfer from a later entry that agrees`() {
        val sent = transfer()
        val wrong = entry(amount = eur("1.00"))
        val right = entry()

        reconcile(listOf(wrong, right), listOf(sent)) shouldBe
            listOf(Unmatched(wrong, UnmatchedReason.ALREADY_MATCHED), Match(right, sent))
        reconcile(listOf(right, wrong), listOf(sent)) shouldBe
            listOf(Match(right, sent), Unmatched(wrong, UnmatchedReason.ALREADY_MATCHED))
    }

    @Test
    fun `a booked entry without any date is a mismatch, since the date rule cannot be checked`() {
        val sent = transfer()
        val entry = entry(bookingDate = null)

        reconcile(listOf(entry), listOf(sent)) shouldBe listOf(Mismatch(entry, sent, listOf(Difference.NoBookingDate)))
    }

    @Test
    fun `a second entry for a transfer already matched in the statement is left unmatched`() {
        val sent = transfer()
        val first = entry()
        val again = entry()

        reconcile(listOf(first, again), listOf(sent)) shouldBe
            listOf(Match(first, sent), Unmatched(again, UnmatchedReason.ALREADY_MATCHED))
    }

    @Test
    fun `every entry gets one proposal, in the statement's order, and no transfer is matched twice`() =
        propertyTest {
            val endToEndIds = Arb.element("A-1", "A-2", "A-3")
            checkAll(
                Arb.list(Arb.pair(endToEndIds, Arb.boolean()), 0..6),
                Arb.list(Arb.pair(endToEndIds.orNull(0.2), Arb.boolean()), 0..8),
            ) { transferSpecs, entrySpecs ->
                val transfers =
                    transferSpecs.map { (id, settled) ->
                        transfer(endToEndId = id).let { if (settled) it.settle().shouldSucceed() else it }
                    }
                val entries = entrySpecs.map { (id, booked) -> entry(endToEndId = id, booked = booked) }

                val proposals = reconcile(entries, transfers)

                proposals.map { it.entry } shouldBe entries
                val proposed =
                    proposals.mapNotNull {
                        when (it) {
                            is Match -> it.transfer
                            is AlreadySettled -> it.transfer
                            is Mismatch, is Unmatched -> null
                        }
                    }
                proposed.map { it.id }.distinct() shouldBe proposed.map { it.id }
            }
        }

    @Test
    fun `a reversal is never the execution of a transfer, whichever way it goes`() {
        val sent = transfer()
        listOf(EntryDirection.DEBIT, EntryDirection.CREDIT).forEach { direction ->
            val reversal = entry(direction = direction).copy(reversal = true)

            reconcile(listOf(reversal), listOf(sent)) shouldBe
                listOf(Unmatched(reversal, UnmatchedReason.REVERSAL))
        }
    }

    @Test
    fun `twins the bank booked in one batch keep their own entries when a later statement repeats the batch`() {
        val settled = transfer().settle().shouldSucceed()
        val twin = transfer()
        val entry = entry().copy(servicerReference = "BATCH-7")
        val daily = BankEntryReference(BankStatementId.parse("DAILY").shouldSucceed(), 1)
        val history =
            TransferHistory(settledFrom = mapOf(settled.id to daily), bankReferences = mapOf(settled.id to "BATCH-7"))

        reconcile(listOf(entry, entry), listOf(settled, twin), history) shouldBe
            listOf(AlreadySettled(entry, settled), Match(entry, twin))
    }
}
