package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.Bic
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.PartyName
import io.github.dromero001.sepaledger.domain.getOrElse
import io.github.dromero001.sepaledger.domain.money.Money
import java.sql.ResultSet
import java.util.Currency

// Values are validated again when read: a row that breaks a domain rule means the database was changed behind the
// application's back, which is reported loudly instead of being loaded.

internal fun ResultSet.iban(column: String): Iban = Iban.parse(getString(column)).orCorrupt(column)

internal fun ResultSet.bic(column: String): Bic = Bic.parse(getString(column)).orCorrupt(column)

internal fun ResultSet.partyName(column: String): PartyName = PartyName.parse(getString(column)).orCorrupt(column)

internal fun ResultSet.money(
    minorUnitsColumn: String,
    currencyColumn: String,
): Money = Money.ofMinorUnits(getLong(minorUnitsColumn), Currency.getInstance(getString(currencyColumn)))

internal fun <T> Outcome<DomainError, T>.orCorrupt(column: String): T =
    getOrElse { throw CorruptDataException("Invalid value in column $column: ${it.message}") }

class CorruptDataException(
    message: String,
) : RuntimeException(message)
