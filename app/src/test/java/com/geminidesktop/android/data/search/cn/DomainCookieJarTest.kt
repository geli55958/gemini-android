package com.geminidesktop.android.data.search.cn

import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainCookieJarTest {

    @Test
    fun isolatesCookiesAcrossDifferentDomesticEngineDomains() {
        val now = 1_000_000L
        val jar = DomainCookieJar(clock = { now })

        val biliUrl = "https://api.bilibili.com/x/web-interface/search/all/v2".toHttpUrl()
        val biliCookie = Cookie.Builder()
            .name("buvid3")
            .value("TEST-BUVID3")
            .domain("bilibili.com")
            .path("/")
            .expiresAt(now + 60_000L)
            .build()
        jar.saveFromResponse(biliUrl, listOf(biliCookie))

        val sogouUrl = "https://wx.sogou.com/weixin?type=2&query=test".toHttpUrl()
        val bingUrl = "https://cn.bing.com/search?q=test".toHttpUrl()
        val toutiaoUrl = "https://so.toutiao.com/search?keyword=test".toHttpUrl()

        assertEquals(1, jar.loadForRequest(biliUrl).size)
        assertEquals("TEST-BUVID3", jar.loadForRequest(biliUrl).first().value)
        assertEquals(1, jar.loadForRequest("https://www.bilibili.com/".toHttpUrl()).size)

        assertTrue(jar.loadForRequest(sogouUrl).isEmpty())
        assertTrue(jar.loadForRequest(bingUrl).isEmpty())
        assertTrue(jar.loadForRequest(toutiaoUrl).isEmpty())
    }

    @Test
    fun respectsHostOnlyCookiesWithinSameRegistrableDomain() {
        val now = 1_000_000L
        val jar = DomainCookieJar(clock = { now })

        val wxUrl = "https://wx.sogou.com/weixin".toHttpUrl()
        val hostOnly = Cookie.Builder()
            .name("SNUID")
            .value("ABC123")
            .hostOnlyDomain("wx.sogou.com")
            .path("/")
            .expiresAt(now + 60_000L)
            .build()
        jar.saveFromResponse(wxUrl, listOf(hostOnly))

        assertEquals(1, jar.loadForRequest(wxUrl).size)
        assertTrue(jar.loadForRequest("https://www.sogou.com/web".toHttpUrl()).isEmpty())
    }

    @Test
    fun prunesExpiredCookiesAndClearsSingleDomainWithoutAffectingOthers() {
        var now = 1_000_000L
        val jar = DomainCookieJar(clock = { now })

        val bingUrl = "https://cn.bing.com/search".toHttpUrl()
        val biliUrl = "https://api.bilibili.com/x/web-interface/nav".toHttpUrl()

        jar.seedCookies(
            bingUrl,
            listOf(
                Cookie.Builder().name("MUID").value("B1").domain("bing.com").path("/").expiresAt(now + 10_000L).build()
            )
        )
        jar.seedCookies(
            biliUrl,
            listOf(
                Cookie.Builder().name("buvid3").value("V1").domain("bilibili.com").path("/").expiresAt(now + 100_000L).build()
            )
        )

        jar.clearDomain("cn.bing.com")
        assertTrue(jar.loadForRequest(bingUrl).isEmpty())
        assertEquals(1, jar.loadForRequest(biliUrl).size)

        now += 100_001L
        assertTrue(jar.loadForRequest(biliUrl).isEmpty())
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
