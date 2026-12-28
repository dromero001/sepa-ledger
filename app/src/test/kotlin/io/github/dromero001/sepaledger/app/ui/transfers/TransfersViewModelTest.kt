package io.github.dromero001.sepaledger.app.ui.transfers

import io.github.dromero001.sepaledger.app.ViewModelTest
import io.github.dromero001.sepaledger.application.PaymentDocument
import io.github.dromero001.sepaledger.application.SettleTransfer
import io.github.dromero001.sepaledger.application.createTransfer
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.transfer.RejectReason
import io.github.dromero001.sepaledger.domain.transfer.TransferStatus
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.nio.file.Path

class TransfersViewModelTest : ViewModelTest() {
    private val debtor = app.givenAccount(openingBalance = eur("1000.00"))
    private val creditor = app.givenCounterparty()
    private val viewModel = TransfersViewModel(services, worker, notices)
    private val folder = Path.of("payments")

    private val statuses get() =
        viewModel.state.value.transfers
            .map { it.transfer.status }

    @Test
    fun `lists the transfers, and only those in the chosen status`() {
        app.givenSubmittedTransfer(debtor, creditor)
        app.givenSentTransfer(debtor, creditor)

        viewModel.refresh()
        statuses shouldBe listOf(TransferStatus.SENT, TransferStatus.SUBMITTED)

        viewModel.filterBy(TransferStatus.SUBMITTED)
        statuses shouldBe listOf(TransferStatus.SUBMITTED)
        viewModel.state.value.filter shouldBe TransferStatus.SUBMITTED
    }

    @Test
    fun `submits a draft, reserving its funds`() {
        app.createTransfer.execute(createTransfer(debtor.id, creditor.id))
        viewModel.refresh()

        viewModel.submit(
            viewModel.state.value.transfers
                .single()
                .transfer.id,
        )

        statuses shouldBe listOf(TransferStatus.SUBMITTED)
        lastNotice shouldBe "Submitted the transfer of 100.00 EUR to Northwind Traders; the funds are reserved"
    }

    @Test
    fun `explains why a transfer cannot be submitted`() {
        app.createTransfer.execute(createTransfer(debtor.id, creditor.id, amount = eur("5000.00")))
        viewModel.refresh()

        viewModel.submit(
            viewModel.state.value.transfers
                .single()
                .transfer.id,
        )

        lastNotice shouldBe "Insufficient funds: 1000.00 EUR available, 5000.00 EUR requested"
        lastNoticeIsError shouldBe true
    }

    @Test
    fun `selects only submitted transfers for export`() {
        val submitted = app.givenSubmittedTransfer(debtor, creditor)
        val sent = app.givenSentTransfer(debtor, creditor)
        viewModel.refresh()

        viewModel.toggleSelection(submitted.id)
        viewModel.toggleSelection(sent.id)

        viewModel.state.value.selected shouldBe setOf(submitted.id)
        viewModel.toggleSelection(submitted.id)
        viewModel.state.value.selected
            .shouldBeEmpty()
    }

    @Test
    fun `exports the selected transfers and delivers the pain_001 file to the chosen folder`() {
        val first = app.givenSubmittedTransfer(debtor, creditor, amount = eur("40.00"))
        val second = app.givenSubmittedTransfer(debtor, creditor, amount = eur("60.00"))
        viewModel.refresh()
        viewModel.toggleSelection(first.id)
        viewModel.toggleSelection(second.id)

        viewModel.exportSelected(folder)

        app.paymentFiles.files.keys shouldBe setOf(folder.resolve("MSG-1.xml"))
        statuses shouldBe listOf(TransferStatus.SENT, TransferStatus.SENT)
        viewModel.state.value.selected
            .shouldBeEmpty()
        viewModel.state.value.messages
            .single()
            .deliveredTo shouldBe folder.resolve("MSG-1.xml").toString()
        lastNotice shouldBe
            "Exported 2 transfers for 100.00 EUR as message MSG-1, delivered to ${folder.resolve("MSG-1.xml")}"
    }

    @Test
    fun `explains why a batch cannot mix debtor accounts`() {
        val other = app.givenAccount(openingBalance = eur("100.00"))
        val first = app.givenSubmittedTransfer(debtor, creditor)
        val second = app.givenSubmittedTransfer(other, creditor, amount = eur("10.00"))
        viewModel.refresh()
        viewModel.toggleSelection(first.id)
        viewModel.toggleSelection(second.id)

        viewModel.exportSelected(folder)

        lastNotice shouldBe "A batch can only contain transfers from one debtor account"
        viewModel.state.value.selected shouldBe setOf(first.id, second.id)
    }

    @Test
    fun `keeps an exported message that could not be saved, so that it can be delivered again`() {
        val submitted = app.givenSubmittedTransfer(debtor, creditor)
        app.paymentFiles.files[folder.resolve("MSG-1.xml")] = PaymentDocument("someone else's file".toByteArray())
        viewModel.refresh()
        viewModel.toggleSelection(submitted.id)

        viewModel.exportSelected(folder)

        lastNotice shouldBe
            "Exported message MSG-1, but its file was not delivered: ${folder.resolve("MSG-1.xml")} already exists " +
            "and holds another file; choose another name. Deliver it again from Payment files."
        viewModel.state.value.messages
            .single()
            .deliveredTo
            .shouldBeNull()

        viewModel.deliver(
            viewModel.state.value.messages
                .single()
                .messageId,
            Path.of("elsewhere"),
        )

        lastNotice shouldBe "Delivered message MSG-1 to ${Path.of("elsewhere", "MSG-1.xml")}"
    }

    @Test
    fun `asks for confirmation before marking a transfer settled, and settles nothing when cancelled`() {
        val sent = app.givenSentTransfer(debtor, creditor)
        viewModel.refresh()

        viewModel.startSettling(sent.id)
        viewModel.state.value.settling
            ?.transfer
            ?.id shouldBe sent.id
        viewModel.cancelSettling()

        viewModel.state.value.settling
            .shouldBeNull()
        statuses shouldBe listOf(TransferStatus.SENT)
    }

    @Test
    fun `marks a sent transfer as settled once the user confirms`() {
        val sent = app.givenSentTransfer(debtor, creditor)
        viewModel.refresh()

        viewModel.startSettling(sent.id)
        viewModel.confirmSettling()

        statuses shouldBe listOf(TransferStatus.SETTLED)
        viewModel.state.value.settling
            .shouldBeNull()
        lastNotice shouldBe "Settled the transfer of 100.00 EUR to Northwind Traders"
    }

    @Test
    fun `rejects a transfer with the reason the user picks`() {
        val sent = app.givenSentTransfer(debtor, creditor)
        viewModel.refresh()

        viewModel.startRejecting(sent.id)
        viewModel.state.value.rejecting
            ?.transfer
            ?.id shouldBe sent.id
        viewModel.reject(RejectReason.INCORRECT_ACCOUNT_NUMBER)

        viewModel.state.value.rejecting
            .shouldBeNull()
        statuses shouldBe listOf(TransferStatus.REJECTED)
        lastNotice shouldBe
            "Rejected the transfer of 100.00 EUR to Northwind Traders " +
            "(AC01 Account identifier incorrect (invalid IBAN)); the funds are back in the account"
    }

    @Test
    fun `can cancel a rejection`() {
        val sent = app.givenSentTransfer(debtor, creditor)
        viewModel.refresh()

        viewModel.startRejecting(sent.id)
        viewModel.cancelRejecting()

        viewModel.state.value.rejecting
            .shouldBeNull()
    }

    @Test
    fun `discards a draft once the user confirms, and not when cancelled`() {
        val draft = app.createTransfer.execute(createTransfer(debtor.id, creditor.id)).shouldSucceed()
        viewModel.refresh()

        viewModel.startDiscarding(draft.id)
        viewModel.cancelDiscarding()
        viewModel.confirmDiscarding()
        statuses shouldBe listOf(TransferStatus.DRAFT)

        viewModel.startDiscarding(draft.id)
        viewModel.confirmDiscarding()
        statuses shouldBe listOf(TransferStatus.DISCARDED)
        lastNotice shouldBe "Discarded the draft of 100.00 EUR to Northwind Traders"
    }

    @Test
    fun `records the return of a settled transfer with the reason the user picks`() {
        val sent = app.givenSentTransfer(debtor, creditor)
        app.settleTransfer.execute(SettleTransfer(sent.id)).shouldSucceed()
        viewModel.refresh()

        viewModel.startReturning(sent.id)
        viewModel.cancelReturning()
        viewModel.recordReturn(RejectReason.CLOSED_ACCOUNT_NUMBER)
        statuses shouldBe listOf(TransferStatus.SETTLED)

        viewModel.startReturning(sent.id)
        viewModel.recordReturn(RejectReason.CLOSED_ACCOUNT_NUMBER)
        statuses shouldBe listOf(TransferStatus.RETURNED)
        lastNotice shouldBe
            "Recorded the return of 100.00 EUR from Northwind Traders (AC04 Account closed); " +
            "the funds are back in the account"
    }
}
