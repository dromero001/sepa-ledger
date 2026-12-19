package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.IdGenerator
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.Bic
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.PartyName
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.success

data class AddCounterparty(
    val name: PartyName,
    val iban: Iban,
    val bic: Bic?,
    val address: PostalAddress? = null,
)

sealed interface AddCounterpartyError : DomainError {
    data class IbanAlreadyRegistered(
        val iban: Iban,
    ) : AddCounterpartyError {
        override val message = "There is already a counterparty with IBAN ${iban.formatted()}"
    }
}

/** Registers a counterparty that transfers can be sent to. */
class AddCounterpartyUseCase(
    private val counterparties: CounterpartyRepository,
    private val ids: IdGenerator,
    private val commands: CommandExecutor,
) {
    fun execute(command: AddCounterparty): Outcome<AddCounterpartyError, Counterparty> =
        commands.execute(command, describe = { "Added counterparty ${it.id} (${it.iban.formatted()})" }) {
            if (counterparties.findByIban(command.iban) != null) {
                failure(AddCounterpartyError.IbanAlreadyRegistered(command.iban))
            } else {
                val counterparty =
                    Counterparty(CounterpartyId(ids.newId()), command.name, command.iban, command.bic, command.address)
                counterparties.add(counterparty)
                success(counterparty)
            }
        }
}
