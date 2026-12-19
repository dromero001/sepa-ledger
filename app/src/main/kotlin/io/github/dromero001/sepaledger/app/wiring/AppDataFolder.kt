package io.github.dromero001.sepaledger.app.wiring

import java.nio.file.Path

/**
 * The folder where each operating system expects an application to keep its data: the roaming application data
 * folder on Windows, Application Support on macOS and the XDG data folder on Linux.
 */
fun appDataFolder(
    osName: String = System.getProperty("os.name"),
    environment: Map<String, String> = System.getenv(),
    home: Path = Path.of(System.getProperty("user.home")),
): Path {
    val os = osName.lowercase()
    return when {
        os.startsWith("windows") -> {
            environment["APPDATA"]?.let { Path.of(it) }?.resolve(APP_NAME)
                ?: home.resolve("AppData/Roaming/$APP_NAME")
        }

        os.startsWith("mac") -> {
            home.resolve("Library/Application Support/$APP_NAME")
        }

        else -> {
            (environment["XDG_DATA_HOME"]?.let { Path.of(it) } ?: home.resolve(".local/share")).resolve(UNIX_NAME)
        }
    }
}

private const val APP_NAME = "SEPA Ledger"
private const val UNIX_NAME = "sepa-ledger"
