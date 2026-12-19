package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.IdGenerator
import io.github.dromero001.sepaledger.application.port.LedgerRepository
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Bic
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.account.PartyName
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.ledger.JournalEntry
import io.github.dromero001.sepaledger.domain.ledger.JournalEntryId
import io.github.dromero001.sepaledger.domain.ledger.LedgerAccount
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.success
import java.time.Clock
import java.util.Currency

data class OpenAccount(
    val name: PartyName,
    val iban: Iban,
    val bic: Bic,
    val openingBalance: Money,
    val address: PostalAddress? = null,
)

sealed interface OpenAccountError : DomainError {
    data class IbanAlreadyRegistered(
        val iban: Iban,
    ) : OpenAccountError {
        override val message = "There is already an account with IBAN ${iban.formatted()}"
    }

    data class NegativeOpeningBalance(
        val amount: Money,
    ) : OpenAccountError {
        override val message = "The opening balance cannot be negative ($amount)"
    }

    data class OpeningBalanceTooLarge(
        val maximum: Money,
    ) : OpenAccountError {
        override val message = "The opening balance cannot exceed $maximum"
    }

    data class CurrencyNotSupported(
        val currency: Currency,
    ) : OpenAccountError {
        override val message = "Accounts are in EUR, not ${currency.currencyCode}"
    }
}

/** Registers one of our own bank accounts and books its opening balance against opening balance equity. */
class OpenAccountUseCase(
    private val accounts: AccountRepository,
    private val ledger: LedgerRepository,
    private val ids: IdGenerator,
    private val clock: Clock,
    private val commands: CommandExecutor,
) {
    fun execute(command: OpenAccount): Outcome<OpenAccountError, OwnAccount> =
        commands.execute(command, describe = { summary(it, command.openingBalance) }) {
            val iban = command.iban
            val balance = command.openingBalance
            val maximum = MAXIMUM_OPENING_BALANCE
            when {
                balance.currency != EUR -> failure(OpenAccountError.CurrencyNotSupported(balance.currency))
                balance.isNegative -> failure(OpenAccountError.NegativeOpeningBalance(balance))
                balance.amount > maximum.amount -> failure(OpenAccountError.OpeningBalanceTooLarge(maximum))
                accounts.findByIban(iban) != null -> failure(OpenAccountError.IbanAlreadyRegistered(iban))
                else -> success(open(command))
            }
        }

    companion object {
        /** Just under a trillion euros: enough for any account, and far from overflowing a sum of balances. */
        val MAXIMUM_OPENING_BALANCE: Money = Money.ofMinorUnits(99_999_999_999_999L, EUR)
    }

    private fun summary(
        account: OwnAccount,
        openingBalance: Money,
    ) = "Opened account ${account.id} (${account.iban.formatted()}) with $openingBalance"

    private fun open(command: OpenAccount): OwnAccount {
        val account = OwnAccount(AccountId(ids.newId()), command.name, command.iban, command.bic, command.address)
        accounts.add(account)
        if (command.openingBalance.isPositive) {
            val entry =
                JournalEntry.move(
                    id = JournalEntryId(ids.newId()),
                    bookedAt = clock.instant(),
                    description = "Opening balance",
                    from = LedgerAccount.Internal.OPENING_BALANCE_EQUITY,
                    to = LedgerAccount.Own(account.id),
                    amount = command.openingBalance,
                )
            ledger.append(entry.getOrThrow())
        }
        return account
    }
}
