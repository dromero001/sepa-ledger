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
import io.github.dromero001.sepaledger.app.wiring.McpLauncher
import io.github.dromero001.sepaledger.app.wiring.SelfCheck
import org.jetbrains.skia.Image
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.system.exitProcess

/**
 * Opens the ledger in the user's app data folder and shows the window. With `--self-check`, checks the installation
 * on a throwaway database instead and exits with 0 when everything works; with `--mcp`, serves the ledger to an MCP
 * client over standard input and output (ADR 12). See [LaunchOptions].
 */
fun main(args: Array<String>) {
    val options = LaunchOptions.parse(args, AppContainer.defaultDatabase)
    when (options.mode) {
        LaunchOptions.Mode.SELF_CHECK -> selfCheck()
        LaunchOptions.Mode.MCP -> serveMcp(options.database)
        LaunchOptions.Mode.WINDOW -> showWindow(options.database)
    }
}

private fun showWindow(database: Path) {
    val container = AppContainer.open(database)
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

/**
 * The MCP server: standard output carries only the protocol's messages, so anything else a library prints is sent to
 * standard error instead. Ends when the client closes standard input.
 */
private fun serveMcp(database: Path): Nothing {
    val protocol = FileOutputStream(FileDescriptor.out)
    System.setOut(System.err)
    McpLauncher.serve(database, System.`in`, protocol)
    exitProcess(0)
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
