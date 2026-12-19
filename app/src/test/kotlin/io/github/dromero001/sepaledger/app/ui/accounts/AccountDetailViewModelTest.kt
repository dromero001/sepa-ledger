package io.github.dromero001.sepaledger.app.ui.accounts

import io.github.dromero001.sepaledger.app.ViewModelTest
import io.github.dromero001.sepaledger.domain.account.AccountId
import io.github.dromero001.sepaledger.domain.money.eur
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.util.UUID

class AccountDetailViewModelTest : ViewModelTest() {
    @Test
    fun `shows the statement of the account with its running balance`() {
        val account = app.givenAccount(openingBalance = eur("1000.00"))
        app.givenSubmittedTransfer(account, app.givenCounterparty(), amount = eur("250.00"))
        val viewModel = AccountDetailViewModel(account.id, services, worker, notices)

        viewModel.refresh()

        val statement =
            viewModel.state.value.statement
                .shouldNotBeNull()
        statement.lines.map { it.runningBalance } shouldBe listOf(eur("1000.00"), eur("750.00"))
    }

    @Test
    fun `explains that an account does not exist`() {
        val unknown = AccountId(UUID(0, 99))
        val viewModel = AccountDetailViewModel(unknown, services, worker, notices)

        viewModel.refresh()

        viewModel.state.value.statement
            .shouldBeNull()
        lastNotice shouldBe "There is no own account $unknown"
    }
}
