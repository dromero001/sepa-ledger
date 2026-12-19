package io.github.dromero001.sepaledger.app.ui.accounts

import io.github.dromero001.sepaledger.app.LedgerServices
import io.github.dromero001.sepaledger.app.ui.common.Notices
import io.github.dromero001.sepaledger.app.ui.common.ViewModel
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.application.AccountStatement
import io.github.dromero001.sepaledger.domain.Outcome
import io.github.dromero001.sepaledger.domain.account.AccountId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AccountDetailState(
    val statement: AccountStatement? = null,
)

/** One account's statement: every posting with the running balance. */
class AccountDetailViewModel(
    private val accountId: AccountId,
    private val services: LedgerServices,
    worker: Worker,
    notices: Notices,
) : ViewModel(worker, notices) {
    private val mutableState = MutableStateFlow(AccountDetailState())
    val state: StateFlow<AccountDetailState> = mutableState.asStateFlow()

    fun refresh() =
        perform {
            when (val outcome = services.accountStatement.execute(accountId)) {
                is Outcome.Success -> mutableState.value = AccountDetailState(outcome.value)
                is Outcome.Failure -> notices.error(outcome.error.message)
            }
        }
}
