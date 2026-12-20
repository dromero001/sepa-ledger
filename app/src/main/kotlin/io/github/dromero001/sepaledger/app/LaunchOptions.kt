package io.github.dromero001.sepaledger.app

import java.nio.file.Path

/**
 * What the program was started to do. With no option it opens the window; `--self-check` checks the installation;
 * `--mcp` serves the ledger to an MCP client over standard input and output (ADR 12). `--database <file>` opens
 * another ledger file than the one in the user's application data folder. Other arguments are ignored, as macOS may
 * add its own when it opens an application.
 */
data class LaunchOptions(
    val mode: Mode,
    val database: Path,
) {
    enum class Mode { WINDOW, SELF_CHECK, MCP }

    companion object {
        fun parse(
            args: Array<String>,
            defaultDatabase: Path,
        ): LaunchOptions {
            val mode =
                when {
                    "--self-check" in args -> Mode.SELF_CHECK
                    "--mcp" in args -> Mode.MCP
                    else -> Mode.WINDOW
                }
            val database = args.getOrNull(args.indexOf("--database") + 1)?.takeIf { "--database" in args }
            return LaunchOptions(mode, database?.let(Path::of) ?: defaultDatabase)
        }
    }
}
