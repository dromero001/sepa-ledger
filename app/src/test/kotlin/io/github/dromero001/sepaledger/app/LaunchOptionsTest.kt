package io.github.dromero001.sepaledger.app

import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.nio.file.Path

class LaunchOptionsTest {
    private val defaultDatabase = Path.of("default.db")

    private fun parse(vararg args: String) = LaunchOptions.parse(arrayOf(*args), defaultDatabase)

    @Test
    fun `opens the window on the default database when nothing is asked`() {
        parse() shouldBe LaunchOptions(LaunchOptions.Mode.WINDOW, defaultDatabase)
    }

    @Test
    fun `checks the installation with --self-check`() {
        parse("--self-check").mode shouldBe LaunchOptions.Mode.SELF_CHECK
    }

    @Test
    fun `serves MCP over standard input and output with --mcp`() {
        parse("--mcp") shouldBe LaunchOptions(LaunchOptions.Mode.MCP, defaultDatabase)
    }

    @Test
    fun `opens another database with --database`() {
        parse("--mcp", "--database", "other/ledger.db") shouldBe
            LaunchOptions(LaunchOptions.Mode.MCP, Path.of("other/ledger.db"))
    }

    @Test
    fun `ignores arguments it does not know, such as the ones macOS adds when it opens an application`() {
        parse("-psn_0_12345") shouldBe LaunchOptions(LaunchOptions.Mode.WINDOW, defaultDatabase)
    }
}
