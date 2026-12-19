package io.github.dromero001.sepaledger.app.ui

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.shouldSucceed
import org.junit.jupiter.api.Test

/** Moving around the application: the statement of an account, the filters and the theme. */
@OptIn(ExperimentalTestApi::class)
class NavigationUiTest {
    private val app = TestApplication()

    @Test
    fun `opens the statement of an account and goes back`() {
        val account = app.givenAccount(openingBalance = eur("1000.00"))
        app.givenSubmittedTransfer(account, app.givenCounterparty(), amount = eur("250.00"))

        runAppTest(app) {
            onNodeWithTag("account-${account.iban}").performClick()

            onNodeWithText("Funds reserved for transfer INV-2026-0042").assertExists()
            onNodeWithText("-250.00 EUR").assertExists()
            onAllNodesWithText("750.00 EUR").assertCountEquals(2) // the running balance and the balance above
            onNodeWithText("All accounts").performClick()
            onNodeWithTag("open-account").assertExists()
        }
    }

    @Test
    fun `filters the transfers and the audit log`() {
        app.demoData.load().shouldSucceed()

        runAppTest(app) {
            onNodeWithTag("nav-Transfers").performClick()
            onNodeWithTag("filter-SETTLED").performClick()
            onNodeWithText("Atelier Coquelicot SARL").assertExists()
            onNodeWithText("Van Dijk Logistiek BV").assertDoesNotExist()

            onNodeWithTag("nav-Audit log").performClick()
            onNodeWithText("Rejected").performClick()
            onNodeWithText("OpenAccount").assertDoesNotExist()
        }
    }

    @Test
    fun `lists the counterparties and switches to the dark theme`() {
        app.demoData.load().shouldSucceed()

        runAppTest(app) {
            onNodeWithTag("nav-Counterparties").performClick()
            onNodeWithText("Bergblick Uhren AG").assertExists()
            onNodeWithText("Outside the EEA").assertExists()

            onNodeWithTag("dark-theme").assertIsOff().performClick()
            onNodeWithTag("dark-theme").assertIsOn()
        }
    }
}
