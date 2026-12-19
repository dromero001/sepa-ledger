package io.github.dromero001.sepaledger.infrastructure.iso20022

import io.github.dromero001.sepaledger.application.PaymentBatch
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.account.Bic
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.CounterpartyId
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.account.bic
import io.github.dromero001.sepaledger.domain.account.iban
import io.github.dromero001.sepaledger.domain.account.partyName
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.MessageId
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import io.github.dromero001.sepaledger.domain.transfer.TransferDetails
import io.github.dromero001.sepaledger.domain.transfer.TransferId
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class Pain001DocumentTest {
    private val monday = LocalDate.parse("2026-12-21")
    private val tuesday = LocalDate.parse("2026-12-22")
    private val debtor =
        OwnAccount(
            id = AccountId(UUID(0, 1)),
            name = partyName("Acme Industrial SL"),
            iban = iban("ES9121000418450200051332"),
            bic = bic("CAIXESBBXXX"),
        )
    private val northwind = counterparty(2, "Northwind Traders", "DE89370400440532013000", bic("DEUTDEFF"))
    private val contoso = counterparty(3, "Contoso BV", "NL91ABNA0417164300", bic = null)

    private val batch =
        PaymentBatch.of(
            messageId = MessageId.parse("MSG-2026-12-19-1").shouldSucceed(),
            createdAt = Instant.parse("2026-12-19T10:15:30.987Z"),
            debtor = debtor,
            transfers =
                listOf(
                    transfer(1, northwind, "1250.75", tuesday, "INV-1", "Invoice 2026/001"),
                    transfer(2, contoso, "99.99", monday, "INV-2", remittance = null),
                    transfer(3, contoso, "0.01", tuesday, "INV-3", "Rent (December)"),
                ),
            today = monday,
        )
    private val xml = Pain001Xml(Pain001Document.render(batch))

    @Test
    fun `is valid against the official pain-001-001-09 schema`() {
        Pain001Schema.load().validate(Pain001Document.render(batch)).shouldBeEmpty()
    }

    @Test
    fun `has a group header with the message id, creation time and totals`() {
        val header = "/p:Document/p:CstmrCdtTrfInitn/p:GrpHdr"

        xml.text("$header/p:MsgId") shouldBe "MSG-2026-12-19-1"
        xml.text("$header/p:CreDtTm") shouldBe "2026-12-19T10:15:30Z"
        xml.text("$header/p:NbOfTxs") shouldBe "3"
        xml.text("$header/p:CtrlSum") shouldBe "1350.75"
        xml.text("$header/p:InitgPty/p:Nm") shouldBe "Acme Industrial SL"
    }

    @Test
    fun `has one payment information block per execution date with the debtor and SEPA terms`() {
        val blocks = "/p:Document/p:CstmrCdtTrfInitn/p:PmtInf"

        xml.texts("$blocks/p:PmtInfId") shouldBe listOf("MSG-2026-12-19-1-1", "MSG-2026-12-19-1-2")
        xml.texts("$blocks/p:ReqdExctnDt/p:Dt") shouldBe listOf("2026-12-21", "2026-12-22")
        xml.texts("$blocks/p:NbOfTxs") shouldBe listOf("1", "2")
        xml.texts("$blocks/p:CtrlSum") shouldBe listOf("99.99", "1250.76")
        xml.texts("$blocks/p:PmtMtd") shouldBe listOf("TRF", "TRF")
        xml.texts("$blocks/p:PmtTpInf/p:SvcLvl/p:Cd") shouldBe listOf("SEPA", "SEPA")
        xml.texts("$blocks/p:ChrgBr") shouldBe listOf("SLEV", "SLEV")
        xml.texts("$blocks/p:Dbtr/p:Nm").toSet() shouldBe setOf("Acme Industrial SL")
        xml.texts("$blocks/p:DbtrAcct/p:Id/p:IBAN").toSet() shouldBe setOf("ES9121000418450200051332")
        xml.texts("$blocks/p:DbtrAgt/p:FinInstnId/p:BICFI").toSet() shouldBe setOf("CAIXESBBXXX")
    }

    @Test
    fun `describes each transfer with its reference, amount, creditor and remittance information`() {
        val transaction = "/p:Document/p:CstmrCdtTrfInitn/p:PmtInf[2]/p:CdtTrfTxInf[1]"

        xml.text("$transaction/p:PmtId/p:EndToEndId") shouldBe "INV-1"
        xml.text("$transaction/p:Amt/p:InstdAmt") shouldBe "1250.75"
        xml.text("$transaction/p:Amt/p:InstdAmt/@Ccy") shouldBe "EUR"
        xml.text("$transaction/p:CdtrAgt/p:FinInstnId/p:BICFI") shouldBe "DEUTDEFF"
        xml.text("$transaction/p:Cdtr/p:Nm") shouldBe "Northwind Traders"
        xml.text("$transaction/p:CdtrAcct/p:Id/p:IBAN") shouldBe "DE89370400440532013000"
        xml.text("$transaction/p:RmtInf/p:Ustrd") shouldBe "Invoice 2026/001"
    }

    @Test
    fun `leaves out the creditor agent and the remittance information when there are none`() {
        val transaction = "/p:Document/p:CstmrCdtTrfInitn/p:PmtInf[1]/p:CdtTrfTxInf[1]"

        xml.text("$transaction/p:PmtId/p:EndToEndId") shouldBe "INV-2"
        xml.count("$transaction/p:CdtrAgt") shouldBe 0
        xml.count("$transaction/p:RmtInf") shouldBe 0
    }

    @Test
    fun `gives the structured postal addresses of the debtor and the creditor when they are known`() {
        val zurich =
            PostalAddress
                .of(
                    streetName = "Bahnhofstrasse",
                    buildingNumber = "45",
                    postCode = "8001",
                    townName = "Zurich",
                    country = "CH",
                ).shouldSucceed()
        val madrid = PostalAddress.of(townName = "Madrid", country = "ES").shouldSucceed()
        val swiss = counterparty(4, "Helvetia AG", "CH9300762011623852957", bic = null).copy(address = zurich)
        val document =
            Pain001Document.render(
                PaymentBatch.of(
                    messageId = MessageId.parse("MSG-2").shouldSucceed(),
                    createdAt = Instant.parse("2026-12-19T10:15:30Z"),
                    debtor = debtor.copy(address = madrid),
                    transfers = listOf(transfer(5, swiss, "10.00", monday, "INV-5", remittance = null)),
                    today = monday,
                ),
            )
        val xml = Pain001Xml(document)

        Pain001Schema.load().validate(document).shouldBeEmpty()
        xml.text("//p:Dbtr/p:PstlAdr/p:TwnNm") shouldBe "Madrid"
        xml.text("//p:Dbtr/p:PstlAdr/p:Ctry") shouldBe "ES"
        xml.count("//p:Dbtr/p:PstlAdr/p:StrtNm") shouldBe 0
        xml.texts("//p:Cdtr/p:PstlAdr/*").shouldContainExactly("Bahnhofstrasse", "45", "8001", "Zurich", "CH")
    }

    @Test
    fun `leaves out the postal addresses when they are not known`() {
        xml.count("//p:PstlAdr") shouldBe 0
    }

    @Test
    fun `has control sums equal to the sum of the amounts it contains`() {
        val amounts = xml.texts("//p:CdtTrfTxInf/p:Amt/p:InstdAmt").map { it.toBigDecimal() }

        xml.text("/p:Document/p:CstmrCdtTrfInitn/p:GrpHdr/p:CtrlSum").toBigDecimal() shouldBe amounts.sumOf { it }
        xml.text("/p:Document/p:CstmrCdtTrfInitn/p:GrpHdr/p:NbOfTxs").toInt() shouldBe amounts.size
    }

    private fun counterparty(
        n: Long,
        name: String,
        iban: String,
        bic: Bic?,
    ) = Counterparty(CounterpartyId(UUID(0, n)), partyName(name), iban(iban), bic)

    private fun transfer(
        n: Long,
        creditor: Counterparty,
        amount: String,
        date: LocalDate,
        endToEndId: String,
        remittance: String?,
    ) = Transfer
        .draft(
            id = TransferId(UUID(1, n)),
            idempotencyKey = IdempotencyKey.parse("key-$n").shouldSucceed(),
            details =
                TransferDetails(
                    debtorAccountId = debtor.id,
                    creditorId = creditor.id,
                    amount = eur(amount),
                    endToEndId = EndToEndId.parse(endToEndId).shouldSucceed(),
                    remittanceInformation = remittance?.let { RemittanceInformation.parse(it).shouldSucceed() },
                    requestedExecutionDate = date,
                ),
            createdAt = Instant.parse("2026-12-19T10:00:00Z"),
            today = monday,
        ).shouldSucceed() to creditor
}
