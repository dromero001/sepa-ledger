package io.github.dromero001.sepaledger.infrastructure.iso20022

import org.w3c.dom.Document
import org.w3c.dom.NodeList
import java.io.ByteArrayInputStream
import javax.xml.XMLConstants
import javax.xml.namespace.NamespaceContext
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.xpath.XPathConstants
import javax.xml.xpath.XPathFactory

/** A generated pain.001 document, queried with XPath; `p:` is the pain.001.001.09 namespace. */
class Pain001Xml(
    bytes: ByteArray,
) {
    private val document: Document =
        DocumentBuilderFactory
            .newInstance()
            .apply {
                isNamespaceAware = true
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            }.newDocumentBuilder()
            .parse(ByteArrayInputStream(bytes))

    private val xpath =
        XPathFactory.newInstance().newXPath().apply {
            namespaceContext =
                object : NamespaceContext {
                    override fun getNamespaceURI(prefix: String) =
                        if (prefix == "p") Pain001Schema.NAMESPACE else XMLConstants.NULL_NS_URI

                    override fun getPrefix(namespaceURI: String) = null

                    override fun getPrefixes(namespaceURI: String) = null
                }
        }

    fun text(path: String): String = xpath.evaluate(path, document)

    fun texts(path: String): List<String> {
        val nodes = xpath.evaluate(path, document, XPathConstants.NODESET) as NodeList
        return (0 until nodes.length).map { nodes.item(it).textContent }
    }

    fun count(path: String): Int = (xpath.evaluate("count($path)", document, XPathConstants.NUMBER) as Double).toInt()
}
