package com.geminidesktop.android.data.search.cn.providers

import com.geminidesktop.android.data.search.cn.CnHttpClient
import com.geminidesktop.android.data.search.cn.ProviderResult
import com.geminidesktop.android.domain.util.AppBase64
import com.geminidesktop.android.domain.util.AppClock
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.Cookie
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.util.date.GMTDate
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BingCnFallbackProviderTest {

    private fun encodeBingCkUrl(host: String, targetUrl: String): String {
        val b64 = AppBase64.encodeToString(targetUrl.encodeToByteArray())
            .replace('+', '-')
            .replace('/', '_')
            .trimEnd('=')
        return "https://$host/ck/a?p=123&u=a1$b64&ntb=1"
    }

    @Test
    fun parsesTop4OrganicResultsStripsAdsAndSidebarAndUnwrapsCkLinks() = runTest {
        var capturedLang: String? = null
        val u1 = encodeBingCkUrl("cn.bing.com", "https://tech.example.cn/xiaomi-su7-review")
        val u2 = encodeBingCkUrl("www.bing.com", "https://auto.example.cn/su7-winter-test")
        val html = """
            <html><head><title>小米SU7 评测 - 搜索</title></head><body>
            <ol id="b_results">
              <li class="b_ad">
                <h2><a href="https://ad.example.com">广告：买车立减</a></h2>
                <p>推广信息应被彻底忽略</p>
              </li>
              <li class="b_algo">
                <span class="b_adSlug">广告</span>
                <h2><a href="https://ad2.example.com">伪装成b_algo的广告</a></h2>
                <p>带b_adSlug的条目必须过滤</p>
              </li>
              <li class="b_algo">
                <div class="b_tpcn"><div class="tptt">懂车帝</div></div>
                <h2><a href="$u1">小米SU7深度评测：续航与操控实测</a></h2>
                <div class="b_caption"><p><span class="news_dt">2026年12月9日</span> · 小米SU7高速续航与操控详细测试数据。</p></div>
              </li>
              <li class="b_algo">
                <div class="b_tpcn"><div class="tptt">汽车之家</div></div>
                <h2><a href="$u2">小米SU7冬季评测汇总</a></h2>
                <div class="b_caption"><p>低温充电与空调制热表现评测。</p></div>
              </li>
              <li class="b_algo">
                <h2><a href="https://news.example.cn/su7-3">小米SU7车主口碑评测</a></h2>
                <div class="b_caption"><p>真实车主万公里使用评测反馈。</p></div>
              </li>
              <li class="b_algo">
                <h2><a href="https://news.example.cn/su7-4">小米SU7智驾评测对比</a></h2>
                <div class="b_caption"><p>城区NOA横评结果。</p></div>
              </li>
              <li class="b_algo">
                <h2><a href="https://news.example.cn/su7-5">小米SU7第五条应被Top4截断</a></h2>
                <div class="b_caption"><p>不应出现在Top4中。</p></div>
              </li>
            </ol>
            <aside id="b_context">
              <li class="b_algo">
                <h2><a href="https://sidebar.example.cn">侧栏无关推荐卡片</a></h2>
                <p>侧栏内容绝对不能混入正文结果</p>
              </li>
            </aside>
            </body></html>
        """.trimIndent()

        val engine = MockEngine { request ->
            capturedLang = request.headers[HttpHeaders.AcceptLanguage]
            respond(
                content = html,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8")
            )
        }

        val provider = BingCnFallbackProvider(CnHttpClient(engineOverride = engine))
        val res = provider.search("小米SU7评测")

        assertTrue(res is ProviderResult.Success)
        val items = res.items
        assertEquals(4, items.size)
        assertTrue(capturedLang.orEmpty().startsWith("zh-CN"))

        assertEquals("https://tech.example.cn/xiaomi-su7-review", items[0].url)
        assertEquals("懂车帝", items[0].sourceName)
        assertEquals("2026年12月9日", items[0].publishedHint)
        assertEquals("小米SU7高速续航与操控详细测试数据。", items[0].snippet)

        assertEquals("https://auto.example.cn/su7-winter-test", items[1].url)
        assertEquals("汽车之家", items[1].sourceName)
        assertEquals("news.example.cn", items[2].sourceName)
    }

    @Test
    fun dropsIrrelevantCachedPageAndClearsCookiesOnSilentEmptySerpBotWall() = runTest {
        val irrelevantHtml = """
            <html><body><ol id="b_results">
              <li class="b_algo"><h2><a href="https://unrelated.com/1">完全无关的菜谱大全</a></h2><p>红烧肉做法步骤</p></li>
            </ol></body></html>
        """.trimIndent()
        val httpIrrelevant = CnHttpClient(
            engineOverride = MockEngine { _ ->
                respond(
                    content = irrelevantHtml,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "text/html")
                )
            }
        )
        val irrRes = BingCnFallbackProvider(httpIrrelevant).search("量子计算纠错码")
        assertTrue(irrRes is ProviderResult.Success)
        assertTrue(irrRes.items.isEmpty())

        val silentShell = "<html><body>" + "<div>shell</div>".repeat(2_000) + "</body></html>"
        val httpShell = CnHttpClient(
            engineOverride = MockEngine { _ ->
                respond(
                    content = silentShell,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "text/html")
                )
            }
        )
        httpShell.cookieJar.seedCookies(
            Url("https://cn.bing.com/"),
            listOf(
                Cookie(
                    name = "MUID",
                    value = "STALE",
                    domain = "bing.com",
                    path = "/",
                    expires = GMTDate(AppClock.nowEpochMillis() + 60_000L)
                )
            )
        )
        val shellRes = BingCnFallbackProvider(httpShell).search("小米SU7")
        assertTrue(shellRes is ProviderResult.BotWall)
        assertTrue(httpShell.cookieJar.snapshot("cn.bing.com").isEmpty())
    }
}
