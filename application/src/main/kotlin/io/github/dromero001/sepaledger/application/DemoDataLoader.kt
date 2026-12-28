package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AccountRepository
import io.github.dromero001.sepaledger.application.port.CounterpartyRepository
import io.github.dromero001.sepaledger.application.port.TransactionRunner
import io.github.dromero001.sepaledger.domain.DomainError
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.Bic
import io.github.dromero001.sepaledger.domain.account.Counterparty
import io.github.dromero001.sepaledger.domain.account.Iban
import io.github.dromero001.sepaledger.domain.account.OwnAccount
import io.github.dromero001.sepaledger.domain.account.PartyName
import io.github.dromero001.sepaledger.domain.account.PostalAddress
import io.github.dromero001.sepaledger.domain.failure
import io.github.dromero001.sepaledger.domain.money.EUR
import io.github.dromero001.sepaledger.domain.money.Money
import io.github.dromero001.sepaledger.domain.sepa.EndToEndId
import io.github.dromero001.sepaledger.domain.sepa.RemittanceInformation
import io.github.dromero001.sepaledger.domain.success
import io.github.dromero001.sepaledger.domain.transfer.IdempotencyKey
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.Transfer
import java.time.Clock
import java.time.LocalDate

sealed interface DemoDataError : DomainError {
    data object LedgerNotEmpty : DemoDataError {
        override val message = "Demo data can only be loaded into an empty ledger"
    }
}

/** How much demo data was loaded. */
data class LoadedDemoData(
    val accounts: Int,
    val counterparties: Int,
    val transfers: Int,
)

/**
 * Fills an empty ledger with invented companies, valid example IBANs and transfers in every status, so that a reviewer
 * can try the application in one click.
 *
 * It is not a use case of its own: it drives the use cases the way a user would, so every step is an ordinary command
 * that runs in its own transaction, follows every rule and appears in the audit log. The names and addresses are
 * invented; the IBANs are the examples of the ISO 13616 IBAN registry, and the BICs are made up.
 */
class DemoDataLoader(
    private val transactions: TransactionRunner,
    private val accounts: AccountRepository,
    private val counterparties: CounterpartyRepository,
    private val useCases: UseCases,
    private val clock: Clock,
) {
    /** The use cases the demo goes through. */
    class UseCases(
        val openAccount: OpenAccountUseCase,
        val addCounterparty: AddCounterpartyUseCase,
        val createTransfer: CreateTransferUseCase,
        val submitTransfer: SubmitTransferUseCase,
        val exportBatch: ExportPain001BatchUseCase,
        val settleTransfer: SettleTransferUseCase,
        val rejectTransfer: RejectTransferUseCase,
        val discardDraft: DiscardDraftUseCase,
        val returnTransfer: ReturnTransferUseCase,
    )

    fun load(): Outcome<DemoDataError, LoadedDemoData> {
        val empty = transactions.inTransaction { accounts.findAll().isEmpty() && counterparties.findAll().isEmpty() }
        if (!empty) return failure(DemoDataError.LedgerNotEmpty)
        return success(Script(LocalDate.now(clock)).run())
    }

    private inner class Script(
        private val today: LocalDate,
    ) {
        private var transfers = 0

        fun run(): LoadedDemoData {
            val madrid = account("Lumen Robotics SL", "ES9121000418450200051332", "DEMOESMMXXX", "48250.00", madrid())
            val berlin = account("Lumen Robotics GmbH", "DE89370400440532013000", "DEMODEFFXXX", "15900.00", berlin())
            val atelier = counterparty("Atelier Coquelicot SARL", "FR1420041010050500013M02606", bic = null)
            val vanDijk = counterparty("Van Dijk Logistiek BV", "NL91ABNA0417164300", bic = "DEMONL2AXXX")
            val ferraro = counterparty("Officina Ferraro Srl", "IT60X0542811101000000123456", bic = null)
            val bergblick = counterparty("Bergblick Uhren AG", "CH9300762011623852957", "DEMOCHZZXXX", zurich())

            val discarded = draft(madrid, atelier, "1250.00", "FA-2026-118-BIS", "Invoice FA-2026-118, sent twice")
            useCases.discardDraft.execute(DiscardDraft(discarded.id)).getOrThrow()
            val returned = sent(berlin, ferraro, "310.00", "OF-55087", "Invoice 55087")
            useCases.settleTransfer.execute(SettleTransfer(returned.id)).getOrThrow()
            useCases.returnTransfer
                .execute(ReturnTransfer(returned.id, RejectReason.CLOSED_ACCOUNT_NUMBER))
                .getOrThrow()

            draft(madrid, atelier, "1250.00", "FA-2026-118", "Invoice FA-2026-118, design services", days = 2)
            draft(berlin, ferraro, "642.30", null, "Spare parts order 7781", days = 5)
            submitted(madrid, vanDijk, "3480.75", "VDL-DEC-2026", "Freight December 2026")
            submitted(madrid, ferraro, "860.00", "OF-55120", "Invoice 55120")
            submitted(berlin, vanDijk, "1975.40", "VDL-DE-0412", "Freight Hamburg - Rotterdam")
            sent(madrid, bergblick, "2400.00", "BB-2026-031", "Watch movements, order 31")
            val settled = sent(madrid, atelier, "499.90", "FA-2026-097", "Invoice FA-2026-097")
            useCases.settleTransfer.execute(SettleTransfer(settled.id)).getOrThrow()
            val rejected = submitted(madrid, vanDijk, "120.00", "VDL-NOV-CR", "Credit note November")
            useCases.rejectTransfer
                .execute(RejectTransfer(rejected.id, RejectReason.CLOSED_ACCOUNT_NUMBER))
                .getOrThrow()
            return LoadedDemoData(accounts = 2, counterparties = 4, transfers = transfers)
        }

        private fun account(
            name: String,
            iban: String,
            bic: String,
            openingBalance: String,
            address: PostalAddress,
        ): OwnAccount =
            useCases.openAccount
                .execute(
                    OpenAccount(
                        name = PartyName.parse(name).getOrThrow(),
                        iban = Iban.parse(iban).getOrThrow(),
                        bic = Bic.parse(bic).getOrThrow(),
                        openingBalance = euros(openingBalance),
                        address = address,
                    ),
                ).getOrThrow()

        private fun counterparty(
            name: String,
            iban: String,
            bic: String?,
            address: PostalAddress? = null,
        ): Counterparty =
            useCases.addCounterparty
                .execute(
                    AddCounterparty(
                        name = PartyName.parse(name).getOrThrow(),
                        iban = Iban.parse(iban).getOrThrow(),
                        bic = bic?.let { Bic.parse(it).getOrThrow() },
                        address = address,
                    ),
                ).getOrThrow()

        @Suppress("LongParameterList") // Each argument is one field of the transfer form.
        private fun draft(
            debtor: OwnAccount,
            creditor: Counterparty,
            amount: String,
            endToEndId: String?,
            remittance: String,
            days: Long = 0,
        ): Transfer =
            useCases.createTransfer
                .execute(
                    CreateTransfer(
                        idempotencyKey = IdempotencyKey.parse("demo-${++transfers}").getOrThrow(),
                        debtorAccountId = debtor.id,
                        creditorId = creditor.id,
                        amount = euros(amount),
                        endToEndId = endToEndId?.let { EndToEndId.parse(it).getOrThrow() },
                        remittanceInformation = RemittanceInformation.parse(remittance).getOrThrow(),
                        requestedExecutionDate = today.plusDays(days),
                    ),
                ).getOrThrow()

        private fun submitted(
            debtor: OwnAccount,
            creditor: Counterparty,
            amount: String,
            endToEndId: String,
            remittance: String,
        ): Transfer {
            val draft = draft(debtor, creditor, amount, endToEndId, remittance, days = 1)
            return useCases.submitTransfer.execute(SubmitTransfer(draft.id)).getOrThrow()
        }

        /** Submits and exports a transfer; the message is left undelivered, for the user to deliver. */
        private fun sent(
            debtor: OwnAccount,
            creditor: Counterparty,
            amount: String,
            endToEndId: String,
            remittance: String,
        ): Transfer {
            val submitted = submitted(debtor, creditor, amount, endToEndId, remittance)
            useCases.exportBatch.execute(ExportPain001Batch(listOf(submitted.id))).getOrThrow()
            return submitted
        }

        private fun euros(amount: String): Money = Money.parse(amount, EUR).getOrThrow()

        private fun madrid() = address("Calle de Alcala", "42", "28014", "Madrid", "ES")

        private fun berlin() = address("Friedrichstrasse", "118", "10117", "Berlin", "DE")

        private fun zurich() = address("Bahnhofstrasse", "10", "8001", "Zurich", "CH")

        private fun address(
            street: String,
            building: String,
            postCode: String,
            town: String,
            country: String,
        ): PostalAddress = PostalAddress.of(street, building, postCode, town, country).getOrThrow()
    }
}
