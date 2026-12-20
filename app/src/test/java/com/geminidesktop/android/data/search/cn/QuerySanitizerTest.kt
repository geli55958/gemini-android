package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuerySanitizerTest {

    @Test
    fun stripsConversationalFillersCodeBlocksUrlsAndTruncatesSafely() {
        assertEquals(
            "小米SU7最新评测",
            QuerySanitizer.sanitize("请问帮我查一下小米SU7最新评测吗？")
        )
        assertEquals(
            "DeepSeek R1 部署教程",
            QuerySanitizer.sanitize("帮我搜一下 https://example.com/abc DeepSeek R1 部署教程 ```kotlin\nval x = 1\n``` 谢谢！")
        )

        val longWithEmoji = "华为Mate70系列真机实测与影像对比分析报告汇总说明详细解读版本".repeat(2) + "🔥"
        val truncated = QuerySanitizer.sanitize(longWithEmoji, maxLength = 48)
        assertTrue(truncated.length <= 48)
        assertFalse(Character.isHighSurrogate(truncated.last()))
    }

    @Test
    fun offModeNeverSearchesAndAlwaysModeAlwaysSearchesWhenNonEmpty() {
        val off = QuerySanitizer.plan(CnSearchMode.OFF, "B站小米SU7最新评测")
        assertFalse(off.shouldSearch)
        assertEquals("mode_off", off.skipReason)

        val always = QuerySanitizer.plan(CnSearchMode.ALWAYS, "hi")
        assertTrue(always.shouldSearch)
        assertEquals("hi", always.sanitizedQuery)
        assertEquals(CnEngineId.DEFAULT_ALL, always.preferredEngines)
    }

    @Test
    fun autoModeUsesPureLocalHeuristicsForTriggerAndSkip() {
        val biliPlan = QuerySanitizer.plan(CnSearchMode.AUTO, "B站有哪些口碑好的装机UP主推荐？")
        assertTrue(biliPlan.shouldSearch)
        assertEquals(CnEngineId.BILIBILI, biliPlan.preferredEngines.first())

        val wechatPlan = QuerySanitizer.plan(CnSearchMode.AUTO, "微信公众号关于2026年国补最新政策解读")
        assertTrue(wechatPlan.shouldSearch)
        assertEquals(CnEngineId.WECHAT, wechatPlan.preferredEngines.first())

        val toutiaoPlan = QuerySanitizer.plan(CnSearchMode.AUTO, "今日头条今天有什么突发新闻热搜")
        assertTrue(toutiaoPlan.shouldSearch)
        assertEquals(CnEngineId.TOUTIAO, toutiaoPlan.preferredEngines.first())

        assertFalse(QuerySanitizer.plan(CnSearchMode.AUTO, "你好").shouldSearch)
        assertFalse(QuerySanitizer.plan(CnSearchMode.AUTO, "谢谢").shouldSearch)
        assertFalse(
            QuerySanitizer.plan(
                CnSearchMode.AUTO,
                "帮我改一下\n```kotlin\nfun main() { println(1234567890) }\n```"
            ).shouldSearch
        )
        assertFalse(
            QuerySanitizer.plan(CnSearchMode.AUTO, "请帮我把这句话翻译成英文：今天天气很好").shouldSearch
        )
        assertFalse(
            QuerySanitizer.plan(CnSearchMode.AUTO, "看看图", hasAttachments = true).shouldSearch
        )
    }
}
