package com.geminidesktop.android.domain.protocol

data class SseEvent(
    val event: String? = null,
    val data: String,
    val id: String? = null
)

/**
 * Incremental Server-Sent Events (SSE) parser supporting arbitrary chunk boundaries,
 * CRLF/LF line endings, multi-line `data:` fields, and comment lines (`:`).
 */
class SseParser {
    private val lineBuffer = StringBuilder()
    private val dataLines = mutableListOf<String>()
    private var currentEvent: String? = null
    private var currentId: String? = null
    private var lastWasCr: Boolean = false

    fun feed(chunk: String): List<SseEvent> {
        if (chunk.isEmpty()) return emptyList()
        val emitted = mutableListOf<SseEvent>()
        var i = 0
        while (i < chunk.length) {
            val ch = chunk[i]
            if (lastWasCr) {
                lastWasCr = false
                if (ch == '\n') {
                    i++
                    continue
                }
            }
            if (ch == '\r') {
                processLine(lineBuffer.toString(), emitted)
                lineBuffer.setLength(0)
                if (i + 1 < chunk.length && chunk[i + 1] == '\n') {
                    i++
                } else if (i + 1 == chunk.length) {
                    lastWasCr = true
                }
            } else if (ch == '\n') {
                processLine(lineBuffer.toString(), emitted)
                lineBuffer.setLength(0)
            } else {
                lineBuffer.append(ch)
            }
            i++
        }
        return emitted
    }

    fun flush(): List<SseEvent> {
        val emitted = mutableListOf<SseEvent>()
        if (lineBuffer.isNotEmpty()) {
            processLine(lineBuffer.toString(), emitted)
            lineBuffer.setLength(0)
        }
        dispatchEvent(emitted)
        return emitted
    }

    fun reset() {
        lineBuffer.setLength(0)
        dataLines.clear()
        currentEvent = null
        currentId = null
        lastWasCr = false
    }

    private fun processLine(line: String, out: MutableList<SseEvent>) {
        if (line.isEmpty()) {
            dispatchEvent(out)
            return
        }
        if (line.startsWith(":")) {
            return
        }
        val colonIdx = line.indexOf(':')
        val field: String
        val value: String
        if (colonIdx == -1) {
            field = line
            value = ""
        } else {
            field = line.substring(0, colonIdx)
            val rawValue = line.substring(colonIdx + 1)
            value = if (rawValue.startsWith(" ")) rawValue.substring(1) else rawValue
        }

        when (field) {
            "data" -> dataLines.add(value)
            "event" -> currentEvent = value
            "id" -> currentId = value
        }
    }

    private fun dispatchEvent(out: MutableList<SseEvent>) {
        if (dataLines.isEmpty()) {
            currentEvent = null
            currentId = null
            return
        }
        out.add(
            SseEvent(
                event = currentEvent,
                data = dataLines.joinToString("\n"),
                id = currentId
            )
        )
        dataLines.clear()
        currentEvent = null
        currentId = null
    }
}
