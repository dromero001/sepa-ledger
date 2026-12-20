package io.github.dromero001.sepaledger.infrastructure.iso20022

/** Small camt.053.001.08 documents for the tests, valid against the schema unless a test breaks them on purpose. */
object Camt053Xml {
    fun document(
        statements: String = statement(),
        messageId: String = "CAMT-MSG-1",
        prolog: String = """<?xml version="1.0" encoding="UTF-8"?>""",
    ): ByteArray =
        """
        $prolog
        <Document xmlns="urn:iso:std:iso:20022:tech:xsd:camt.053.001.08">
          <BkToCstmrStmt>
            <GrpHdr><MsgId>$messageId</MsgId><CreDtTm>2026-12-21T18:00:00Z</CreDtTm></GrpHdr>
            $statements
          </BkToCstmrStmt>
        </Document>
        """.trimIndent().toByteArray()

    fun statement(
        entries: String = entry(),
        id: String = "STMT-2026-12-21",
        createdAt: String? = "2026-12-21T18:30:00+01:00",
        account: String = "<IBAN>ES9121000418450200051332</IBAN>",
    ): String =
        """
        <Stmt>
          <Id>$id</Id>
          ${createdAt?.let { "<CreDtTm>$it</CreDtTm>" } ?: ""}
          <Acct><Id>$account</Id></Acct>
          <Bal>
            <Tp><CdOrPrtry><Cd>CLBD</Cd></CdOrPrtry></Tp>
            <Amt Ccy="EUR">45850.00</Amt><CdtDbtInd>CRDT</CdtDbtInd><Dt><Dt>2026-12-21</Dt></Dt>
          </Bal>
          $entries
        </Stmt>
        """

    @Suppress("LongParameterList") // One parameter per element a test varies.
    fun entry(
        amount: String = "2400.00",
        currency: String = "EUR",
        direction: String = "DBIT",
        status: String = "BOOK",
        bookingDate: String? = "<Dt>2026-12-21</Dt>",
        valueDate: String? = null,
        reference: String? = "BANK-REF-1",
        details: String = transaction(),
    ): String =
        """
        <Ntry>
          <Amt Ccy="$currency">$amount</Amt>
          <CdtDbtInd>$direction</CdtDbtInd>
          <Sts><Cd>$status</Cd></Sts>
          ${bookingDate?.let { "<BookgDt>$it</BookgDt>" } ?: ""}
          ${valueDate?.let { "<ValDt>$it</ValDt>" } ?: ""}
          ${reference?.let { "<AcctSvcrRef>$it</AcctSvcrRef>" } ?: ""}
          <BkTxCd/>
          ${if (details.isEmpty()) "" else "<NtryDtls>$details</NtryDtls>"}
        </Ntry>
        """

    fun transaction(
        endToEndId: String? = "BB-2026-031",
        amount: String? = null,
        creditorName: String? = "Bergblick Uhren AG",
        creditorAccount: String? = "CH9300762011623852957",
        remittance: List<String> = listOf("Watch movements, order 31"),
    ): String {
        val parties =
            listOfNotNull(
                creditorName?.let { "<Cdtr><Pty><Nm>$it</Nm></Pty></Cdtr>" },
                creditorAccount?.let { "<CdtrAcct><Id><IBAN>$it</IBAN></Id></CdtrAcct>" },
            ).joinToString("")
        return """
            <TxDtls>
              ${endToEndId?.let { "<Refs><EndToEndId>$it</EndToEndId></Refs>" } ?: ""}
              ${amount?.let { "<Amt Ccy=\"EUR\">$it</Amt>" } ?: ""}
              ${if (parties.isEmpty()) "" else "<RltdPties>$parties</RltdPties>"}
              ${if (remittance.isEmpty()) {
            ""
        } else {
            "<RmtInf>${remittance.joinToString(
                "",
            ) { "<Ustrd>$it</Ustrd>" }}</RmtInf>"
        }}
            </TxDtls>
            """
    }
}
