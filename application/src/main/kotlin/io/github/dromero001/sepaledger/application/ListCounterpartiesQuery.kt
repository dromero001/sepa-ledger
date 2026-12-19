package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.domain.account.Counterparty

/** Lists the counterparties, in the order they were added. */
class ListCounterpartiesQuery(
    private val transactions: TransactionRunner,
    private val counterparties: CounterpartyRepository,
) {
    fun execute(): List<Counterparty> = transactions.inTransaction { counterparties.findAll() }
}
