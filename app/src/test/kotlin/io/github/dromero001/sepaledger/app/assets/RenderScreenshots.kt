package io.github.dromero001.sepaledger.app.assets

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.dromero001.sepaledger.app.ui.Navigator
import io.github.dromero001.sepaledger.app.ui.Screen
import io.github.dromero001.sepaledger.app.ui.runAppTest
import io.github.dromero001.sepaledger.application.FixedCurrentUser
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.domain.shouldSucceed
import org.junit.jupiter.api.Tag
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import kotlin.io.path.createDirectories
import kotlin.io.path.writeBytes

/**
 * Renders the screenshots of the README from the real screens, on the demo data, in light and dark.
 * Run by `./gradlew renderScreenshots`, which writes them to docs/screenshots.
 */
@Tag("screenshots")
@OptIn(ExperimentalTestApi::class)
class RenderScreenshots {
    private val folder = outputFolder("screenshots.dir").createDirectories()

    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `renders every screen`(dark: Boolean) {
        val theme = if (dark) "dark" else "light"
        shoot("accounts-$theme", dark, Screen.Accounts)
        shoot("transfers-$theme", dark, Screen.Transfers)
        shoot("audit-log-$theme", dark, Screen.AuditLog)
        shoot("counterparties-$theme", dark, Screen.Counterparties)
        shoot("account-statement-$theme", dark, Screen.Accounts) {
            onNodeWithText("Lumen Robotics SL").performClick()
        }
        shoot("new-transfer-$theme", dark, Screen.NewTransfer) {
            onNodeWithTag("transfer-creditor").performClick()
            onNodeWithText("Bergblick Uhren AG", substring = true).performClick()
            onNodeWithTag("transfer-amount").performTextInput("1250.5")
            onNodeWithTag("transfer-end-to-end-id").performTextInput("BB-2027-002")
            onNodeWithTag("transfer-remittance").performTextInput("Movements, order 2 - Lieferung nº 2")
        }
    }

    private fun shoot(
        name: String,
        dark: Boolean,
        start: Screen,
        steps: ComposeUiTest.() -> Unit = {},
    ) {
        val app = TestApplication(currentUser = FixedCurrentUser("ana.garcia"))
        app.demoData.load().shouldSucceed()
        val key = { "7c9e6679-7425-40de-944b-e07fc1f90ae7" }
        runAppTest(app, darkTheme = dark, navigator = Navigator(start), newIdempotencyKey = key) {
            steps()
            waitForIdle()
            folder.resolve("$name.png").writeBytes(onRoot().captureToImage().toAwtImage().toPng())
        }
    }
}
