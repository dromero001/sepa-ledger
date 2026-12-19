package io.github.dromero001.sepaledger.infrastructure.iso20022

import org.xml.sax.ErrorHandler
import org.xml.sax.SAXParseException
import java.io.ByteArrayInputStream
import java.net.URL
import javax.xml.XMLConstants
import javax.xml.transform.stream.StreamSource
import javax.xml.validation.Schema
import javax.xml.validation.SchemaFactory

/**
 * The official ISO 20022 schema of pain.001.001.09 (CustomerCreditTransferInitiationV09), bundled as a resource
 * exactly as published on iso20022.org. External entities and schemas are disabled: validation reads nothing but the
 * document and this schema.
 */
class Pain001Schema private constructor(
    private val schema: Schema,
) {
    /** The reasons why [document] is not a valid pain.001.001.09 message; empty when it is valid. */
    fun validate(document: ByteArray): List<String> {
        val problems = mutableListOf<String>()
        val validator =
            schema.newValidator().apply {
                setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
                setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
                errorHandler =
                    object : ErrorHandler {
                        override fun warning(exception: SAXParseException) = Unit

                        override fun error(exception: SAXParseException) {
                            problems += describe(exception)
                        }

                        override fun fatalError(exception: SAXParseException) = throw exception
                    }
            }
        try {
            validator.validate(StreamSource(ByteArrayInputStream(document)))
        } catch (notWellFormed: SAXParseException) {
            problems += describe(notWellFormed)
        }
        return problems
    }

    private fun describe(exception: SAXParseException) =
        "Line ${exception.lineNumber}, column ${exception.columnNumber}: ${exception.message}"

    companion object {
        const val NAMESPACE = "urn:iso:std:iso:20022:tech:xsd:pain.001.001.09"
        private const val RESOURCE = "/iso20022/pain.001.001.09.xsd"

        /** The schema bundled with this module; it lives in a jar once the application is packaged. */
        fun load(): Pain001Schema =
            load(checkNotNull(Pain001Schema::class.java.getResource(RESOURCE)) { "Missing $RESOURCE" })

        internal fun load(schemaLocation: URL): Pain001Schema {
            val factory =
                SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI).apply {
                    setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                    setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
                    setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
                }
            // ACCESS_EXTERNAL_SCHEMA restricts the imports and includes inside the schema (it has none), not the
            // schema itself, which can be read from a file or from inside a jar.
            return Pain001Schema(factory.newSchema(schemaLocation))
        }
    }
}
