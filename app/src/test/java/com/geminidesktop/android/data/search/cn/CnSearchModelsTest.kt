package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.data.storage.AppJson
import com.geminidesktop.android.domain.model.AppSettings
import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchHit
import com.geminidesktop.android.domain.model.CnSearchMeta
import com.geminidesktop.android.domain.model.CnSearchMode
import com.geminidesktop.android.domain.model.CnSearchSettings
import com.geminidesktop.android.domain.model.EngineFailureClass
import com.geminidesktop.android.domain.model.EngineOutcomeSummary
import com.geminidesktop.android.domain.model.MessageVersion
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CnSearchModelsTest {

    @Test
    fun modeDefaultsToOffAndRoundTripsWire() {
        assertEquals(CnSearchMode.OFF, CnSearchMode.DEFAULT)
        assertEquals(CnSearchMode.OFF, CnSearchMode.fromWire(null))
        assertEquals(CnSearchMode.OFF, CnSearchMode.fromWire("unknown"))
        assertEquals(CnSearchMode.AUTO, CnSearchMode.fromWire("AUTO"))
        assertEquals(CnSearchMode.ALWAYS, CnSearchMode.fromWire("always"))
        assertEquals(CnSearchMode.ALWAYS, CnSearchMode.fromWire("force"))
    }

    @Test
    fun engineCsvParsingHandlesDefaultsBlanksAndDeduplication() {
        assertEquals(CnEngineId.DEFAULT_ALL, CnEngineId.parseEnabled(null))
        assertEquals(emptyList<CnEngineId>(), CnEngineId.parseEnabled("   "))
        assertEquals(
            listOf(CnEngineId.BILIBILI, CnEngineId.WECHAT),
            CnEngineId.parseEnabled("bilibili, wechat, unknown, BILIBILI")
        )
        assertEquals(
            "bing,toutiao",
            CnEngineId.encodeEnabled(listOf(CnEngineId.BING, CnEngineId.TOUTIAO, CnEngineId.BING))
        )
    }

    @Test
    fun cnSearchMetaJsonAndAppJsonRoundTripAndCorruptionSafety() {
        val original = CnSearchMeta(
            query = "小米SU7 评测",
            durationMs = 1234L,
            hits = listOf(
                CnSearchHit(
                    engine = CnEngineId.BILIBILI,
                    title = "小米SU7实测",
                    url = "https://www.bilibili.com/video/BV1xx",
                    snippet = "实测续航与智驾表现",
                    publishedHint = "2026-11"
                )
            ),
            outcomes = listOf(
                EngineOutcomeSummary(CnEngineId.BILIBILI, count = 1),
                EngineOutcomeSummary(CnEngineId.WECHAT, count = 0, failureClass = EngineFailureClass.BOT_WALL, reason = "antispider")
            )
        )

        val encoded = original.toJson()
        val decoded = CnSearchMeta.fromJson(encoded)
        assertNotNull(decoded)
        assertEquals(original, decoded)

        assertNull(CnSearchMeta.fromJson(""))
        assertNull(CnSearchMeta.fromJson("{bad json"))

        // kotlinx.serialization AppJson round-trip
        val kxEncoded = AppJson.encodeToString(CnSearchMeta.serializer(), original)
        val kxDecoded = AppJson.decodeFromString(CnSearchMeta.serializer(), kxEncoded)
        assertEquals(original, kxDecoded)
    }

    @Test
    fun legacySettingsAndMessageVersionJsonDecodeWithSafeDefaults() {
        val legacySettingsJson = """{"schemaVersion":1,"theme":"dark"}"""
        val settings = AppJson.decodeFromString(AppSettings.serializer(), legacySettingsJson)
        assertEquals(CnSearchMode.OFF, settings.cnSearch.mode)
        assertEquals(CnEngineId.DEFAULT_ALL, settings.cnSearch.enabledEngines)
        assertEquals(CnSearchSettings.DEFAULT_TIMEOUT_MS, settings.cnSearch.timeoutMs)

        val legacyVersionJson = """{"id":"v1","content":"Hello legacy","createdAt":10,"updatedAt":20}"""
        val version = AppJson.decodeFromString(MessageVersion.serializer(), legacyVersionJson)
        assertNull(version.apiContent)
        assertNull(version.cnSearchMeta)
        assertEquals("Hello legacy", version.effectiveApiContent)

        val withApiContent = version.copy(apiContent = "Hello legacy\n\n<cn_search_context>...</cn_search_context>")
        assertTrue(withApiContent.effectiveApiContent.contains("<cn_search_context>"))
        assertEquals("Hello legacy", withApiContent.content)
    }

    @Test
    fun jsoupDependencyIsAvailableOnClasspath() {
        val doc = Jsoup.parse("<ul><li class=\"b_algo\"><h2><a href=\"https://example.com\">标题</a></h2></li></ul>")
        assertEquals("标题", doc.selectFirst("li.b_algo h2 a")?.text())
    }
}
