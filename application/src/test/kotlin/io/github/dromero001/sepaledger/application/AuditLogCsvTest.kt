package io.github.dromero001.sepaledger.application

import io.github.dromero001.sepaledger.application.port.AuditRecord
import io.github.dromero001.sepaledger.application.port.AuditResult
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Test
import java.time.Instant

class AuditLogCsvTest {
    private val record =
        AuditRecord(
            occurredAt = Instant.parse("2026-12-19T09:00:00Z"),
            user = "david",
            command = "SubmitTransfer",
            details = "SubmitTransfer(transferId=42)",
            result = AuditResult.SUCCEEDED,
            message = "Submitted transfer 42",
        )

    @Test
    fun `writes a header and one line per record, oldest first, with CRLF line endings`() {
        val later = record.copy(occurredAt = Instant.parse("2026-12-19T09:05:30.250Z"), result = AuditResult.REJECTED)
        val rest = "Submitted transfer 42,SubmitTransfer(transferId=42)"

        AuditLogCsv.render(listOf(record, later)).split(CRLF) shouldBe
            listOf(
                "occurred_at,user,command,result,message,details",
                "2026-12-19T09:00:00Z,david,SubmitTransfer,SUCCEEDED,$rest",
                "2026-12-19T09:05:30.250Z,david,SubmitTransfer,REJECTED,$rest",
                "",
            )
    }

    @Test
    fun `quotes the fields that contain commas, quotes or line breaks, doubling the quotes`() {
        val q = '"'
        val tricky = record.copy(message = "Funds: 1.00 EUR, ${q}really$q", details = "one${LF}two")

        AuditLogCsv.render(listOf(tricky)).substringAfter("SUCCEEDED,") shouldBe
            "${q}Funds: 1.00 EUR, $q${q}really$q$q$q,${q}one${LF}two$q$CRLF"
    }

    @Test
    fun `neutralises fields that a spreadsheet would run as a formula`() {
        val formulas = listOf("=SUM(A1)", "+1", "-1", "@cmd", "${TAB}x").map { record.copy(user = it) }

        val users =
            AuditLogCsv
                .render(formulas)
                .split(CRLF)
                .drop(1)
                .dropLast(1)
                .map { it.split(',')[1] }

        users shouldBe listOf("'=SUM(A1)", "'+1", "'-1", "'@cmd", "'${TAB}x")
    }

    private companion object {
        const val CRLF = "\r\n"
        const val LF = "\n"
        const val TAB = "\t"
    }

    @Test
    fun `text that a spreadsheet splitting on semicolons would run as a formula is neutralised too`() {
        val record =
            AuditRecord(
                Instant.parse("2026-12-19T09:00:00Z"),
                "ana via MCP client a;=HYPERLINK(1)",
                "ImportBankStatement",
                "x; +1;y;-2",
                AuditResult.SUCCEEDED,
                "done; see note",
            )

        val line = AuditLogCsv.render(listOf(record)).lines()[1]

        line shouldBe
            "2026-12-19T09:00:00Z,ana via MCP client a;'=HYPERLINK(1),ImportBankStatement,SUCCEEDED," +
            "done; see note,x; '+1;y;'-2"
    }
}
