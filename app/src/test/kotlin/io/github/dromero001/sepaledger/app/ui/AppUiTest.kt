package io.github.dromero001.sepaledger.app.ui

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import io.github.dromero001.sepaledger.app.services
import io.github.dromero001.sepaledger.app.ui.common.Worker
import io.github.dromero001.sepaledger.application.TestApplication
import java.time.ZoneOffset

/** Runs [block] against the whole application on an in-memory ledger, in a 1440 x 900 window. */
@OptIn(ExperimentalTestApi::class)
fun runAppTest(
    app: TestApplication = TestApplication(),
    dialogs: FileDialogs = FakeFileDialogs(),
    darkTheme: Boolean = false,
    navigator: Navigator = Navigator(),
    newIdempotencyKey: () -> String = { "key-1" },
    block: ComposeUiTest.() -> Unit,
) = runDesktopComposeUiTest(width = 1440, height = 900) {
    setContent {
        SepaLedgerApp(
            services = app.services(),
            fileDialogs = dialogs,
            worker = Worker.Immediate,
            darkTheme = darkTheme,
            zone = ZoneOffset.UTC,
            navigator = navigator,
            newIdempotencyKey = newIdempotencyKey,
        )
    }
    block()
}
