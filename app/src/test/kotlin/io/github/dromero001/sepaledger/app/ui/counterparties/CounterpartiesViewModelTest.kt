package io.github.dromero001.sepaledger.app.ui.counterparties

import io.github.dromero001.sepaledger.app.ViewModelTest
import io.github.dromero001.sepaledger.app.ui.common.AddressForm
import io.github.dromero001.sepaledger.domain.account.address
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test

class CounterpartiesViewModelTest : ViewModelTest() {
    private val viewModel = CounterpartiesViewModel(services, worker, notices)

    @Test
    fun `lists the counterparties`() {
        val counterparty = app.givenCounterparty()

        viewModel.refresh()

        viewModel.state.value.counterparties shouldBe listOf(counterparty)
    }

    @Test
    fun `adds a counterparty without BIC, which SEPA does not need`() {
        viewModel.startAdding()
        viewModel.editForm { it.copy(name = "Atelier Coquelicot SARL", iban = "FR1420041010050500013M02606") }

        viewModel.submitAdding()

        viewModel.state.value.form
            .shouldBeNull()
        viewModel.state.value.counterparties
            .single()
            .bic
            .shouldBeNull()
        lastNotice shouldBe "Added counterparty Atelier Coquelicot SARL (FR14 2004 1010 0505 0001 3M02 606)"
    }

    @Test
    fun `adds a counterparty outside the EEA with its postal address`() {
        viewModel.startAdding()
        viewModel.editForm {
            it.copy(
                name = "Bergblick Uhren AG",
                iban = "CH9300762011623852957",
                bic = "DEMOCHZZXXX",
                address = AddressForm(townName = "Zurich", country = "CH"),
            )
        }

        viewModel.submitAdding()

        viewModel.state.value.counterparties
            .single()
            .address shouldBe address("Zurich", "CH")
    }

    @Test
    fun `validates the fields live, including an incomplete address`() {
        viewModel.startAdding()
        viewModel.editForm { it.copy(bic = "DEUT", address = AddressForm(streetName = "Hauptstrasse")) }

        val form =
            viewModel.state.value.form
                .shouldNotBeNull()
        form.bicError shouldBe "A BIC has 8 or 11 characters, not 4"
        form.addressError shouldBe "Town name is empty"
        form.isValid shouldBe false
    }

    @Test
    fun `shows the required fields once the form is sent, and keeps it open`() {
        viewModel.startAdding()
        viewModel.submitAdding()

        val form =
            viewModel.state.value.form
                .shouldNotBeNull()
        form.nameError shouldBe "Name is empty"
        form.ibanError shouldBe "The IBAN is empty"
        form.bicError.shouldBeNull()
    }

    @Test
    fun `explains a duplicate IBAN`() {
        val existing = app.givenCounterparty()
        viewModel.startAdding()
        viewModel.editForm { it.copy(name = "Someone", iban = existing.iban.value) }

        viewModel.submitAdding()

        lastNotice shouldBe "There is already a counterparty with IBAN ${existing.iban.formatted()}"
        viewModel.cancelAdding()
        viewModel.state.value.form
            .shouldBeNull()
    }
}
