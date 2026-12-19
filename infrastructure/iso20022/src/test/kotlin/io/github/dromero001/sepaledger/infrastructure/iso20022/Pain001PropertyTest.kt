package io.github.dromero001.sepaledger.infrastructure.iso20022

import io.github.dromero001.sepaledger.application.PaymentBatch
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.account.PartyName
import io.github.dromero001.sepaledger.domain.account.bic
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.account.partyName
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.propertyTest
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferDetails
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.Codepoint
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.orNull
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/** Any batch the domain allows becomes a schema-valid pain.001 file whose totals match its transactions. */
class Pain001PropertyTest {
    private val schema = Pain001Schema.load()
    private val today = LocalDate.parse("2026-12-21")
    private val debtor =
        OwnAccount(
            id = AccountId(UUID(0, 1)),
            name = partyName("Acme Industrial SL"),
            iban = iban("ES9121000418450200051332"),
            bic = bic("CAIXESBBXXX"),
        )
    private val creditors =
        listOf(
            Counterparty(CounterpartyId(UUID(0, 2)), partyName("Northwind"), iban("DE89370400440532013000"), null),
            Counterparty(
                id = CounterpartyId(UUID(0, 3)),
                name = partyName("Contoso"),
                iban = iban("FR1420041010050500013M02606"),
                bic = bic("BNPAFRPP"),
            ),
        )

    private val sepaCharacters = ('a'..'z') + ('A'..'Z') + ('0'..'9') + "/-?:().,'+ ".toList()

    private fun Arb.Companion.sepaText(maxLength: Int): Arb<String> =
        Arb
            .string(1, maxLength, Arb.element(sepaCharacters).map { Codepoint(it.code) })
            .map { it.trim().ifEmpty { "x" } }

    private fun Arb.Companion.transfer(): Arb<Pair<Transfer, Counterparty>> =
        Arb.bind(
            Arb.long(1L..Transfer.SEPA_MAXIMUM.toMinorUnits()),
            Arb.int(0..10),
            Arb.sepaText(RemittanceInformation.MAX_LENGTH).orNull(0.3),
            Arb.sepaText(PartyName.MAX_LENGTH),
            Arb.element(creditors),
        ) { cents, daysAhead, remittance, name, creditor ->
            val id = UUID.randomUUID()
            val details =
                TransferDetails(
                    debtorAccountId = debtor.id,
                    creditorId = creditor.id,
                    amount = Money.ofMinorUnits(cents, EUR),
                    endToEndId = EndToEndId.parse(id.toString().take(EndToEndId.MAX_LENGTH)).shouldSucceed(),
                    remittanceInformation = remittance?.let { RemittanceInformation.parse(it).shouldSucceed() },
                    requestedExecutionDate = today.plusDays(daysAhead.toLong()),
                )
            val transfer =
                Transfer
                    .draft(TransferId(id), IdempotencyKey.parse("$id").shouldSucceed(), details, Instant.EPOCH, today)
                    .shouldSucceed()
            transfer to creditor.copy(name = PartyName.parse(name).shouldSucceed())
        }

    @Test
    fun `every batch becomes a valid file whose totals match its transactions`() =
        propertyTest {
            checkAll(200, Arb.list(Arb.transfer(), 1..25)) { transfers ->
                val messageId = MessageId.parse("MSG-${UUID.randomUUID()}".take(MessageId.MAX_LENGTH)).shouldSucceed()
                val batch = PaymentBatch.of(messageId, Instant.parse("2026-12-19T10:00:00Z"), debtor, transfers, today)

                val document = Pain001Document.render(batch)

                schema.validate(document).shouldBeEmpty()
                val xml = Pain001Xml(document)
                val amounts = xml.texts("//p:InstdAmt").map { it.toBigDecimal() }
                amounts.size shouldBe transfers.size
                xml.text("//p:GrpHdr/p:NbOfTxs").toInt() shouldBe transfers.size
                xml.text("//p:GrpHdr/p:CtrlSum").toBigDecimal() shouldBe amounts.sumOf { it }
                (1..xml.count("//p:PmtInf")).forEach { block ->
                    val blockAmounts = xml.texts("//p:PmtInf[$block]//p:InstdAmt").map { it.toBigDecimal() }
                    xml.text("//p:PmtInf[$block]/p:CtrlSum").toBigDecimal() shouldBe blockAmounts.sumOf { it }
                }
            }
        }
}
