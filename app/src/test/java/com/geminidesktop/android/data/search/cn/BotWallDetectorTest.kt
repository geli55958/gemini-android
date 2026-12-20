package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.model.CnEngineId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BotWallDetectorTest {

    @Test
    fun detectsBlockedHttpStatusCodesAndPreservesRetryAfter() {
        for (code in listOf(202, 403, 412, 429)) {
            val verdict = BotWallDetector.inspectHttp(
                engine = CnEngineId.BILIBILI,
                statusCode = code,
                retryAfterHeader = "120"
            )
            assertTrue("Expected HTTP $code to be blocked", verdict.blocked)
            assertEquals("120", verdict.retryAfterHeader)
        }
    }

    @Test
    fun detectsAntispiderAndVerifyCenterUrls() {
        val sogouRedirect = BotWallDetector.inspectHttp(
            engine = CnEngineId.WECHAT,
            statusCode = 302,
            locationHeader = "https://weixin.sogou.com/antispider/?from=%2fweixin"
        )
        assertTrue(sogouRedirect.blocked)

        val toutiaoChallenge = BotWallDetector.inspectHttp(
            engine = CnEngineId.TOUTIAO,
            statusCode = 200,
            finalUrl = "https://verifycenter.bytedance.com/captcha"
        )
        assertTrue(toutiaoChallenge.blocked)
    }

    @Test
    fun detectsHtmlCaptchaAndEngineSpecificMarkers() {
        val wechatPage = """
            <html><head><title>搜狗微信搜索</title></head>
            <body><p>此验证码用于确认这些请求是您的正常行为</p></body></html>
        """.trimIndent()
        assertTrue(BotWallDetector.inspectHttp(CnEngineId.WECHAT, 200, body = wechatPage).blocked)

        val toutiaoPage = """
            <html><head><title>安全验证</title></head>
            <body><script>var x = "__ac_signature"; window.TTGCaptcha = {};</script></body></html>
        """.trimIndent()
        assertTrue(BotWallDetector.inspectHttp(CnEngineId.TOUTIAO, 200, body = toutiaoPage).blocked)

        val englishBotWall = "<html><body>Please verify you are human (captcha)</body></html>"
        assertTrue(BotWallDetector.inspectHttp(CnEngineId.BING, 200, body = englishBotWall).blocked)
    }

    @Test
    fun detectsBingSilentEmptySerpShell() {
        val silentShell = "<html><body>" + "<div>nav</div>".repeat(2_000) + "</body></html>"
        assertTrue(silentShell.length > 20_000)
        val verdict = BotWallDetector.inspectHttp(CnEngineId.BING, 200, body = silentShell)
        assertTrue(verdict.blocked)
        assertTrue(verdict.reason.orEmpty().contains("empty SERP"))
    }

    @Test
    fun doesNotFalsePositiveWhenGenuineResultsDiscussCaptcha() {
        val validBing = """
            <html><head><title>验证码原理 - Bing</title></head><body>
            <ol id="b_results"><li class="b_algo"><h2><a href="https://example.com/a">什么是验证码与 captcha 防护</a></h2><p>详解人机校验原理</p></li></ol>
            </body></html>
        """.trimIndent()
        assertFalse(BotWallDetector.inspectHttp(CnEngineId.BING, 200, body = validBing).blocked)

        val validWechat = """
            <html><head><title>微信公众号搜索</title></head><body>
            <ul><li id="sogou_vr_11002601_box_0"><h3><a href="/link?url=123">验证码识别技术综述</a></h3><p class="txt-info">本文介绍安全验证演进</p></li></ul>
            </body></html>
        """.trimIndent()
        assertFalse(BotWallDetector.inspectHttp(CnEngineId.WECHAT, 200, body = validWechat).blocked)

        val validToutiao = """
            <html><head><title>头条搜索</title></head><body>
            <script>{"title":"网站验证码如何防爬虫","article_url":"https://toutiao.com/group/7300000001/"}</script>
            </body></html>
        """.trimIndent()
        assertFalse(BotWallDetector.inspectHttp(CnEngineId.TOUTIAO, 200, body = validToutiao).blocked)
    }

    @Test
    fun detectsBilibiliJsonRiskCodesOnly() {
        for (code in listOf(-412, -352, -403, -509)) {
            assertTrue(BotWallDetector.inspectBilibiliJson(code, "blocked").blocked)
        }
        assertFalse(BotWallDetector.inspectBilibiliJson(0, "ok").blocked)
        assertFalse(BotWallDetector.inspectBilibiliJson(-400, "bad request").blocked)
    }
}
