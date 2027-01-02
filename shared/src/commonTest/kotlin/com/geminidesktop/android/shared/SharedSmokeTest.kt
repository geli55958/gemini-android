package com.geminidesktop.android.shared

import com.geminidesktop.android.domain.protocol.SseParser
import com.geminidesktop.android.domain.protocol.ThinkTagParser
import com.geminidesktop.android.domain.protocol.UrlNormalizer
import com.geminidesktop.android.domain.util.AppBase64
import com.geminidesktop.android.domain.util.AppIdGenerator
import com.geminidesktop.android.domain.util.LenientJsonParser
import com.geminidesktop.android.domain.util.NumberFormatting
import com.geminidesktop.android.domain.util.optString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SharedSmokeTest {

    @Test
    fun pureUtilitiesWorkInCommonTest() {
        val id1 = AppIdGenerator.randomUuid()
        val id2 = AppIdGenerator.randomUuid()
        assertNotEquals(id1, id2)
        assertEquals(36, id1.length)

        val text = "Hello KMP 世界"
        assertEquals(text, AppBase64.decode(AppBase64.encodeToString(text.encodeToByteArray())).decodeToString())
        assertEquals("1.5 MB", NumberFormatting.formatFileSize(1_572_864L))

        val obj = LenientJsonParser.parseObjectOrNull("""{"k":"v"}""")
        assertEquals("v", obj?.optString("k"))
    }

    @Test
    fun pureProtocolParsersWorkInCommonTest() {
        assertEquals(
            "https://api.openai.com/v1",
            UrlNormalizer.normalizeOpenAiBaseUrl("https://api.openai.com/v1/")
        )

        val think = ThinkTagParser()
        val parts = listOf(think.feed("<think>step1</think>answer"), think.flush())
        assertEquals("step1", parts.joinToString("") { it.thinkingDelta })
        assertEquals("answer", parts.joinToString("") { it.textDelta })

        val sse = SseParser()
        val events = sse.feed("data: hello\n\n") + sse.flush()
        assertTrue(events.size == 1 && events.first().data == "hello")
    }
}
