package com.geminidesktop.android.data.search.cn.providers

import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.data.search.cn.DomainCookieJar
import com.geminidesktop.android.data.search.cn.ProviderResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BilibiliProviderTest {

    private val sampleSpiJson = """{"code":0,"data":{"b_3":"GUEST-BUVID3-ABC","b_4":"GUEST-BUVID4-XYZ"}}"""
    private val sampleNavJson = """
        {
          "code": -101,
          "message": "账号未登录",
          "data": {
            "wbi_img": {
              "img_url": "https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png",
              "sub_url": "https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png"
            }
          }
        }
    """.trimIndent()

    private val sampleSearchJson = """
        {
          "code": 0,
          "data": {
            "result": [
              {
                "result_type": "bili_user",
                "data": [{"uname": "某个无关用户"}]
              },
              {
                "result_type": "video",
                "data": [
                  {
                    "bvid": "BV1xx411c7mD",
                    "arcurl": "http://www.bilibili.com/video/av12345",
                    "title": "<em class=\"keyword\">DeepSeek</em> R1 本地部署全攻略 &amp; 性能实测",
                    "author": "极客湾Geekerwan",
                    "description": "从量化版本选择到消费级显卡实测，一文讲清部署细节。",
                    "pubdate": 1733788800
                  },
                  {
                    "bvid": "BV1yy411c8aB",
                    "arcurl": "http://www.bilibili.com/video/av23456",
                    "title": "手把手教你跑通 <em class=\"keyword\">DeepSeek</em>",
                    "author": "AI实验室",
                    "desc": "备用desc字段兼容验证。",
                    "pubdate": 1733702400
                  },
                  {
                    "bvid": "BV1zz411c9cE",
                    "arcurl": "http://www.bilibili.com/video/av34567",
                    "title": "第三条视频实测对比",
                    "author": "硬件茶谈",
                    "description": "显存占用与吞吐对比。",
                    "pubdate": 1733616000
                  },
                  {
                    "bvid": "BV1ww411c0dF",
                    "arcurl": "http://www.bilibili.com/video/av45678",
                    "title": "第四条应被Top3截断",
                    "author": "第四UP",
                    "description": "不应出现。",
                    "pubdate": 1733529600
                  }
                ]
              }
            ]
          }
        }
    """.trimIndent()

    @Test
    fun derivesWbiKeySignsQueryAndCachesPerNaturalDay() = runTest {
        val mixin = BiliWbiSigner.deriveMixinKey(
            "https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png",
            "https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png"
        )
        assertNotNull(mixin)
        assertEquals("ea1db124af3c7062474693fa704f4ff8", mixin)

        val signed = BiliWbiSigner.signQuery(
            params = mapOf("keyword" to "DeepSeek!*'()"),
            mixinKey = mixin,
            wtsSeconds = 1733788800L
        )
        assertTrue(signed.contains("keyword=DeepSeek"))
        assertFalse(signed.contains("!"))
        assertTrue(signed.contains("wts=1733788800"))
        assertTrue(signed.contains("&w_rid="))

        var nowMs = 1_733_788_800_000L // 2024-12-10 08:00 CST
        var spiCount = 0
        var navCount = 0
        var lastSearchUrl = ""

        val engine = MockEngine { request ->
            val url = request.url.toString()
            val body = when {
                url.contains("/finger/spi") -> {
                    spiCount++
                    sampleSpiJson
                }
                url.contains("/web-interface/nav") -> {
                    navCount++
                    sampleNavJson
                }
                else -> {
                    lastSearchUrl = url
                    sampleSearchJson
                }
            }
            respond(
                content = body,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json; charset=utf-8")
            )
        }

        val http = CnHttpClient(cookieJar = DomainCookieJar(clock = { nowMs }), engineOverride = engine)
        val signer = BiliWbiSigner(clock = { nowMs })
        val provider = BilibiliProvider(http = http, signer = signer, clock = { nowMs })

        val first = provider.search("DeepSeek")
        assertTrue(first is ProviderResult.Success)
        val items = first.items
        assertEquals(3, items.size)
        assertEquals("DeepSeek R1 本地部署全攻略 & 性能实测", items[0].title)
        assertFalse(items[0].title.contains("<em"))
        assertEquals("https://www.bilibili.com/video/BV1xx411c7mD", items[0].url)
        assertEquals("极客湾Geekerwan", items[0].sourceName)
        assertEquals("2024-12-10", items[0].publishedHint)
        assertEquals("备用desc字段兼容验证。", items[1].snippet)
        assertTrue(lastSearchUrl.contains("/wbi/search/all/v2"))
        assertTrue(lastSearchUrl.contains("w_rid="))
        assertEquals("GUEST-BUVID3-ABC", http.cookieJar.snapshot("api.bilibili.com").first { it.name == "buvid3" }.value)

        provider.search("DeepSeek R1")
        assertEquals(1, spiCount)
        assertEquals(1, navCount)

        nowMs += 24 * 60 * 60 * 1000L
        provider.search("DeepSeek V3")
        assertEquals(2, spiCount)
        assertEquals(2, navCount)
    }

    @Test
    fun fallsBackToPublicEndpointWhenNavFailsAndReturnsBotWallOnRiskCodes() = runTest {
        var lastUrl = ""
        val fallbackEngine = MockEngine { request ->
            val url = request.url.toString()
            if (url.contains("/nav")) {
                respond(
                    content = "error",
                    status = HttpStatusCode.InternalServerError,
                    headers = headersOf(HttpHeaders.ContentType, "text/plain")
                )
            } else {
                lastUrl = url
                val body = if (url.contains("/spi")) sampleSpiJson else sampleSearchJson
                respond(
                    content = body,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            }
        }

        val fallbackProvider = BilibiliProvider(CnHttpClient(engineOverride = fallbackEngine))
        val fallbackRes = fallbackProvider.search("DeepSeek")
        assertTrue(fallbackRes is ProviderResult.Success)
        assertTrue(lastUrl.contains("/x/web-interface/search/all/v2?keyword="))

        val riskEngine = MockEngine { request ->
            val url = request.url.toString()
            val body = when {
                url.contains("/spi") -> sampleSpiJson
                url.contains("/nav") -> sampleNavJson
                else -> """{"code":-352,"message":"风控校验失败"}"""
            }
            respond(
                content = body,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        assertTrue(BilibiliProvider(CnHttpClient(engineOverride = riskEngine)).search("DeepSeek") is ProviderResult.BotWall)

        val http412Engine = MockEngine { _ ->
            respond(
                content = "",
                status = HttpStatusCode.PreconditionFailed,
                headers = headersOf(HttpHeaders.ContentType, "text/plain")
            )
        }
        assertTrue(BilibiliProvider(CnHttpClient(engineOverride = http412Engine)).search("DeepSeek") is ProviderResult.BotWall)
    }
}
