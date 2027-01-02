package com.geminidesktop.android.data.search.cn

import io.ktor.http.Cookie
import io.ktor.http.Url
import io.ktor.util.date.GMTDate
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DomainCookieJarTest {

    @Test
    fun isolatesCookiesAcrossDifferentDomesticEngineDomains() = runTest {
        val now = 1_000_000L
        val jar = DomainCookieJar(clock = { now })

        val biliUrl = Url("https://api.bilibili.com/x/web-interface/search/all/v2")
        val biliCookie = Cookie(
            name = "buvid3",
            value = "TEST-BUVID3",
            domain = "bilibili.com",
            path = "/",
            expires = GMTDate(now + 60_000L)
        )
        jar.addCookie(biliUrl, biliCookie)

        val sogouUrl = Url("https://wx.sogou.com/weixin?type=2&query=test")
        val bingUrl = Url("https://cn.bing.com/search?q=test")
        val toutiaoUrl = Url("https://so.toutiao.com/search?keyword=test")

        assertEquals(1, jar.get(biliUrl).size)
        assertEquals("TEST-BUVID3", jar.get(biliUrl).first().value)
        assertEquals(1, jar.get(Url("https://www.bilibili.com/")).size)

        assertTrue(jar.get(sogouUrl).isEmpty())
        assertTrue(jar.get(bingUrl).isEmpty())
        assertTrue(jar.get(toutiaoUrl).isEmpty())
    }

    @Test
    fun respectsHostOnlyCookiesWithinSameRegistrableDomain() = runTest {
        val now = 1_000_000L
        val jar = DomainCookieJar(clock = { now })

        val wxUrl = Url("https://wx.sogou.com/weixin")
        val hostOnly = Cookie(
            name = "SNUID",
            value = "ABC123",
            domain = null,
            path = "/",
            expires = GMTDate(now + 60_000L)
        )
        jar.addCookie(wxUrl, hostOnly)

        assertEquals(1, jar.get(wxUrl).size)
        assertTrue(jar.get(Url("https://www.sogou.com/web")).isEmpty())
        assertTrue(jar.get(Url("https://sub.wx.sogou.com/weixin")).isEmpty())
    }

    @Test
    fun prunesExpiredCookiesAndClearsSingleDomainWithoutAffectingOthers() = runTest {
        var now = 1_000_000L
        val jar = DomainCookieJar(clock = { now })

        val bingUrl = Url("https://cn.bing.com/search")
        val biliUrl = Url("https://api.bilibili.com/x/web-interface/nav")

        jar.seedCookies(
            bingUrl,
            listOf(
                Cookie(name = "MUID", value = "B1", domain = "bing.com", path = "/", expires = GMTDate(now + 10_000L))
            )
        )
        jar.seedCookies(
            biliUrl,
            listOf(
                Cookie(name = "buvid3", value = "V1", domain = "bilibili.com", path = "/", expires = GMTDate(now + 100_000L))
            )
        )

        jar.clearDomain("cn.bing.com")
        assertTrue(jar.get(bingUrl).isEmpty())
        assertEquals(1, jar.get(biliUrl).size)

        now += 100_001L
        assertTrue(jar.get(biliUrl).isEmpty())
        assertTrue(jar.snapshot("api.bilibili.com").isEmpty())
    }

    @Test
    fun computesRegistrableBucketsIncludingMultiPartCnSuffixes() {
        assertEquals("sogou.com", DomainCookieJar.domainBucketOf("wx.sogou.com"))
        assertEquals("sogou.com", DomainCookieJar.domainBucketOf("weixin.sogou.com"))
        assertEquals("bilibili.com", DomainCookieJar.domainBucketOf("api.bilibili.com"))
        assertEquals("bing.com", DomainCookieJar.domainBucketOf("cn.bing.com"))
        assertEquals("toutiao.com", DomainCookieJar.domainBucketOf("so.toutiao.com"))
        assertEquals("foo.com.cn", DomainCookieJar.domainBucketOf("sub.foo.com.cn"))
        assertEquals("bar.com.cn", DomainCookieJar.domainBucketOf("sub.bar.com.cn"))
        assertEquals("127.0.0.1", DomainCookieJar.domainBucketOf("127.0.0.1"))
    }
}
