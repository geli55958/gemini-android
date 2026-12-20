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
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SogouWechatProviderTest {

    private fun mockHttp(status: Int = 200, body: String, location: String? = null): Pair<CnHttpClient, AtomicInteger> {
        val calls = AtomicInteger(0)
        val base = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                calls.incrementAndGet()
                val builder = Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(status)
                    .message("OK")
                    .body(body.toResponseBody("text/html; charset=utf-8".toMediaType()))
                if (location != null) builder.header("Location", location)
                builder.build()
            })
            .build()
        return CnHttpClient(baseClient = base) to calls
    }

    @Test
    fun parsesTop3ArticlesWithoutFollowingSignedRedirectLinks() = runBlocking {
        val html = """
            <html><head><title>小米SU7_微信公众号文章搜索</title></head><body>
            <ul class="news-list">
              <li id="sogou_vr_11002601_box_0">
                <h3><a href="/link?url=token_aaa&amp;type=2">小米SU7冬季实测：<em>续航</em>达成率出炉</a></h3>
                <p class="txt-info">在零下十度高速工况下，小米SU7后驱与四驱版本实测续航对比数据公布。</p>
                <div class="s-p" t="1733788800">
                  <a class="account">极客汽车观察</a>
                  <span class="s2"><script>document.write(timeConvert('1733788800'))</script></span>
                </div>
              </li>
              <li id="sogou_vr_11002601_box_1">
                <h3><a href="/link?url=token_bbb&amp;type=2">小米汽车智驾城市NOA体验报告</a></h3>
                <p class="txt-info">实测北京晚高峰城区领航辅助，接管次数明显下降。</p>
                <div class="s-p">
                  <span class="all-time-y2">智驾前沿</span>
                  <span class="s2">2026-12-08</span>
                </div>
              </li>
              <li id="sogou_vr_11002601_box_2">
                <h3><a href="/link?url=token_ccc&amp;type=2">SU7充电曲线拆解分析</a></h3>
                <p class="txt-info">800V平台10%到80%充电实测仅需19分钟。</p>
                <div class="s-p">
                  <a class="account">电车研究所</a>
                  <span class="s2">3天前</span>
                </div>
              </li>
              <li id="sogou_vr_11002601_box_3">
                <h3><a href="/link?url=token_ddd&amp;type=2">第四条应被默认Top3截断</a></h3>
                <p class="txt-info">不应出现在Top3结果中。</p>
                <div class="s-p"><a class="account">其他号</a></div>
              </li>
            </ul>
            </body></html>
        """.trimIndent()

        val (http, calls) = mockHttp(body = html)
        val provider = SogouWechatProvider(http)
        val result = provider.search("小米SU7")

        assertTrue(result is ProviderResult.Success)
        val items = (result as ProviderResult.Success).items
        assertEquals(3, items.size)
        assertEquals(1, calls.get())

        assertEquals("小米SU7冬季实测：续航达成率出炉", items[0].title)
        assertEquals("https://weixin.sogou.com/link?url=token_aaa&type=2", items[0].url)
        assertEquals("极客汽车观察", items[0].sourceName)
        assertEquals("2024-12-10", items[0].publishedHint)
        assertTrue(items[0].snippet.contains("零下十度"))

        assertEquals("智驾前沿", items[1].sourceName)
        assertEquals("2026-12-08", items[1].publishedHint)
        assertEquals("电车研究所", items[2].sourceName)
        assertEquals("3天前", items[2].publishedHint)
    }

    @Test
    fun returnsBotWallOnAntispiderPageAndAbnormalEmptyShell() = runBlocking {
        val captchaHtml = """
            <html><head><title>搜狗搜索</title></head>
            <body><p>此验证码用于确认这些请求是您的正常行为</p></body></html>
        """.trimIndent()
        val (http1, _) = mockHttp(body = captchaHtml)
        assertTrue(SogouWechatProvider(http1).search("测试") is ProviderResult.BotWall)

        val abnormalEmpty = "<html><head><title>微信</title></head><body><div></div></body></html>"
        val (http2, _) = mockHttp(body = abnormalEmpty)
        assertTrue(SogouWechatProvider(http2).search("测试") is ProviderResult.BotWall)
    }

    @Test
    fun returnsEmptySuccessOnGenuineNoResultPage() = runBlocking {
        val noResultHtml = """
            <html><body><div id="noresult_part1_container">没有找到相关的微信公众号文章，请换个关键词试试</div></body></html>
        """.trimIndent()
        val (http, _) = mockHttp(body = noResultHtml)
        val result = SogouWechatProvider(http).search("不存在的冷门词")
        assertTrue(result is ProviderResult.Success)
        assertTrue((result as ProviderResult.Success).items.isEmpty())
    }
}
