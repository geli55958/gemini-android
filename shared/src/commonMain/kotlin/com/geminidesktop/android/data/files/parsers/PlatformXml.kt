package com.geminidesktop.android.data.files.parsers

/**
 * Lightweight platform-independent XML DOM node used by Office document parsers (DOCX/PPTX/XLSX).
 */
data class XmlElement(
    val localName: String,
    val attributes: Map<String, String> = emptyMap(),
    val children: List<XmlElement> = emptyList(),
    val text: String = ""
) {
    fun attr(name: String): String = attributes[name].orEmpty()

    val textContent: String
        get() = buildString { collectText(this) }

    private fun collectText(sb: StringBuilder) {
        sb.append(text)
        for (child in children) {
            child.collectText(sb)
        }
    }
}

/**
 * Parses an XML byte payload into an [XmlElement] tree with external entities disabled (XXE-safe).
 */
expect fun parseXmlElement(xmlBytes: ByteArray): XmlElement
