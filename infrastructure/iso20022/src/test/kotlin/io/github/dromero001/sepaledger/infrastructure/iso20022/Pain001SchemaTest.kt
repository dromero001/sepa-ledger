package io.github.dromero001.sepaledger.infrastructure.iso20022

import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.URI
import java.net.URLConnection
import java.nio.file.Path
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import kotlin.io.path.outputStream

class Pain001SchemaTest {
    private val schema = Pain001Schema.load()

    @TempDir
    lateinit var directory: Path

    private fun document(groupHeader: String) =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pain.001.001.09">
          <CstmrCdtTrfInitn>
            <GrpHdr>$groupHeader</GrpHdr>
            <PmtInf>
              <PmtInfId>P-1</PmtInfId>
              <PmtMtd>TRF</PmtMtd>
              <ReqdExctnDt><Dt>2026-12-21</Dt></ReqdExctnDt>
              <Dbtr><Nm>Acme</Nm></Dbtr>
              <DbtrAcct><Id><IBAN>ES9121000418450200051332</IBAN></Id></DbtrAcct>
              <DbtrAgt><FinInstnId><BICFI>CAIXESBBXXX</BICFI></FinInstnId></DbtrAgt>
              <CdtTrfTxInf>
                <PmtId><EndToEndId>E2E-1</EndToEndId></PmtId>
                <Amt><InstdAmt Ccy="EUR">10.00</InstdAmt></Amt>
                <Cdtr><Nm>Northwind</Nm></Cdtr>
                <CdtrAcct><Id><IBAN>DE89370400440532013000</IBAN></Id></CdtrAcct>
              </CdtTrfTxInf>
            </PmtInf>
          </CstmrCdtTrfInitn>
        </Document>
        """.trimIndent().toByteArray()

    @Test
    fun `accepts a minimal valid message`() {
        val header =
            "<MsgId>M-1</MsgId><CreDtTm>2026-12-19T10:00:00Z</CreDtTm>" +
                "<NbOfTxs>1</NbOfTxs><InitgPty><Nm>Acme</Nm></InitgPty>"

        schema.validate(document(header)).shouldBeEmpty()
    }

    @Test
    fun `reports a message that breaks the schema, saying where and why`() {
        val headerWithoutMessageId =
            "<CreDtTm>2026-12-19T10:00:00Z</CreDtTm><NbOfTxs>1</NbOfTxs><InitgPty><Nm>Acme</Nm></InitgPty>"

        val problems = schema.validate(document(headerWithoutMessageId))

        problems.shouldNotBeEmpty()
        problems.first() shouldContain "Line 4"
        problems.first() shouldContain "cvc-complex-type.2.4.a"
        problems.first() shouldContain "MsgId"
    }

    @Test
    fun `refuses to read external entities`() {
        val withEntity =
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE Document [<!ENTITY secret SYSTEM "file:///etc/hostname">]>
            <Document xmlns="urn:iso:std:iso:20022:tech:xsd:pain.001.001.09">&secret;</Document>
            """.trimIndent().toByteArray()

        val problems = schema.validate(withEntity)

        problems.size shouldBe 1
        problems.single() shouldContain "accessExternalDTD"
    }

    @Test
    fun `loads the schema from inside a jar, as it is packaged in the application`() {
        val jar = directory.resolve("iso20022.jar")
        JarOutputStream(jar.outputStream()).use { output ->
            output.putNextEntry(JarEntry("iso20022/pain.001.001.09.xsd"))
            output.write(checkNotNull(javaClass.getResource("/iso20022/pain.001.001.09.xsd")).readBytes())
            output.closeEntry()
        }
        val inJar = URI("jar:${jar.toUri()}!/iso20022/pain.001.001.09.xsd").toURL()
        // Without the cache the jar is closed after reading, so that Windows lets the test delete it.
        URLConnection.setDefaultUseCaches("jar", false)

        val header =
            "<MsgId>M-1</MsgId><CreDtTm>2026-12-19T10:00:00Z</CreDtTm>" +
                "<NbOfTxs>1</NbOfTxs><InitgPty><Nm>Acme</Nm></InitgPty>"
        Pain001Schema.load(inJar).validate(document(header)).shouldBeEmpty()
    }
}
