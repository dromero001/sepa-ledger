package io.github.dromero001.sepaledger.infrastructure.iso20022

/** The official ISO 20022 schema of camt.053.001.08 (BankToCustomerStatementV08), ADR 13. */
class Camt053Schema private constructor(
    private val schema: Iso20022Schema,
) {
    /** The reasons why [document] is not a valid camt.053.001.08 message; empty when it is valid. */
    fun validate(document: ByteArray): List<String> = schema.validate(document)

    companion object {
        const val NAMESPACE = "urn:iso:std:iso:20022:tech:xsd:camt.053.001.08"

        /** The schema bundled with this module; it lives in a jar once the application is packaged. */
        fun load(): Camt053Schema = Camt053Schema(Iso20022Schema.bundled("camt.053.001.08.xsd"))
    }
}
