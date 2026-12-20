package io.github.dromero001.sepaledger.app.wiring

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createFile

class SelfCheckTest {
    @TempDir
    lateinit var folder: Path

    @Test
    fun `runs the whole stack on a throwaway database and finds nothing wrong`() {
        SelfCheck.run(folder).shouldBeEmpty()
    }

    @Test
    fun `also checks the MCP server on the same database, and reports its problems`() {
        var checked = 0

        val problems =
            SelfCheck.run(folder) {
                checked++
                listOf("MCP server: broken")
            }

        problems shouldBe listOf("MCP server: broken")
        checked shouldBe 1
    }

    @Test
    fun `also imports a camt_053 statement of the sent demo transfer, which reconciles as a match`() {
        SelfCheck.run(folder).shouldBeEmpty()

        val services = AppContainer.open(folder.resolve("self-check.db")).services
        services.listBankStatements.execute() shouldHaveSize 1
        services.listAuditRecords
            .execute()
            .last { it.command == "ImportBankStatement" }
            .message shouldContain
            "1 to settle"
    }

    @Test
    fun `reports what went wrong instead of throwing`() {
        val notAFolder = folder.resolve("file").createFile()

        SelfCheck.run(notAFolder).single() shouldStartWith "Failed: "
    }
}
