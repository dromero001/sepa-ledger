package io.github.dromero001.sepaledger.infrastructure.iso20022

import java.net.URL

/** The official ISO 20022 schema of pain.001.001.09 (CustomerCreditTransferInitiationV09). */
class Pain001Schema private constructor(
    private val schema: Iso20022Schema,
) {
    /** The reasons why [document] is not a valid pain.001.001.09 message; empty when it is valid. */
    fun validate(document: ByteArray): List<String> = schema.validate(document)

    companion object {
        const val NAMESPACE = "urn:iso:std:iso:20022:tech:xsd:pain.001.001.09"

        /** The schema bundled with this module; it lives in a jar once the application is packaged. */
        fun load(): Pain001Schema = Pain001Schema(Iso20022Schema.bundled("pain.001.001.09.xsd"))

        internal fun load(schemaLocation: URL): Pain001Schema = Pain001Schema(Iso20022Schema.load(schemaLocation))
    }
}
