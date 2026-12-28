package io.github.dromero001.sepaledger.app.ui.accounts

import io.github.dromero001.sepaledger.app.ViewModelTest
import io.github.dromero001.sepaledger.application.AccountOverview
import io.github.dromero001.sepaledger.domain.money.eur
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class AccountsViewModelTest : ViewModelTest() {
    private val viewModel = AccountsViewModel(services, worker, notices)

    @Test
    fun `shows the accounts with their balances`() {
        val account = app.givenAccount(openingBalance = eur("1500.00"))

        viewModel.refresh()

        viewModel.state.value.accounts shouldBe listOf(AccountOverview(account, eur("1500.00")))
        viewModel.state.value.loaded shouldBe true
    }

    @Test
    fun `loads the demo data into an empty ledger and says so`() {
        viewModel.loadDemoData()

        viewModel.state.value.accounts shouldHaveSize 2
        lastNotice shouldBe "Loaded 2 accounts, 4 counterparties and 10 transfers of demo data"
    }

    @Test
    fun `explains why demo data cannot be loaded twice`() {
        viewModel.loadDemoData()
        viewModel.loadDemoData()

        lastNotice shouldBe "Demo data can only be loaded into an empty ledger"
        lastNoticeIsError shouldBe true
    }

    @Test
    fun `validates the new account form live, with the domain's messages`() {
        viewModel.startOpening()
        viewModel.editForm { it.copy(name = "Lumen Robotics SL", iban = "ES91 2100 0418 4502 0005 1333") }

        val form =
            viewModel.state.value.form
                .shouldNotBeNull()
        form.nameError.shouldBeNull()
        form.ibanError shouldBe "The check digits do not match: there is a typo in the IBAN"
        form.bicError.shouldBeNull()
        form.isValid shouldBe false
    }

    @Test
    fun `shows every missing field once the form is sent`() {
        viewModel.startOpening()
        viewModel.submitOpening()

        val form =
            viewModel.state.value.form
                .shouldNotBeNull()
        form.nameError shouldBe "Name is empty"
        form.ibanError shouldBe "The IBAN is empty"
        form.bicError shouldBe "The BIC is empty"
        app.listAccounts.execute().shouldBeEmpty()
    }

    @Test
    fun `opens the account, closes the form and lists it`() {
        viewModel.startOpening()
        viewModel.editForm {
            it.copy(
                name = "Lumen Robotics SL",
                iban = "ES91 2100 0418 4502 0005 1332",
                bic = "CAIXESBBXXX",
                openingBalance = "2500.00",
            )
        }

        viewModel.submitOpening()

        viewModel.state.value.form
            .shouldBeNull()
        viewModel.state.value.accounts
            .single()
            .balance shouldBe eur("2500.00")
        lastNotice shouldBe "Opened Lumen Robotics SL (ES91 2100 0418 4502 0005 1332) with 2,500.00 EUR"
    }

    @Test
    fun `keeps the form open and explains a rule the use case enforces`() {
        app.givenAccount()
        val taken =
            app.listAccounts
                .execute()
                .single()
                .account.iban
                .formatted()
        viewModel.startOpening()
        viewModel.editForm { it.copy(name = "Other", iban = taken, bic = "CAIXESBBXXX") }

        viewModel.submitOpening()

        viewModel.state.value.form
            .shouldNotBeNull()
        lastNotice shouldBe "There is already an account with IBAN $taken"
    }

    @Test
    fun `can be cancelled`() {
        viewModel.startOpening()
        viewModel.cancelOpening()

        viewModel.state.value.form
            .shouldBeNull()
    }

    @Test
    fun `turns an unexpected failure into a readable message`() {
        app.paymentFileRenderer.failure = IllegalStateException("Disk I/O error")

        viewModel.loadDemoData()

        lastNotice shouldBe "The operation could not be completed: Disk I/O error"
        lastNoticeIsError shouldBe true
    }
}
