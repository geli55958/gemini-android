package com.geminidesktop.android.data.files.parsers

import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

actual fun parseXmlElement(xmlBytes: ByteArray): XmlElement {
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { isXIncludeAware = false }
        runCatching { isExpandEntityReferences = false }
    }
    val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
    return convertElement(doc.documentElement)
}

private fun convertElement(element: Element): XmlElement {
    val local = (element.localName ?: element.tagName).substringAfter(':')
    val attrs = LinkedHashMap<String, String>()
    val attrMap = element.attributes
    if (attrMap != null) {
        for (i in 0 until attrMap.length) {
            val attr = attrMap.item(i)
            val attrLocal = (attr.localName ?: attr.nodeName).substringAfter(':')
            attrs[attrLocal] = attr.nodeValue.orEmpty()
        }
    }
    val children = mutableListOf<XmlElement>()
    val directText = StringBuilder()
    val nodes = element.childNodes
    for (i in 0 until nodes.length) {
        val node = nodes.item(i)
        when (node.nodeType) {
            Node.ELEMENT_NODE -> children.add(convertElement(node as Element))
            Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> directText.append(node.nodeValue.orEmpty())
        }
    }
    return XmlElement(
        localName = local,
        attributes = attrs,
        children = children,
        text = directText.toString()
    )
}
