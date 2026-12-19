package io.github.dromero001.sepaledger.domain.money

import java.util.Currency

/** The currency of every SEPA credit transfer, and the only one the ledger accepts in v1. */
val EUR: Currency = Currency.getInstance("EUR")
