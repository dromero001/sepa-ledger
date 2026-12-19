package io.github.dromero001.sepaledger.infrastructure.persistence

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import java.sql.ResultSet
import java.util.UUID

class SqliteAccountRepository internal constructor(
    private val transactions: JdbcTransactionRunner,
) : AccountRepository {
    override fun add(account: OwnAccount) {
        transactions.connection().update(
            "INSERT INTO own_account (id, name, iban, bic, $ADDRESS_COLUMNS) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            account.id.toString(),
            account.name.value,
            account.iban.value,
            account.bic.value,
            *account.address.toColumns(),
        )
    }

    override fun findById(id: AccountId): OwnAccount? =
        transactions.connection().queryOne("$SELECT WHERE id = ?", id.toString(), mapper = ::toAccount)

    override fun findByIban(iban: Iban): OwnAccount? =
        transactions.connection().queryOne("$SELECT WHERE iban = ?", iban.value, mapper = ::toAccount)

    override fun findAll(): List<OwnAccount> =
        transactions.connection().query("$SELECT ORDER BY rowid", mapper = ::toAccount)

    private fun toAccount(row: ResultSet) =
        OwnAccount(
            id = AccountId(UUID.fromString(row.getString("id"))),
            name = row.partyName("name"),
            iban = row.iban("iban"),
            bic = row.bic("bic"),
            address = row.address(),
        )

    private companion object {
        const val SELECT = "SELECT id, name, iban, bic, $ADDRESS_COLUMNS FROM own_account"
    }
}

class SqliteCounterpartyRepository internal constructor(
    private val transactions: JdbcTransactionRunner,
) : CounterpartyRepository {
    override fun add(counterparty: Counterparty) {
        transactions.connection().update(
            "INSERT INTO counterparty (id, name, iban, bic, $ADDRESS_COLUMNS) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            counterparty.id.toString(),
            counterparty.name.value,
            counterparty.iban.value,
            counterparty.bic?.value,
            *counterparty.address.toColumns(),
        )
    }

    override fun findById(id: CounterpartyId): Counterparty? =
        transactions.connection().queryOne("$SELECT WHERE id = ?", id.toString(), mapper = ::toCounterparty)

    override fun findByIban(iban: Iban): Counterparty? =
        transactions.connection().queryOne("$SELECT WHERE iban = ?", iban.value, mapper = ::toCounterparty)

    override fun findAll(): List<Counterparty> =
        transactions.connection().query("$SELECT ORDER BY rowid", mapper = ::toCounterparty)

    private fun toCounterparty(row: ResultSet) =
        Counterparty(
            id = CounterpartyId(UUID.fromString(row.getString("id"))),
            name = row.partyName("name"),
            iban = row.iban("iban"),
            bic = row.getString("bic")?.let { row.bic("bic") },
            address = row.address(),
        )

    private companion object {
        const val SELECT = "SELECT id, name, iban, bic, $ADDRESS_COLUMNS FROM counterparty"
    }
}

private const val ADDRESS_COLUMNS = "street_name, building_number, post_code, town_name, country"

private fun PostalAddress?.toColumns(): Array<String?> =
    arrayOf(this?.streetName, this?.buildingNumber, this?.postCode, this?.townName, this?.country)

private fun ResultSet.address(): PostalAddress? =
    getString("town_name")?.let { town ->
        PostalAddress
            .of(
                streetName = getString("street_name"),
                buildingNumber = getString("building_number"),
                postCode = getString("post_code"),
                townName = town,
                country = getString("country"),
            ).orCorrupt("town_name")
    }
