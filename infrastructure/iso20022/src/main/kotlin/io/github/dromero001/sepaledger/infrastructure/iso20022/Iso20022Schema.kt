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
 * An official ISO 20022 message schema, bundled as a resource exactly as published on iso20022.org. External
 * entities and schemas are disabled: validation reads nothing but the document and this schema.
 */
class Iso20022Schema private constructor(
    private val schema: Schema,
) {
    /** The reasons why [document] is not valid against the schema; empty when it is valid. */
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

    companion object {
        /** Where a problem is in the document, and what it is. */
        fun describe(exception: SAXParseException) =
            "Line ${exception.lineNumber}, column ${exception.columnNumber}: ${exception.message}"

        /** The schema at [schemaLocation], which can be a file or an entry inside a jar. */
        fun load(schemaLocation: URL): Iso20022Schema {
            val factory =
                SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI).apply {
                    setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                    setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "")
                    setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "")
                }
            // ACCESS_EXTERNAL_SCHEMA restricts the imports and includes inside the schema (the ISO schemas have
            // none), not the schema itself, which can be read from a file or from inside a jar.
            return Iso20022Schema(factory.newSchema(schemaLocation))
        }

        /** A schema bundled with this module under `/iso20022/`. */
        internal fun bundled(fileName: String): Iso20022Schema {
            val resource = "/iso20022/$fileName"
            return load(checkNotNull(Iso20022Schema::class.java.getResource(resource)) { "Missing $resource" })
        }
    }
}
