package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchHit
import com.geminidesktop.android.domain.model.CnSearchMode
import com.geminidesktop.android.domain.model.CnSearchSettings
import com.geminidesktop.android.domain.model.EngineFailureClass
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class CnPreSearchPipelineTest {

    private fun sampleBundle(query: String = "小米SU7最新评测"): CnSearchBundle {
        val hits = listOf(
            CnSearchHit(
                engine = CnEngineId.WECHAT,
                title = "小米SU7长测报告",
                url = "https://weixin.sogou.com/link?url=abc",
                snippet = "续航与高速NOA实测数据详析",
                sourceName = "懂车笔记"
            ),
            CnSearchHit(
                engine = CnEngineId.BILIBILI,
                title = "小米SU7冬季实测",
                url = "https://www.bilibili.com/video/BV1test",
                snippet = "零下十度实测达成率",
                sourceName = "极客车评"
            )
        )
        val formatted = SearchContextFormatter.format(hits)
        return CnSearchBundle(
            query = query,
            hits = hits,
            outcomes = listOf(
                EngineOutcome(CnEngineId.WECHAT, hits = listOf(hits[0]), durationMs = 120L),
                EngineOutcome(CnEngineId.BILIBILI, hits = listOf(hits[1]), durationMs = 140L)
            ),
            totalDurationMs = 160L,
            contextBlock = formatted.contextBlock
        )
    }

    @Test
    fun offModeSkipsSearchCompletelyWithZeroNotices() = runBlocking {
        val searchCalls = AtomicInteger(0)
        val notices = mutableListOf<String?>()
        val pipeline = CnPreSearchPipeline { _, _ ->
            searchCalls.incrementAndGet()
            sampleBundle()
        }

        val result = pipeline.execute(
            rawUserText = "小米SU7最新评测",
            hasAttachments = false,
            cnConfig = CnSearchSettings(mode = CnSearchMode.OFF),
            onNotice = { notices.add(it) }
        )

        assertEquals(0, searchCalls.get())
        assertTrue(notices.isEmpty())
        assertFalse(result.didAttachContext)
        assertNull(result.apiContent)
        assertNull(result.cnSearchMeta)
        assertNull(result.transientNotice)
    }

    @Test
    fun autoModeBlocksChitchatAndUnfencedCodeWhileAllowingDomesticQueries() = runBlocking {
        val searchCalls = AtomicInteger(0)
        val pipeline = CnPreSearchPipeline { q, _ ->
            searchCalls.incrementAndGet()
            sampleBundle(q)
        }
        val autoConfig = CnSearchSettings(mode = CnSearchMode.AUTO)

        for (input in listOf("你好", "哈哈哈", "早安", "收到", "谢谢")) {
            assertFalse("Chitchat should be skipped: $input", QuerySanitizer.plan(CnSearchMode.AUTO, input).shouldSearch)
        }

        val unfencedCode = """
            fun calcPrice(items: List<Int>): Int {
                // 最新价格计算逻辑
                val total = items.sum()
                return total
            }
        """.trimIndent()
        val skipped = pipeline.execute(
            rawUserText = unfencedCode,
            hasAttachments = false,
            cnConfig = autoConfig,
            onNotice = {}
        )
        assertEquals(0, searchCalls.get())
        assertFalse(skipped.didAttachContext)
        assertNull(skipped.apiContent)

        val notices = mutableListOf<String?>()
        val triggered = pipeline.execute(
            rawUserText = "华为Mate70 Pro真实评测口碑怎么样",
            hasAttachments = false,
            cnConfig = autoConfig,
            onNotice = { notices.add(it) }
        )
        assertEquals(1, searchCalls.get())
        assertEquals(CnPreSearchPipeline.NOTICE_SEARCHING, notices.first())
        assertNull(notices.last())
        assertTrue(triggered.didAttachContext)
        assertTrue(triggered.apiContent!!.startsWith("华为Mate70 Pro真实评测口碑怎么样\n\n<cn_search_context>"))
        assertEquals(2, triggered.cnSearchMeta!!.hits.size)
    }

    @Test
    fun failOpenHandlesExceptionsDisabledEnginesEmptyQueryAndEmptyResults() = runBlocking {
        val throwingPipeline = CnPreSearchPipeline { _, _ ->
            throw IllegalStateException("network down")
        }
        val failNotices = mutableListOf<String?>()
        val afterFail = throwingPipeline.execute(
            rawUserText = "2026国补最新政策",
            hasAttachments = false,
            cnConfig = CnSearchSettings(mode = CnSearchMode.FORCE),
            onNotice = { failNotices.add(it) }
        )
        assertFalse(afterFail.didAttachContext)
        assertNull(afterFail.apiContent)
        assertNull(afterFail.cnSearchMeta)
        assertEquals(CnPreSearchPipeline.NOTICE_FAILED_OR_EMPTY, afterFail.transientNotice)
        assertTrue(failNotices.contains(CnPreSearchPipeline.NOTICE_SEARCHING))

        val disabledNotices = mutableListOf<String?>()
        val afterDisabled = throwingPipeline.execute(
            rawUserText = "小米SU7最新评测",
            hasAttachments = false,
            cnConfig = CnSearchSettings(mode = CnSearchMode.FORCE, enabledEngines = emptyList()),
            onNotice = { disabledNotices.add(it) }
        )
        assertEquals(CnPreSearchPipeline.NOTICE_SKIPPED_DISABLED, afterDisabled.transientNotice)
        assertEquals(CnPreSearchPipeline.NOTICE_SKIPPED_DISABLED, disabledNotices.last())

        val skipNotices = mutableListOf<String?>()
        val afterCodeOnly = throwingPipeline.execute(
            rawUserText = "```kotlin\nval x = 1\n```",
            hasAttachments = false,
            cnConfig = CnSearchSettings(mode = CnSearchMode.FORCE),
            onNotice = { skipNotices.add(it) }
        )
        assertEquals(CnPreSearchPipeline.NOTICE_SKIPPED_EMPTY, afterCodeOnly.transientNotice)
        assertEquals(CnPreSearchPipeline.NOTICE_SKIPPED_EMPTY, skipNotices.last())

        val emptyBundlePipeline = CnPreSearchPipeline { q, _ ->
            CnSearchBundle(
                query = q,
                hits = emptyList(),
                outcomes = listOf(EngineOutcome(CnEngineId.WECHAT, failureClass = EngineFailureClass.TRANSIENT, reason = "timeout")),
                totalDurationMs = 2500L,
                contextBlock = null
            )
        }
        val afterEmpty = emptyBundlePipeline.execute(
            rawUserText = "小米SU7最新评测",
            hasAttachments = false,
            cnConfig = CnSearchSettings(mode = CnSearchMode.AUTO),
            onNotice = {}
        )
        assertFalse(afterEmpty.didAttachContext)
        assertNotNull(afterEmpty.transientNotice)
        assertEquals(CnPreSearchPipeline.NOTICE_FAILED_OR_EMPTY, afterEmpty.transientNotice)
    }
}
