package com.geminidesktop.android.data.search.cn.providers

import com.geminidesktop.android.data.search.cn.CnHttpClient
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
import org.junit.Assert.assertTrue
import org.junit.Test

class ToutiaoProviderTest {

    private fun mockHttp(status: Int = 200, body: String): CnHttpClient {
        val base = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("OK")
                    .body(body.toResponseBody("text/html; charset=utf-8".toMediaType()))
                    .build()
            })
            .build()
        return CnHttpClient(baseClient = base)
    }

    @Test
    fun extractsJsonIslandArticlesWhileFilteringAdsEmptySnippetsAndProfileRedirects() = runBlocking {
        val html = """
            <html><head><title>国补政策 - 头条搜索</title></head><body>
            <script>
            window.__DATA__ = {
              "items": [
                {
                  "title": "广告推广：超值大促立减",
                  "article_url": "https://toutiao.com/group/7400000001/",
                  "abstract": "限时促销活动链接",
                  "source": "某品牌官方",
                  "is_ad": true
                },
                {
                  "title": "无摘要占位标题应被过滤",
                  "article_url": "https://toutiao.com/group/7400000002/",
                  "abstract": "   ",
                  "source": "某自媒体"
                },
                {
                  "title": "作者主页跳转应被过滤",
                  "article_url": "https://profile.zjurl.cn/rogue/ugc/profile/?user_id=123",
                  "abstract": "这是一个作者主页",
                  "source": "主页"
                },
                {
                  "title": "2026年家电与数码\u003cem\u003e国补\u003c\u002fem\u003e延续细则发布",
                  "article_url": "https://toutiao.com/group/7400000010/?from=search",
                  "abstract": "多地明确手机、平板及一级能效家电补贴标准，单件最高补贴2000元。",
                  "source": "澎湃新闻",
                  "publish_time": 1733788800
                },
                {
                  "title": "各地以旧换新申领入口汇总",
                  "article_url": "https://toutiao.com/group/7400000011/",
                  "summary": "线上线下申领流程与核销有效期说明。",
                  "media_name": "财联社",
                  "datetime": "2026-12-09 14:20"
                }
              ]
            };
            </script>
            </body></html>
        """.trimIndent()

        val provider = ToutiaoProvider(mockHttp(body = html))
        val res = provider.search("国补政策")
        assertTrue(res is ProviderResult.Success)
        val items = (res as ProviderResult.Success).items

        assertEquals(2, items.size)
        assertEquals("2026年家电与数码国补延续细则发布", items[0].title)
        assertFalse(items[0].title.contains("<em"))
        assertEquals("https://www.toutiao.com/group/7400000010/", items[0].url)
        assertEquals("澎湃新闻", items[0].sourceName)
        assertEquals("2024-12-10", items[0].publishedHint)
        assertTrue(items[0].snippet.contains("最高补贴2000元"))

        assertEquals("https://www.toutiao.com/group/7400000011/", items[1].url)
        assertEquals("财联社", items[1].sourceName)
        assertEquals("2026-12-09 14:20", items[1].publishedHint)
    }

    @Test
    fun detectsBotWallChallengeAndAbnormalEmptyShell() = runBlocking {
        val captchaHtml = """
            <html><head><title>安全验证</title></head>
            <body><script>window.TTGCaptcha = {}; var sig = "__ac_signature";</script></body></html>
        """.trimIndent()
        assertTrue(ToutiaoProvider(mockHttp(body = captchaHtml)).search("新闻") is ProviderResult.BotWall)

        val abnormalShell = "<html><body><div id='root'></div></body></html>"
        assertTrue(ToutiaoProvider(mockHttp(body = abnormalShell)).search("新闻") is ProviderResult.BotWall)
    }

    @Test
    fun returnsEmptySuccessOnGenuineNoResultPage() = runBlocking {
        val noResult = "<html><body><div class='result-content'>未找到相关结果，换个词试试</div></body></html>"
        val res = ToutiaoProvider(mockHttp(body = noResult)).search("极其冷门无结果")
        assertTrue(res is ProviderResult.Success)
        assertTrue((res as ProviderResult.Success).items.isEmpty())
    }
}
