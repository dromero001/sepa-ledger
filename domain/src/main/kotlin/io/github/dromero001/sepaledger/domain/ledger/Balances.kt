package io.github.dromero001.sepaledger.domain.ledger

import io.github.dromero001.sepaledger.domain.money.Money
import java.util.Currency

/**
 * The balance of [account] in [currency]: the sum of its postings in these entries. Balances are always derived like
 * this and never stored, so they cannot drift away from the entries that explain them.
 */
fun Iterable<JournalEntry>.balanceOf(
    account: LedgerAccount,
    currency: Currency,
): Money =
    flatMap { it.postings }
        .filter { it.account == account && it.amount.currency == currency }
        .fold(Money.zero(currency)) { balance, posting -> balance.plusSameCurrency(posting.amount) }
