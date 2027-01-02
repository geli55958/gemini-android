@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.geminidesktop.android.data.files.parsers

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSXMLParser
import platform.Foundation.NSXMLParserDelegateProtocol
import platform.Foundation.create
import platform.darwin.NSObject

actual fun parseXmlElement(xmlBytes: ByteArray): XmlElement {
    val data = if (xmlBytes.isEmpty()) {
        NSData()
    } else {
        xmlBytes.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = xmlBytes.size.toULong())
        }
    }
    val parser = NSXMLParser(data = data).apply {
        shouldProcessNamespaces = true
        shouldReportNamespacePrefixes = false
        shouldResolveExternalEntities = false
    }
    val delegate = TreeBuildingXmlDelegate()
    parser.delegate = delegate
    val ok = parser.parse()
    if (!ok || delegate.root == null) {
        val msg = delegate.errorMessage ?: parser.parserError?.localizedDescription ?: "Invalid XML"
        throw IllegalArgumentException("XML parse failed: $msg")
    }
    return delegate.root!!
}

private class MutableXmlNode(
    val localName: String,
    val attributes: Map<String, String>
) {
    val children = mutableListOf<MutableXmlNode>()
    val text = StringBuilder()

    fun toImmutable(): XmlElement = XmlElement(
        localName = localName,
        attributes = attributes,
        children = children.map { it.toImmutable() },
        text = text.toString()
    )
}

private class TreeBuildingXmlDelegate : NSObject(), NSXMLParserDelegateProtocol {
    private val stack = mutableListOf<MutableXmlNode>()
    var root: XmlElement? = null
    var errorMessage: String? = null

    override fun parser(
        parser: NSXMLParser,
        didStartElement: String,
        namespaceURI: String?,
        qualifiedName: String?,
        attributes: Map<Any?, *>
    ) {
        val local = didStartElement.substringAfter(':')
        val attrMap = LinkedHashMap<String, String>()
        attributes.forEach { (k, v) ->
            val key = k?.toString()?.substringAfter(':') ?: return@forEach
            attrMap[key] = v?.toString().orEmpty()
        }
        val node = MutableXmlNode(localName = local, attributes = attrMap)
        stack.lastOrNull()?.children?.add(node)
        stack.add(node)
    }

    override fun parser(parser: NSXMLParser, foundCharacters: String) {
        stack.lastOrNull()?.text?.append(foundCharacters)
    }

    override fun parser(
        parser: NSXMLParser,
        didEndElement: String,
        namespaceURI: String?,
        qualifiedName: String?
    ) {
        val popped = stack.removeLastOrNull() ?: return
        if (stack.isEmpty()) {
            root = popped.toImmutable()
        }
    }

    override fun parser(parser: NSXMLParser, parseErrorOccurred: NSError) {
        errorMessage = parseErrorOccurred.localizedDescription
    }
}
