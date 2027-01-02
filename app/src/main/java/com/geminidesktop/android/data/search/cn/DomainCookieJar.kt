package com.geminidesktop.android.data.search.cn

import com.geminidesktop.android.domain.util.AppClock
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

/**
 * In-memory [CookieJar] isolated by registrable domain group (eTLD+1).
 *
 * Isolation guarantees:
 * - Cookies from `bilibili.com` never leak into `sogou.com`, `toutiao.com`, or `bing.com`.
 * - Within each domain group, OkHttp's RFC [Cookie.matches] rules still enforce subdomain/path/secure scope.
 * - Expired cookies are pruned lazily on read and write.
 * - Individual domain buckets can be wiped on anti-bot resets without disturbing other engines.
 */
class DomainCookieJar(
    private val clock: () -> Long = AppClock::nowEpochMillis
) : CookieJar {

    private val buckets = ConcurrentHashMap<String, MutableMap<String, Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val bucketKey = domainBucketOf(url.host)
        val bucket = buckets.computeIfAbsent(bucketKey) { LinkedHashMap() }
        val now = clock()
        synchronized(bucket) {
            pruneExpiredLocked(bucket, now)
            cookies.forEach { cookie ->
                // Guard against cross-domain cookie injection into a different registrable bucket.
                if (domainBucketOf(cookie.domain) != bucketKey) return@forEach
                val key = cookieKey(cookie)
                if (cookie.expiresAt <= now) {
                    bucket.remove(key)
                } else {
                    bucket[key] = cookie
                }
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val bucketKey = domainBucketOf(url.host)
        val bucket = buckets[bucketKey] ?: return emptyList()
        val now = clock()
        synchronized(bucket) {
            pruneExpiredLocked(bucket, now)
            return bucket.values.filter { it.matches(url) }
        }
    }

    /** Seeds guest cookies (e.g., Bilibili `buvid3`/`buvid4`) directly into their domain bucket. */
    fun seedCookies(url: HttpUrl, cookies: List<Cookie>) {
        saveFromResponse(url, cookies)
    }

    fun clearDomain(host: String) {
        buckets.remove(domainBucketOf(host))
    }

    fun clearAll() {
        buckets.clear()
    }

    fun snapshot(host: String): List<Cookie> {
        val bucket = buckets[domainBucketOf(host)] ?: return emptyList()
        val now = clock()
        synchronized(bucket) {
            pruneExpiredLocked(bucket, now)
            return bucket.values.toList()
        }
    }

    private fun pruneExpiredLocked(bucket: MutableMap<String, Cookie>, now: Long) {
        val iterator = bucket.entries.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().value.expiresAt <= now) {
                iterator.remove()
            }
        }
    }

    private fun cookieKey(cookie: Cookie): String =
        "${cookie.domain.lowercase()}|${cookie.path}|${cookie.name}"

    companion object {
        private val MULTI_PART_SUFFIXES = setOf(
            "com.cn",
            "net.cn",
            "org.cn",
            "gov.cn",
            "edu.cn",
            "ac.cn",
            "co.uk",
            "co.jp",
            "com.hk",
            "com.tw"
        )

        /**
         * Derives the isolated domain bucket key (registrable eTLD+1) for a host.
         * Example: `wx.sogou.com` -> `sogou.com`, `api.bilibili.com` -> `bilibili.com`.
         */
        fun domainBucketOf(rawHost: String): String {
            val host = rawHost.trim().trimStart('.').lowercase()
            if (host.isEmpty()) return ""
            if (host == "localhost" || isIpLiteral(host)) return host
            val labels = host.split('.').filter { it.isNotEmpty() }
            if (labels.size <= 2) return labels.joinToString(".")
            val lastTwo = "${labels[labels.size - 2]}.${labels[labels.size - 1]}"
            return if (lastTwo in MULTI_PART_SUFFIXES && labels.size >= 3) {
                "${labels[labels.size - 3]}.$lastTwo"
            } else {
                lastTwo
            }
        }

        private fun isIpLiteral(host: String): Boolean {
            if (host.contains(':')) return true
            return host.all { it.isDigit() || it == '.' }
        }
    }
}
