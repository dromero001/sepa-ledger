package io.github.dromero001.sepaledger.app.ui.counterparties

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.app.ui.common.AddressForm
import io.github.dromero001.sepaledger.app.ui.common.Notices
import io.github.dromero001.sepaledger.app.ui.common.ViewModel
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.app.ui.common.fieldError
import io.github.dromero001.sepaledger.app.ui.common.optional
import io.github.dromero001.sepaledger.application.AddCounterparty
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.Bic
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.PartyName
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.getOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CounterpartiesState(
    val counterparties: List<Counterparty> = emptyList(),
    val loaded: Boolean = false,
    val form: AddCounterpartyForm? = null,
)

/** The fields of the form to add a counterparty; the BIC and the address are optional. */
data class AddCounterpartyForm(
    val name: String = "",
    val iban: String = "",
    val bic: String = "",
    val address: AddressForm = AddressForm(),
    val submitted: Boolean = false,
) {
    val nameError: String? get() = fieldError(name, PartyName.parse(name), submitted)
    val ibanError: String? get() = fieldError(iban, Iban.parse(iban), submitted)
    val bicError: String? get() = fieldError(bic, optional(bic, Bic::parse), submitted)
    val addressError: String? get() = (address.parse() as? Outcome.Failure)?.error?.message

    val isValid: Boolean get() = command() != null

    fun command(): AddCounterparty? =
        AddCounterparty(
            name = PartyName.parse(name).getOrNull() ?: return null,
            iban = Iban.parse(iban).getOrNull() ?: return null,
            bic = optional(bic, Bic::parse).getOrElse { return null },
            address = address.parse().getOrElse { return null },
        )
}

/** The counterparties screen: the list, and the form to add one. */
class CounterpartiesViewModel(
    private val services: LedgerServices,
    worker: Worker,
    notices: Notices,
) : ViewModel(worker, notices) {
    private val mutableState = MutableStateFlow(CounterpartiesState())
    val state: StateFlow<CounterpartiesState> = mutableState.asStateFlow()

    fun refresh() =
        perform {
            val counterparties = services.listCounterparties.execute()
            mutableState.update { it.copy(counterparties = counterparties, loaded = true) }
        }

    fun startAdding() = mutableState.update { it.copy(form = AddCounterpartyForm()) }

    fun editForm(change: (AddCounterpartyForm) -> AddCounterpartyForm) =
        mutableState.update { state -> state.copy(form = state.form?.let(change)) }

    fun cancelAdding() = mutableState.update { it.copy(form = null) }

    fun submitAdding() {
        val command = mutableState.value.form?.command()
        if (command == null) {
            editForm { it.copy(submitted = true) }
            return
        }
        perform {
            val added =
                services.addCounterparty
                    .execute(
                        command,
                    ).report { "Added counterparty ${it.name} (${it.iban.formatted()})" }
            if (added != null) {
                cancelAdding()
                refresh()
            }
        }
    }
}
