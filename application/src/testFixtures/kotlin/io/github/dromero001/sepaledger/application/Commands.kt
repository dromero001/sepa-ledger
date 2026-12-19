package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Bic
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.PartyName
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.account.bic
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.account.partyName
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import java.time.LocalDate
import java.util.UUID

// Commands with sensible defaults, so that each test only spells out what it is about.

fun openAccount(
    name: PartyName = partyName("Acme Industrial SL"),
    iban: Iban = iban("ES9121000418450200051332"),
    bic: Bic = bic("CAIXESBBXXX"),
    openingBalance: Money = eur("1000.00"),
    address: PostalAddress? = null,
) = OpenAccount(name, iban, bic, openingBalance, address)

fun addCounterparty(
    name: PartyName = partyName("Northwind Traders"),
    iban: Iban = iban("DE89370400440532013000"),
    bic: Bic? = bic("DEUTDEFF"),
    address: PostalAddress? = null,
) = AddCounterparty(name, iban, bic, address)

fun createTransfer(
    debtorAccountId: AccountId,
    creditorId: CounterpartyId,
    amount: Money = eur("100.00"),
    idempotencyKey: String = UUID.randomUUID().toString(),
    endToEndId: EndToEndId? = EndToEndId.parse("INV-2026-0042").shouldSucceed(),
    remittanceInformation: RemittanceInformation? = RemittanceInformation.parse("Invoice 2026-0042").shouldSucceed(),
    requestedExecutionDate: LocalDate = LocalDate.parse("2026-12-21"),
) = CreateTransfer(
    idempotencyKey = IdempotencyKey.parse(idempotencyKey).shouldSucceed(),
    debtorAccountId = debtorAccountId,
    creditorId = creditorId,
    amount = amount,
    endToEndId = endToEndId,
    remittanceInformation = remittanceInformation,
    requestedExecutionDate = requestedExecutionDate,
)
