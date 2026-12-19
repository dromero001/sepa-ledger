package io.github.dromero001.sepaledger.domain.ledger

import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount.Internal
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.propertyTest
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.checkAll
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class BalancesTest {
    private val at = Instant.parse("2026-12-19T10:00:00Z")
    private val checking = LedgerAccount.Own(AccountId(UUID.randomUUID()))
    private val savings = LedgerAccount.Own(AccountId(UUID.randomUUID()))

    @Test
    fun `the balance of an account is the sum of its postings`() {
        val entries =
            listOf(
                move(from = Internal.OPENING_BALANCE_EQUITY, to = checking, eur("100.00")),
                move(from = checking, to = Internal.SEPA_CLEARING, eur("30.00")),
                move(from = Internal.SEPA_CLEARING, to = Internal.EXTERNAL, eur("30.00")),
            )

        entries.balanceOf(checking, EUR) shouldBe eur("70.00")
        entries.balanceOf(Internal.SEPA_CLEARING, EUR) shouldBe eur("0.00")
        entries.balanceOf(Internal.EXTERNAL, EUR) shouldBe eur("30.00")
    }

    @Test
    fun `an account without postings has a zero balance`() {
        emptyList<JournalEntry>().balanceOf(savings, EUR) shouldBe Money.zero(EUR)
    }

    @Test
    fun `the balances of all the accounts always sum to zero`() =
        propertyTest {
            checkAll(Arb.list(Arb.balancedEntry(), 0..30)) { entries ->
                val accounts = entries.flatMap { entry -> entry.postings.map { it.account } }.toSet()

                accounts.sumOf { entries.balanceOf(it, EUR).toMinorUnits() } shouldBe 0L
            }
        }

    @Test
    fun `postings can be booked only when they sum to zero`() =
        propertyTest {
            checkAll(Arb.list(Arb.posting(), 2..6)) { postings ->
                val sumsToZero = postings.sumOf { it.amount.amount }.signum() == 0
                val noZeroPosting = postings.none { it.amount.isZero }

                val created = JournalEntry.create(JournalEntryId(UUID.randomUUID()), at, "Random", postings)

                (created is Outcome.Success) shouldBe (sumsToZero && noZeroPosting)
            }
        }

    private fun move(
        from: LedgerAccount,
        to: LedgerAccount,
        amount: Money,
    ): JournalEntry = JournalEntry.move(JournalEntryId(UUID.randomUUID()), at, "Test", from, to, amount).shouldSucceed()

    private fun Arb.Companion.posting(): Arb<Posting> =
        Arb.bind(Arb.element(accounts), Arb.long(-500L..500L)) { account, cents ->
            Posting(account, Money.ofMinorUnits(cents, EUR))
        }

    /** Random postings plus one that balances them, so that the entry can always be created. */
    private fun Arb.Companion.balancedEntry(): Arb<JournalEntry> =
        Arb.list(Arb.posting(), 1..5).map { postings ->
            val nonZero = postings.filterNot { it.amount.isZero }.ifEmpty { listOf(Posting(checking, eur("1.00"))) }
            val balance = Posting(Internal.OPENING_BALANCE_EQUITY, -nonZero.total())
            val all = if (balance.amount.isZero) nonZero else nonZero + balance
            JournalEntry.create(JournalEntryId(UUID.randomUUID()), at, "Random", all).shouldSucceed()
        }

    private fun List<Posting>.total(): Money = Money.ofMinorUnits(sumOf { it.amount.toMinorUnits() }, EUR)

    private val accounts = listOf(checking, savings) + Internal.entries
}
