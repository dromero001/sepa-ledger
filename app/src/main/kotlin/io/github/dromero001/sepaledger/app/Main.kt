package io.github.dromero001.sepaledger.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.dromero001.sepaledger.app.ui.SepaLedgerApp
import io.github.dromero001.sepaledger.app.ui.SwingFileDialogs
import io.github.dromero001.sepaledger.app.ui.common.BackgroundWorker
import io.github.dromero001.sepaledger.app.wiring.AppContainer
import io.github.dromero001.sepaledger.app.wiring.SelfCheck
import org.jetbrains.skia.Image
import java.nio.file.Files
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.system.exitProcess

/**
 * Opens the ledger in the user's app data folder and shows the window; with `--self-check`, checks the installation
 * on a throwaway database instead and exits with 0 when everything works.
 */
fun main(args: Array<String>) {
    if ("--self-check" in args) selfCheck()
    val container = AppContainer.open()
    val worker = BackgroundWorker()
    val fileDialogs = SwingFileDialogs()
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "SEPA Ledger",
            icon = appIcon(),
            state = rememberWindowState(size = DpSize(1360.dp, 860.dp)),
        ) {
            SepaLedgerApp(container.services, fileDialogs, worker, darkTheme = isSystemInDarkTheme())
        }
    }
}

/** The window icon, from the same image the installers use. */
private fun appIcon(): BitmapPainter? =
    object {}.javaClass.getResourceAsStream("/icon.png")?.use { stream ->
        BitmapPainter(Image.makeFromEncoded(stream.readBytes()).toComposeImageBitmap())
    }

@OptIn(ExperimentalPathApi::class)
private fun selfCheck(): Nothing {
    val folder = Files.createTempDirectory("sepa-ledger-self-check")
    val problems = SelfCheck.run(folder)
    folder.deleteRecursively()
    problems.forEach(System.err::println)
    println(if (problems.isEmpty()) "SEPA Ledger self-check passed" else "SEPA Ledger self-check failed")
    exitProcess(if (problems.isEmpty()) 0 else 1)
}
