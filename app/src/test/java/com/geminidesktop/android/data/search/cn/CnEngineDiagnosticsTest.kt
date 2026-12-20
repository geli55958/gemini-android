package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId
import com.geminidesktop.android.domain.model.CnSearchSettings
import com.geminidesktop.android.domain.model.EngineFailureClass
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CnEngineDiagnosticsTest {

    @Test
    fun formatsHealthyAndCoolingDownStatusLabelsAccurately() {
        val healthy = CnEngineStatus(
            engine = CnEngineId.WECHAT,
            enabled = true,
            remainingCooldownMs = 0L
        )
        assertFalse(healthy.isCoolingDown)
        assertEquals("正常", healthy.statusLabel())

        val underOneMin = CnEngineStatus(
            engine = CnEngineId.BILIBILI,
            enabled = true,
            remainingCooldownMs = 35_000L
        )
        assertTrue(underOneMin.isCoolingDown)
        assertEquals("冷却中 · 剩 1 分钟", underOneMin.statusLabel())

        val exactOneMin = CnEngineStatus(
            engine = CnEngineId.TOUTIAO,
            enabled = true,
            remainingCooldownMs = 60_000L
        )
        assertEquals("冷却中 · 剩 1 分钟", exactOneMin.statusLabel())

        val fiveMin = CnEngineStatus(
            engine = CnEngineId.BING,
            enabled = false,
            remainingCooldownMs = 241_000L
        )
        assertEquals("冷却中 · 剩 5 分钟", fiveMin.statusLabel())
    }

    @Test
    fun buildsOrderedSnapshotsAndResetsCooldownAndCookies() {
        val now = 1_000_000L
        val cooldown = CooldownStore(clock = { now })
        val http = CnHttpClient(cookieJar = DomainCookieJar(clock = { now }))
        val settings = CnSearchSettings().withEngineEnabled(CnEngineId.TOUTIAO, false)

        cooldown.recordFailure(CnEngineId.WECHAT, EngineFailureClass.BOT_WALL, "antispider")
        val url = "https://weixin.sogou.com/weixin?type=2&query=test".toHttpUrl()
        http.cookieJar.seedCookies(
            url,
            listOf(
                Cookie.Builder()
                    .name("SNUID")
                    .value("abc")
                    .domain("sogou.com")
                    .path("/")
                    .expiresAt(now + 3_600_000L)
                    .build()
            )
        )
        assertEquals(1, http.cookieJar.snapshot("weixin.sogou.com").size)

        val statuses = CnEngineDiagnostics.snapshot(settings, cooldown)
        assertEquals(
            listOf(CnEngineId.WECHAT, CnEngineId.BILIBILI, CnEngineId.TOUTIAO, CnEngineId.BING),
            statuses.map { it.engine }
        )
        assertEquals("冷却中 · 剩 1 分钟", statuses[0].statusLabel())
        assertEquals("正常", statuses[1].statusLabel())
        assertFalse(statuses[2].enabled)

        cooldown.resetAll()
        http.clearCookies()

        assertTrue(http.cookieJar.snapshot("weixin.sogou.com").isEmpty())
        val afterReset = CnEngineDiagnostics.snapshot(settings, cooldown)
        assertTrue(afterReset.all { !it.isCoolingDown && it.statusLabel() == "正常" })
    }

    @Test
    fun providesPlatformTagsAndDisplayNamesForAllFourEngines() {
        assertEquals("[微信]", CnEngineDiagnostics.shortTag(CnEngineId.WECHAT))
        assertEquals("[B站]", CnEngineDiagnostics.shortTag(CnEngineId.BILIBILI))
        assertEquals("[头条]", CnEngineDiagnostics.shortTag(CnEngineId.TOUTIAO))
        assertEquals("[必应]", CnEngineDiagnostics.shortTag(CnEngineId.BING))

        assertEquals("微信", CnEngineDiagnostics.displayName(CnEngineId.WECHAT))
        assertEquals("B站", CnEngineDiagnostics.displayName(CnEngineId.BILIBILI))
        assertEquals("头条", CnEngineDiagnostics.displayName(CnEngineId.TOUTIAO))
        assertEquals("必应国内", CnEngineDiagnostics.displayName(CnEngineId.BING))
    }
}
