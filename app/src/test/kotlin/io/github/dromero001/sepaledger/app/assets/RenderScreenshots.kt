package io.github.dromero001.sepaledger.app.assets

import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import io.github.dromero001.sepaledger.app.ui.Navigator
import io.github.dromero001.sepaledger.app.ui.Screen
import io.github.dromero001.sepaledger.app.ui.runAppTest
import io.github.dromero001.sepaledger.application.FixedCurrentUser
import io.github.dromero001.sepaledger.application.ImportBankStatement
import io.github.dromero001.sepaledger.application.TestApplication
import io.github.dromero001.sepaledger.application.bankEntry
import io.github.dromero001.sepaledger.application.port.AssistantProvider
import io.github.dromero001.sepaledger.application.port.AssistantSettings
import io.github.dromero001.sepaledger.domain.money.eur
import io.github.dromero001.sepaledger.domain.reconciliation.BankEntry
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatement
import io.github.dromero001.sepaledger.domain.reconciliation.BankStatementId
import io.github.dromero001.sepaledger.domain.reconciliation.EntryDirection
import io.github.dromero001.sepaledger.domain.shouldSucceed
import io.github.dromero001.sepaledger.domain.success
import org.junit.jupiter.api.Tag
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.awt.image.BufferedImage
import java.time.Instant
import java.time.LocalDate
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

    /** The bank statements screen, with a statement of the Madrid account imported over the demo data. */
    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `renders the bank statements`(dark: Boolean) {
        val theme = if (dark) "dark" else "light"
        shoot("bank-statements-$theme", dark, Screen.BankStatements, prepare = { withBankStatement() })
    }

    private fun TestApplication.withBankStatement() {
        val transfers = listTransfers.execute().associateBy { it.transfer.details.endToEndId.value }
        val booked = { endToEndId: String ->
            val overview = transfers.getValue(endToEndId)
            bankEntry(overview.transfer, overview.creditor, bookingDate = LocalDate.parse("2026-12-21"))
        }
        val madrid = transfers.getValue("BB-2026-031").debtor
        val payment =
            BankEntry(
                reference = "BANK-2026-12-21-0007",
                direction = EntryDirection.CREDIT,
                amount = eur("5800.00"),
                booked = true,
                bookingDate = LocalDate.parse("2026-12-21"),
                endToEndId = "LR-INV-2026-311",
                creditorAccount = null,
                creditorName = null,
                remittanceInformation = "Payment of invoice LR-2026-311",
            )
        val fees =
            payment.copy(
                reference = "FEES-2026-12",
                direction = EntryDirection.DEBIT,
                amount = eur("12.50"),
                endToEndId = null,
                remittanceInformation = "Account fees December",
            )
        val document = "<Document>screenshot</Document>".toByteArray()
        bankStatementReader.willRead(
            document,
            BankStatement(
                id = BankStatementId.parse("STMT-2026-12-21").shouldSucceed(),
                messageId = "CAMT053-2026-12-21",
                createdAt = Instant.parse("2026-12-21T18:30:00Z"),
                accountIban = madrid.iban,
                entries =
                    listOf(
                        booked("BB-2026-031"),
                        booked("FA-2026-097"),
                        booked("VDL-NOV-CR"),
                        payment,
                        fees,
                    ),
            ),
        )
        importBankStatement.execute(ImportBankStatement("camt053-2026-12-21.xml", document)).shouldSucceed()
    }

    /** The assistant's screens, with a fake model standing in for the one the user would configure. */
    @ParameterizedTest
    @ValueSource(booleans = [false, true])
    fun `renders the assistant`(dark: Boolean) {
        val theme = if (dark) "dark" else "light"
        shoot("assistant-settings-$theme", dark, Screen.Assistant, prepare = { withAssistant() })
        shoot("rejection-explanation-$theme", dark, Screen.Transfers, prepare = { withAssistant() }) {
            onNodeWithTag("explain-VDL-NOV-CR").performClick()
            onNodeWithTag("ask-assistant").performClick()
        }
        shoot("invoice-suggestion-$theme", dark, Screen.NewTransfer, prepare = { withAssistant() }) {
            onNodeWithTag("invoice-text").performTextInput(INVOICE)
            onNodeWithTag("suggest-transfer").performClick()
        }
    }

    private fun TestApplication.withAssistant() {
        assistantSettings.settings =
            AssistantSettings(AssistantProvider.OPENAI_COMPATIBLE, "http://localhost:11434/v1", "llama3.2", "")
        languageModel.answer =
            success(
                "AC04 means Van Dijk Logistiek's bank closed the account behind this IBAN, so the 120.00 EUR came " +
                    "back to your account. Ask Van Dijk Logistiek for their new bank details, update the " +
                    "counterparty, and send the credit note again as a new transfer.",
            )
        languageModel.fields =
            success(
                mapOf(
                    "creditor_name" to "Atelier Coquelicot Studio",
                    "iban" to "FR14 2004 1010 0505 0001 3M02 606",
                    "amount" to "2310.00",
                    "currency" to "EUR",
                    "remittance_information" to "Invoice FA-2026-131, illustrations",
                    "end_to_end_id" to "FA-2026-131",
                ),
            )
    }

    private fun shoot(
        name: String,
        dark: Boolean,
        start: Screen,
        prepare: TestApplication.() -> Unit = {},
        steps: ComposeUiTest.() -> Unit = {},
    ) {
        val app = TestApplication(currentUser = FixedCurrentUser("ana.garcia"))
        app.demoData.load().shouldSucceed()
        app.prepare()
        val key = { "7c9e6679-7425-40de-944b-e07fc1f90ae7" }
        runAppTest(app, darkTheme = dark, navigator = Navigator(start), newIdempotencyKey = key) {
            steps()
            waitForIdle()
            folder.resolve("$name.png").writeBytes(captureWindow().toPng())
        }
    }
}

private val INVOICE =
    """
    ATELIER COQUELICOT STUDIO - 12 rue des Lilas, 75011 Paris
    Invoice FA-2026-131, 18/12/2026
    Illustrations for the 2027 catalogue
    Total due: 2 310,00 EUR
    Please pay to IBAN FR14 2004 1010 0505 0001 3M02 606
    """.trimIndent()

/**
 * The whole window, dialogs included: a dialog is a root of its own, drawn as a layer over the window, so every root
 * is captured and the layers are painted in order.
 */
@OptIn(ExperimentalTestApi::class)
private fun ComposeUiTest.captureWindow(): BufferedImage {
    val layers = onAllNodes(isRoot()).fetchSemanticsNodes().indices.map { onAllNodes(isRoot())[it] }
    val images = layers.map { it.captureToImage().toAwtImage() }
    val window = BufferedImage(images.first().width, images.first().height, BufferedImage.TYPE_INT_ARGB)
    window.createGraphics().apply {
        images.forEach { drawImage(it, 0, 0, null) }
        dispose()
    }
    return window
}
