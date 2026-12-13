package com.geminidesktop.android.domain.protocol

import com.geminidesktop.android.domain.model.Attachment
import com.geminidesktop.android.domain.model.Limits
import com.geminidesktop.android.domain.model.Notebook
import com.geminidesktop.android.domain.model.NotebookInstructionPreset
import com.geminidesktop.android.domain.model.NotebookSource

data class BuiltContext(
    val systemInstruction: String?,
    val enabledSourceCount: Int,
    val totalSourceChars: Int
)

object ContextBuilder {

    fun buildSystemInstruction(
        globalSystemPrompt: String = "",
        conversationSystemPromptOverride: String? = null,
        notebook: Notebook? = null,
        sourceTextResolver: (NotebookSource) -> String? = { it.inlineText ?: it.attachment?.extractedTextPreview }
    ): BuiltContext {
        val sections = mutableListOf<String>()

        val basePrompt = conversationSystemPromptOverride?.trim()?.takeIf { it.isNotEmpty() }
            ?: globalSystemPrompt.trim().takeIf { it.isNotEmpty() }
        if (basePrompt != null) {
            sections.add(basePrompt)
        }

        var enabledCount = 0
        var totalChars = 0

        if (notebook != null) {
            val presetPrompt = when (notebook.instructionPreset) {
                NotebookInstructionPreset.DEFAULT -> ""
                NotebookInstructionPreset.TUTOR ->
                    "You are a patient, clear tutor. Explain concepts step by step using the notebook sources."
                NotebookInstructionPreset.REVIEWER ->
                    "You are a rigorous critical reviewer. Identify gaps, assumptions, and key evidence in the notebook sources."
                NotebookInstructionPreset.CUSTOM -> ""
            }
            if (presetPrompt.isNotEmpty()) {
                sections.add(presetPrompt)
            }
            if (notebook.instructions.isNotBlank()) {
                sections.add(notebook.instructions.trim())
            }

            val enabledSources = notebook.sources.filter { it.enabled }
            enabledCount = enabledSources.size

            if (enabledSources.isNotEmpty()) {
                val sb = StringBuilder()
                sb.appendLine("# Notebook Sources (${notebook.title})")
                if (notebook.strictGrounding) {
                    sb.appendLine(
                        "STRICT GROUNDING: Answer ONLY using the numbered sources below. " +
                            "Cite sources inline using [1], [2], etc. If the sources do not contain the answer, say so explicitly."
                    )
                } else {
                    sb.appendLine(
                        "Use the numbered sources below as primary context and cite them inline using [1], [2], etc. when referencing them."
                    )
                }

                var remainingBudget = Limits.MAX_NOTEBOOK_SOURCES_TOTAL_CHARS
                enabledSources.forEachIndexed { idx, source ->
                    if (remainingBudget <= 0) return@forEachIndexed
                    val rawText = sourceTextResolver(source).orEmpty().trim()
                    val clipped = rawText.take(minOf(Limits.MAX_SINGLE_SOURCE_CHARS, remainingBudget))
                    remainingBudget -= clipped.length
                    totalChars += clipped.length

                    sb.appendLine()
                    sb.appendLine("[${idx + 1}] ${source.title}")
                    if (clipped.isNotEmpty()) {
                        sb.appendLine(clipped)
                    }
                }
                sections.add(sb.toString().trim())
            }
        }

        val combined = sections.joinToString("\n\n").trim().takeIf { it.isNotEmpty() }
        return BuiltContext(
            systemInstruction = combined,
            enabledSourceCount = enabledCount,
            totalSourceChars = totalChars
        )
    }

    fun formatAttachmentTextBlock(
        attachment: Attachment,
        extractedText: String?
    ): String {
        val text = extractedText?.trim().orEmpty()
        if (text.isEmpty()) return ""
        return buildString {
            appendLine("<attachment name=\"${attachment.name}\" mime=\"${attachment.mimeType}\">")
            appendLine(text)
            append("</attachment>")
        }
    }
}
