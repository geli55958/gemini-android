package com.geminidesktop.android

import com.geminidesktop.android.domain.model.Message
import com.geminidesktop.android.domain.model.MessageRole
import com.geminidesktop.android.domain.model.MessageVersion
import com.geminidesktop.android.domain.model.Notebook
import com.geminidesktop.android.domain.model.NotebookInstructionPreset
import com.geminidesktop.android.domain.model.NotebookSource
import com.geminidesktop.android.domain.model.NotebookSourceOrigin
import com.geminidesktop.android.domain.protocol.BranchResolver
import com.geminidesktop.android.domain.protocol.ContextBuilder
import com.geminidesktop.android.domain.protocol.SseParser
import com.geminidesktop.android.domain.protocol.ThinkTagParser
import com.geminidesktop.android.domain.protocol.UrlNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {

    @Test
    fun sseParser_handlesArbitrarySplitsCrlfCommentsAndMultilineData() {
        val raw = buildString {
            append(": keep-alive comment\r\n")
            append("event: message\r\n")
            append("id: 1\r\n")
            append("data: line1\r\n")
            append("data: line2\r\n")
            append("\r\n")
            append("data: {\"ok\":true}\n\n")
            append("data: [DONE]")
        }

        // Feed 1 character at a time to stress chunk boundaries
        val parser = SseParser()
        val events = mutableListOf<com.geminidesktop.android.domain.protocol.SseEvent>()
        for (ch in raw) {
            events.addAll(parser.feed(ch.toString()))
        }
        events.addAll(parser.flush())

        assertEquals(3, events.size)
        assertEquals("message", events[0].event)
        assertEquals("1", events[0].id)
        assertEquals("line1\nline2", events[0].data)
        assertEquals("{\"ok\":true}", events[1].data)
        assertEquals("[DONE]", events[2].data)
    }

    @Test
    fun thinkTagParser_singleCharSplitFuzzing() {
        val sample = "Before <think>deep\nreasoning <notatag> here</think> Middle <thinking>second thought</thinking> After"
        val parser = ThinkTagParser()
        val thinking = StringBuilder()
        val text = StringBuilder()

        for (ch in sample) {
            val out = parser.feed(ch.toString())
            thinking.append(out.thinkingDelta)
            text.append(out.textDelta)
        }
        val flushed = parser.flush()
        thinking.append(flushed.thinkingDelta)
        text.append(flushed.textDelta)

        assertEquals("deep\nreasoning <notatag> here" + "second thought", thinking.toString())
        assertEquals("Before  Middle  After", text.toString())
    }

    @Test
    fun thinkTagParser_unclosedTagFlushesToThinking() {
        val parser = ThinkTagParser()
        val out1 = parser.feed("Hi <think>still thinking")
        val out2 = parser.flush()
        assertEquals("Hi ", out1.textDelta + out2.textDelta)
        assertEquals("still thinking", out1.thinkingDelta + out2.thinkingDelta)
    }

    @Test
    fun urlNormalizer_handlesGeminiAndOpenAiVariants() {
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:streamGenerateContent?alt=sse",
            UrlNormalizer.geminiStreamGenerateUrl("https://generativelanguage.googleapis.com/v1beta/", "models/gemini-2.5-flash")
        )
        assertEquals(
            "https://proxy.example.com/v1beta/models",
            UrlNormalizer.geminiModelsUrl("https://proxy.example.com/v1beta/models/")
        )
        assertEquals(
            "https://proxy.example.com/upload/v1beta/files",
            UrlNormalizer.geminiUploadUrl("https://proxy.example.com/v1")
        )
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            UrlNormalizer.openAiChatCompletionsUrl("https://api.openai.com/v1/chat/completions")
        )
        assertEquals(
            "http://localhost:11434/v1/chat/completions",
            UrlNormalizer.openAiChatCompletionsUrl("http://localhost:11434/")
        )
        assertEquals(
            "https://openrouter.ai/api/v1/models",
            UrlNormalizer.openAiModelsUrl("https://openrouter.ai/api/v1/models/")
        )
    }

    @Test
    fun branchResolver_resolvesTreeBranchesAndVersionSwitch() {
        val m1 = Message(
            id = "m1",
            conversationId = "c1",
            role = MessageRole.USER,
            activeVersionIndex = 0,
            versions = listOf(
                MessageVersion(id = "v1a", content = "Hello A", createdAt = 1L, updatedAt = 1L),
                MessageVersion(id = "v1b", content = "Hello B", createdAt = 2L, updatedAt = 2L)
            ),
            createdAt = 1L
        )
        val m2a = Message(
            id = "m2a",
            conversationId = "c1",
            role = MessageRole.ASSISTANT,
            parentMessageId = "m1",
            parentVersionId = "v1a",
            versions = listOf(MessageVersion(id = "v2a", content = "Reply A", createdAt = 3L, updatedAt = 3L)),
            createdAt = 3L
        )
        val m2b = Message(
            id = "m2b",
            conversationId = "c1",
            role = MessageRole.ASSISTANT,
            parentMessageId = "m1",
            parentVersionId = "v1b",
            versions = listOf(MessageVersion(id = "v2b", content = "Reply B", createdAt = 4L, updatedAt = 4L)),
            createdAt = 4L
        )

        val branchA = BranchResolver.resolveActiveBranch(listOf(m1, m2a, m2b))
        assertEquals(listOf("Hello A", "Reply A"), branchA.map { it.activeVersion.content })

        val switched = BranchResolver.switchVersion(listOf(m1, m2a, m2b), "m1", 1)
        val branchB = BranchResolver.resolveActiveBranch(switched)
        assertEquals(listOf("Hello B", "Reply B"), branchB.map { it.activeVersion.content })
    }

    @Test
    fun contextBuilder_assemblesNotebookSourcesAndStrictGrounding() {
        val notebook = Notebook(
            id = "nb1",
            title = "Quantum Notes",
            instructions = "Keep answers concise.",
            instructionPreset = NotebookInstructionPreset.TUTOR,
            strictGrounding = true,
            sources = listOf(
                NotebookSource(
                    id = "s1",
                    notebookId = "nb1",
                    title = "Paper A",
                    origin = NotebookSourceOrigin.TEXT,
                    enabled = true,
                    inlineText = "Entanglement links particles.",
                    createdAt = 1L,
                    updatedAt = 1L
                ),
                NotebookSource(
                    id = "s2",
                    notebookId = "nb1",
                    title = "Disabled Source",
                    origin = NotebookSourceOrigin.TEXT,
                    enabled = false,
                    inlineText = "Should not appear.",
                    createdAt = 1L,
                    updatedAt = 1L
                )
            ),
            createdAt = 1L,
            updatedAt = 1L
        )

        val built = ContextBuilder.buildSystemInstruction(
            globalSystemPrompt = "Global prompt",
            conversationSystemPromptOverride = "Override prompt",
            notebook = notebook
        )

        assertNotNull(built.systemInstruction)
        val sys = built.systemInstruction!!
        assertTrue(sys.contains("Override prompt"))
        assertTrue(!sys.contains("Global prompt"))
        assertTrue(sys.contains("patient, clear tutor"))
        assertTrue(sys.contains("STRICT GROUNDING"))
        assertTrue(sys.contains("[1] Paper A"))
        assertTrue(sys.contains("Entanglement links particles."))
        assertTrue(!sys.contains("Disabled Source"))
        assertEquals(1, built.enabledSourceCount)

        val empty = ContextBuilder.buildSystemInstruction()
        assertNull(empty.systemInstruction)
    }
}
