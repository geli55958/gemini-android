package com.geminidesktop.android.data.search.cn.providers

import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.data.search.cn.DomainCookieJar
import com.geminidesktop.android.data.search.cn.ProviderResult
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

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
    fun derivesWbiKeySignsQueryAndCachesPerNaturalDay() = runBlocking {
        val mixin = BiliWbiSigner.deriveMixinKey(
            "https://i0.hdslb.com/bfs/wbi/7cd084941338484aae1ad9425b84077c.png",
            "https://i0.hdslb.com/bfs/wbi/4932caff0ff746eab6f01bf08b70ac45.png"
        )
        assertNotNull(mixin)
        assertEquals("ea1db124af3c7062474693fa704f4ff8", mixin)

        val signed = BiliWbiSigner.signQuery(
            params = mapOf("keyword" to "DeepSeek!*'()"),
            mixinKey = mixin!!,
            wtsSeconds = 1733788800L
        )
        assertTrue(signed.contains("keyword=DeepSeek"))
        assertFalse(signed.contains("!"))
        assertTrue(signed.contains("wts=1733788800"))
        assertTrue(signed.contains("&w_rid="))

        var nowMs = 1_733_788_800_000L // 2024-12-10 08:00 CST
        val spiCount = AtomicInteger(0)
        val navCount = AtomicInteger(0)
        val lastSearchUrl = AtomicReference("")

        val base = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                val body = when {
                    url.contains("/finger/spi") -> {
                        spiCount.incrementAndGet()
                        sampleSpiJson
                    }
                    url.contains("/web-interface/nav") -> {
                        navCount.incrementAndGet()
                        sampleNavJson
                    }
                    else -> {
                        lastSearchUrl.set(url)
                        sampleSearchJson
                    }
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json; charset=utf-8".toMediaType()))
                    .build()
            })
            .build()

        val http = CnHttpClient(cookieJar = DomainCookieJar(clock = { nowMs }), baseClient = base)
        val signer = BiliWbiSigner(clock = { nowMs })
        val provider = BilibiliProvider(http = http, signer = signer, clock = { nowMs })

        val first = provider.search("DeepSeek")
        assertTrue(first is ProviderResult.Success)
        val items = (first as ProviderResult.Success).items
        assertEquals(3, items.size)
        assertEquals("DeepSeek R1 本地部署全攻略 & 性能实测", items[0].title)
        assertFalse(items[0].title.contains("<em"))
        assertEquals("https://www.bilibili.com/video/BV1xx411c7mD", items[0].url)
        assertEquals("极客湾Geekerwan", items[0].sourceName)
        assertEquals("2024-12-10", items[0].publishedHint)
        assertEquals("备用desc字段兼容验证。", items[1].snippet)
        assertTrue(lastSearchUrl.get().contains("/wbi/search/all/v2"))
        assertTrue(lastSearchUrl.get().contains("w_rid="))
        assertEquals("GUEST-BUVID3-ABC", http.cookieJar.snapshot("api.bilibili.com").first { it.name == "buvid3" }.value)

        provider.search("DeepSeek R1")
        assertEquals(1, spiCount.get())
        assertEquals(1, navCount.get())

        nowMs += 24 * 60 * 60 * 1000L
        provider.search("DeepSeek V3")
        assertEquals(2, spiCount.get())
        assertEquals(2, navCount.get())
    }

    @Test
    fun fallsBackToPublicEndpointWhenNavFailsAndReturnsBotWallOnRiskCodes() = runBlocking {
        val lastUrl = AtomicReference("")
        val baseFallback = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                if (url.contains("/nav")) {
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(500)
                        .message("Err")
                        .body("error".toResponseBody("text/plain".toMediaType()))
                        .build()
                } else {
                    lastUrl.set(url)
                    val body = if (url.contains("/spi")) sampleSpiJson else sampleSearchJson
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            })
            .build()

        val fallbackProvider = BilibiliProvider(CnHttpClient(baseClient = baseFallback))
        val fallbackRes = fallbackProvider.search("DeepSeek")
        assertTrue(fallbackRes is ProviderResult.Success)
        assertTrue(lastUrl.get().contains("/x/web-interface/search/all/v2?keyword="))

        val riskBase = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val url = chain.request().url.toString()
                val body = when {
                    url.contains("/spi") -> sampleSpiJson
                    url.contains("/nav") -> sampleNavJson
                    else -> """{"code":-352,"message":"风控校验失败"}"""
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            })
            .build()
        assertTrue(BilibiliProvider(CnHttpClient(baseClient = riskBase)).search("DeepSeek") is ProviderResult.BotWall)

        val http412Base = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(412)
                    .message("Precondition Failed")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()
        assertTrue(BilibiliProvider(CnHttpClient(baseClient = http412Base)).search("DeepSeek") is ProviderResult.BotWall)
    }
}
