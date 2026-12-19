package io.github.dromero001.sepaledger.app.ui.accounts

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.app.ui.common.AddressForm
import io.github.dromero001.sepaledger.app.ui.common.Notices
import io.github.dromero001.sepaledger.app.ui.common.ViewModel
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.app.ui.common.display
import io.github.dromero001.sepaledger.app.ui.common.fieldError
import io.github.dromero001.sepaledger.application.AccountOverview
import io.github.dromero001.sepaledger.application.OpenAccount
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.Bic
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.PartyName
import io.github.dromero001.sepaledger.domain.getOrNull
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AccountsState(
    val accounts: List<AccountOverview> = emptyList(),
    /** Whether the accounts have been read at least once, so that "no accounts" is not shown while loading. */
    val loaded: Boolean = false,
    val loadingDemoData: Boolean = false,
    /** The form to open an account, while it is shown. */
    val form: OpenAccountForm? = null,
)

/** The fields of the form to open an account, validated by the domain as the user types. */
data class OpenAccountForm(
    val name: String = "",
    val iban: String = "",
    val bic: String = "",
    val openingBalance: String = "0.00",
    val address: AddressForm = AddressForm(),
    val submitted: Boolean = false,
) {
    val nameError: String? get() = fieldError(name, PartyName.parse(name), submitted)
    val ibanError: String? get() = fieldError(iban, Iban.parse(iban), submitted)
    val bicError: String? get() = fieldError(bic, Bic.parse(bic), submitted)
    val openingBalanceError: String? get() = fieldError(openingBalance, balance(), submitted)
    val addressError: String? get() = (address.parse() as? Outcome.Failure)?.error?.message

    val isValid: Boolean get() = command() != null

    /** The command, if every field is valid. */
    fun command(): OpenAccount? =
        OpenAccount(
            name = PartyName.parse(name).getOrNull() ?: return null,
            iban = Iban.parse(iban).getOrNull() ?: return null,
            bic = Bic.parse(bic).getOrNull() ?: return null,
            openingBalance = balance().getOrNull() ?: return null,
            address = address.parse().getOrNull() ?: if (address.isBlank) null else return null,
        )

    private fun balance() = Money.parse(openingBalance.trim(), EUR)
}

/** The accounts screen: the own accounts with their balances, opening new ones and loading demo data. */
class AccountsViewModel(
    private val services: LedgerServices,
    worker: Worker,
    notices: Notices,
) : ViewModel(worker, notices) {
    private val mutableState = MutableStateFlow(AccountsState())
    val state: StateFlow<AccountsState> = mutableState.asStateFlow()

    fun refresh() =
        perform {
            val accounts = services.listAccounts.execute()
            mutableState.update { it.copy(accounts = accounts, loaded = true) }
        }

    fun loadDemoData() {
        mutableState.update { it.copy(loadingDemoData = true) }
        perform {
            try {
                services.demoData.load().report {
                    "Loaded ${it.accounts} accounts, ${it.counterparties} counterparties and ${it.transfers} " +
                        "transfers of demo data"
                }
            } finally {
                mutableState.update { it.copy(loadingDemoData = false) }
                refresh()
            }
        }
    }

    fun startOpening() = mutableState.update { it.copy(form = OpenAccountForm()) }

    fun editForm(change: (OpenAccountForm) -> OpenAccountForm) =
        mutableState.update { state -> state.copy(form = state.form?.let(change)) }

    fun cancelOpening() = mutableState.update { it.copy(form = null) }

    fun submitOpening() {
        val form = mutableState.value.form ?: return
        val command = form.command()
        if (command == null) {
            editForm { it.copy(submitted = true) }
            return
        }
        perform {
            val opened =
                services.openAccount.execute(command).report {
                    "Opened ${it.name} (${it.iban.formatted()}) with ${command.openingBalance.display()}"
                }
            if (opened != null) {
                cancelOpening()
                refresh()
            }
        }
    }
}
