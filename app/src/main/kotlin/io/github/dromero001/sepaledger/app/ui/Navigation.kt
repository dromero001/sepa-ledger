package io.github.dromero001.sepaledger.app.ui

import io.github.dromero001.sepaledger.domain.account.AccountId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The screens of the application. */
sealed interface Screen {
    data object Accounts : Screen

    data class AccountDetail(
        val accountId: AccountId,
    ) : Screen

    data object Counterparties : Screen

    data object Transfers : Screen

    data object NewTransfer : Screen

    data object BankStatements : Screen

    data object AuditLog : Screen

    data object Assistant : Screen
}

/** Which screen is shown. */
class Navigator(
    start: Screen = Screen.Accounts,
) {
    private val screen = MutableStateFlow(start)
    val current: StateFlow<Screen> = screen.asStateFlow()

    fun goTo(destination: Screen) {
        screen.value = destination
    }
}
