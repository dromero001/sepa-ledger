package io.github.dromero001.sepaledger.app.wiring

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.nio.file.Path

class AppDataFolderTest {
    private val home = Path.of("/home/ana")

    @Test
    fun `uses the roaming application data folder on Windows`() {
        val roaming = """C:\Users\ana\AppData\Roaming"""

        appDataFolder("Windows 11", mapOf("APPDATA" to roaming), home) shouldBe Path.of(roaming, "SEPA Ledger")
    }

    @Test
    fun `falls back to the home folder on Windows without APPDATA`() {
        appDataFolder("Windows 11", emptyMap(), home) shouldBe home.resolve("AppData/Roaming/SEPA Ledger")
    }

    @Test
    fun `uses Application Support on macOS`() {
        appDataFolder("Mac OS X", emptyMap(), home) shouldBe home.resolve("Library/Application Support/SEPA Ledger")
    }

    @Test
    fun `follows the XDG base directories on Linux`() {
        appDataFolder("Linux", mapOf("XDG_DATA_HOME" to "/data/ana"), home) shouldBe Path.of("/data/ana/sepa-ledger")
        appDataFolder("Linux", emptyMap(), home) shouldBe home.resolve(".local/share/sepa-ledger")
    }
}
